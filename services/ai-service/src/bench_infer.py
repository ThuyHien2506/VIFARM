"""đo tg suy luận 1 ảnh"""
import argparse
import json
import platform
import subprocess
import time
from pathlib import Path

import numpy as np
import timm
import torch
from PIL import Image

import sys
sys.path.insert(0, str(Path(__file__).resolve().parent / 'data'))
from dataset import ROOT, eval_transform  # noqa: E402


def cpu_name():
    try:
        return subprocess.run(['powershell', '-NoProfile', '-c', '(Get-CimInstance Win32_Processor).Name'],
                              capture_output=True, text=True, timeout=30).stdout.strip() or platform.processor()
    except Exception:
        return platform.processor()


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument('--ckpt', default='outputs/remote/runs/convnext_base/best_fp16.pt')
    ap.add_argument('--n', type=int, default=200)
    a = ap.parse_args()
    ck = torch.load(ROOT / a.ckpt, map_location='cpu', weights_only=False)
    model = timm.create_model(ck['timm'], pretrained=False, num_classes=10)
    model.load_state_dict({k: v.float() for k, v in ck['model'].items()})
    model.eval()
    tf = eval_transform(ck['img_size'], ck['mean'], ck['std'])
    paths = np.load(ROOT / Path(a.ckpt).parent / 'logits_test.npz', allow_pickle=True)['paths'][:a.n]
    torch.set_num_threads(torch.get_num_threads())
    devices = ['cpu'] + (['cuda'] if torch.cuda.is_available() else [])
    out = {'model': ck['timm'], 'images': len(paths), 'cpu_name': cpu_name(), 'threads': torch.get_num_threads()}
    for dev in devices:
        m = model.to(dev)
        pre, inf = [], []
        with torch.no_grad():
            for i, p in enumerate(paths):
                t0 = time.perf_counter()
                x = tf(Image.open(ROOT / p).convert('RGB')).unsqueeze(0).to(dev)
                t1 = time.perf_counter()
                y = m(x)
                if dev == 'cuda':
                    torch.cuda.synchronize()
                t2 = time.perf_counter()
                if i >= 5:   # bỏ vài ảnh đầu
                    pre.append(t1 - t0)
                    inf.append(t2 - t1)
        tot = np.array(pre) + np.array(inf)
        r = {'pre_ms_median': 1000 * float(np.median(pre)), 'infer_ms_median': 1000 * float(np.median(inf)),
             'infer_ms_p95': 1000 * float(np.percentile(inf, 95)), 'total_ms_p95': 1000 * float(np.percentile(tot, 95))}
        if dev == 'cuda':
            r['gpu'] = torch.cuda.get_device_name(0)
        out[dev] = r
        print(dev, json.dumps(r, ensure_ascii=False))
    (ROOT / Path(a.ckpt).parent / 'bench_infer.json').write_text(json.dumps(out, ensure_ascii=False, indent=1),
                                                                 encoding='utf-8')
    print(out['cpu_name'], out['threads'], 'luồng')


if __name__ == '__main__':
    main()
