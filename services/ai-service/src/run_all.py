"""train lần lượt tất cả mh"""
import argparse
import ctypes
import json
import os
import subprocess
import sys
import threading
import time
from collections import deque
from pathlib import Path

import pandas as pd
import yaml

SRC = Path(__file__).resolve().parent
sys.path.insert(0, str(SRC / 'data'))
from dataset import ROOT, build_cache  # noqa: E402

OUT = ROOT / 'outputs'
RUNS = OUT / 'runs'
LOCK = threading.RLock()


def log(msg):
    line = time.strftime('%Y-%m-%d %H:%M:%S ') + msg
    with LOCK:
        print(line, flush=True)
        with open(OUT / 'queue.log', 'a', encoding='utf-8') as f:
            f.write(line + '\n')


def alive(pid):
    if os.name == 'nt':
        r = subprocess.run(['tasklist', '/FI', f'PID eq {pid}', '/NH'], capture_output=True, text=True, errors='ignore')
        return str(pid) in r.stdout
    try:
        os.kill(pid, 0)
        return True
    except OSError:
        return False


def leaderboard():
    rows = [json.loads(p.read_text(encoding='utf-8')) for p in sorted(RUNS.glob('*/result.json'))]
    if not rows:
        return
    cols = ['model', 'score', 'val_f1', 'pk_f1', 'val_acc', 'pk_acc', 'params_m', 'ms_per_image_gpu',
            'best_epoch', 'train_minutes']
    pd.DataFrame(rows)[cols].sort_values('score', ascending=False).round(4).to_csv(
        OUT / 'reports' / 'leaderboard.csv', index=False, encoding='utf-8')


def gpu_count():
    r = subprocess.run(['nvidia-smi', '--query-gpu=index', '--format=csv,noheader'], capture_output=True, text=True)
    return max(1, len(r.stdout.split()))


class Queue:
    def __init__(self, cfg, names, deadline):
        self.models = cfg['models']
        self.todo = deque(k for k in names if not (RUNS / k / 'result.json').exists())
        self.total = len(names)
        self.deadline = deadline
        self.running, self.failed, self.skipped = {}, {}, []

    def state(self, stage='train'):
        with LOCK:
            data = {'pid': os.getpid(), 'updated': time.time(), 'stage': stage, 'total': self.total,
                    'done': len([1 for p in RUNS.glob('*/result.json')]), 'running': self.running,
                    'waiting': list(self.todo), 'failed': self.failed, 'skipped': self.skipped}
            tmp = OUT / 'status.tmp'
            tmp.write_text(json.dumps(data, ensure_ascii=False), encoding='utf-8')
            os.replace(tmp, OUT / 'status.json')

    def take(self, gpu):
        with LOCK:
            if not self.todo:
                return None
            if self.deadline and time.time() > self.deadline:
                self.skipped = list(self.todo)
                self.todo.clear()
                log(f'quá giới hạn giờ, bỏ qua: {self.skipped}')
                return None
            return self.todo.popleft() if gpu == 0 else self.todo.pop()

    def worker(self, gpu):
        env = {**os.environ, 'PYTHONIOENCODING': 'utf-8', 'HF_HUB_DISABLE_SYMLINKS_WARNING': '1',
               'CUDA_VISIBLE_DEVICES': str(gpu), 'OMP_NUM_THREADS': '1'}
        while (key := self.take(gpu)) is not None:
            run = RUNS / key
            run.mkdir(exist_ok=True)
            mc = self.models[key]
            batch, accum, errors = mc['batch'], mc['accum'], 0
            while True:
                with LOCK:
                    self.running[str(gpu)] = key
                    self.state()
                log(f'GPU {gpu}: bắt đầu {key} batch={batch} accum={accum}')
                with open(run / 'log.txt', 'a', encoding='utf-8') as f:
                    code = subprocess.run([sys.executable, str(SRC / 'train.py'), '--model', key,
                                           '--batch', str(batch), '--accum', str(accum)],
                                          env=env, stdout=f, stderr=subprocess.STDOUT).returncode
                if code == 0:
                    log(f'GPU {gpu}: xong {key}')
                    break
                if code == 3 and batch > 4:
                    batch, accum = batch // 2, accum * 2
                    log(f'GPU {gpu}: {key} hết bộ nhớ GPU, giảm batch còn {batch}')
                    continue
                errors += 1
                if errors >= 2:
                    with LOCK:
                        self.failed[key] = f'mã thoát {code}, xem outputs/runs/{key}/log.txt'
                    log(f'GPU {gpu}: BỎ {key}: mã thoát {code}')
                    break
                log(f'GPU {gpu}: {key} lỗi (mã {code}), thử lại')
                time.sleep(30)
            with LOCK:
                self.running.pop(str(gpu), None)
                leaderboard()
                self.state()


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument('--max-hours', type=float, help='quá số giờ này thì không bắt đầu mô hình mới')
    ap.add_argument('--only', help='chỉ chạy các mô hình này, cách nhau bằng dấu phẩy')
    a = ap.parse_args()
    RUNS.mkdir(parents=True, exist_ok=True)
    (OUT / 'reports').mkdir(exist_ok=True)
    lock = OUT / 'queue.pid'
    if lock.exists() and alive(int(lock.read_text())):
        sys.exit(f'hàng đợi đang chạy (PID {lock.read_text()}), không chạy thêm')
    lock.write_text(str(os.getpid()))
    if os.name == 'nt':   # chặn máy ngủ
        ctypes.windll.kernel32.SetThreadExecutionState(0x80000001)
    cfg = yaml.safe_load(open(ROOT / 'configs' / 'train.yaml', encoding='utf-8'))
    names = a.only.split(',') if a.only else list(cfg['models'])
    deadline = time.time() + a.max_hours * 3600 if a.max_hours else None
    q = Queue(cfg, names, deadline)
    try:
        q.state('thu nhỏ ảnh')
        n = build_cache(['train', 'val', 'calib'], cfg['resize_short'])
        gpus = gpu_count()
        log(f'đã thu nhỏ {n} ảnh, dùng {gpus} GPU, còn {len(q.todo)} mô hình')
        threads = [threading.Thread(target=q.worker, args=(g,), daemon=True) for g in range(gpus)]
        for t in threads:
            t.start()
        for t in threads:
            t.join()
        q.state('xong')
        log(f'hết hàng đợi, lỗi: {list(q.failed) or "không"}, bỏ qua: {q.skipped or "không"}')
    finally:
        lock.unlink(missing_ok=True)


if __name__ == '__main__':
    main()
