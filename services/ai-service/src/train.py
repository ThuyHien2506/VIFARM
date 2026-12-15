"""train 1 mh"""
import argparse
import csv
import json
import math
import os
import random
import sys
import time
from pathlib import Path

import numpy as np
import timm
import torch
import yaml
from sklearn.metrics import accuracy_score, confusion_matrix, f1_score
from torch.utils.data import DataLoader, WeightedRandomSampler

sys.path.insert(0, str(Path(__file__).resolve().parent / 'data'))
from dataset import CLASSES, ROOT, LeafSet, eval_transform, load_rows, sample_weights, train_transform  # noqa: E402


def write_json(path, obj):
    tmp = path.with_suffix('.tmp')
    tmp.write_text(json.dumps(obj, ensure_ascii=False, indent=1), encoding='utf-8')
    os.replace(tmp, path)


def save_torch(path, obj):
    tmp = path.with_suffix('.tmp')
    torch.save(obj, tmp)
    os.replace(tmp, path)


@torch.no_grad()
def predict(model, loader, device):
    model.eval()
    logits, labels = [], []
    for x, y in loader:
        with torch.autocast('cuda', dtype=torch.float16):
            logits.append(model(x.to(device, non_blocking=True)).float().cpu())
        labels.append(y)
    return torch.cat(logits).numpy(), torch.cat(labels).numpy()


def macro_f1(y, p):
    """chỉ tính lớp có ảnh"""
    return float(f1_score(y, p, labels=sorted(set(y)), average='macro', zero_division=0))


def evaluate(model, loader, df, device):
    logits, y = predict(model, loader, device)
    p = logits.argmax(1)
    pk = (df.source == 'pk').to_numpy()
    m = {'val_f1': macro_f1(y, p), 'val_acc': float(accuracy_score(y, p)),
         'pk_f1': macro_f1(y[pk], p[pk]), 'pk_acc': float(accuracy_score(y[pk], p[pk])),
         'source_acc': {s: float((p[i] == y[i]).mean()) for s, i in df.groupby('source').indices.items()}}
    m['score'] = (m['val_f1'] + m['pk_f1']) / 2   # tính cả ảnh ruộng
    return m, logits, y


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument('--model', required=True)
    ap.add_argument('--batch', type=int)
    ap.add_argument('--accum', type=int)
    ap.add_argument('--smoke', type=int, help='chạy thử: số batch mỗi epoch, 1 epoch mỗi giai đoạn')
    a = ap.parse_args()
    cfg = yaml.safe_load(open(ROOT / 'configs' / 'train.yaml', encoding='utf-8'))
    mc = cfg['models'][a.model]
    batch, accum = a.batch or mc['batch'], a.accum or mc['accum']
    out = ROOT / 'outputs' / ('smoke' if a.smoke else 'runs') / a.model
    out.mkdir(parents=True, exist_ok=True)

    random.seed(cfg['seed'])
    np.random.seed(cfg['seed'])
    torch.manual_seed(cfg['seed'])
    torch.backends.cudnn.benchmark = True
    device = torch.device('cuda')
    size = cfg['img_size']

    extra = {'img_size': size} if mc.get('fixed_size') else {}
    model = timm.create_model(mc['timm'], pretrained=True, num_classes=len(CLASSES), **extra).to(device)
    dc = timm.data.resolve_model_data_config(model)
    linear_only = mc.get('linear_only', False)
    if mc.get('grad_ckpt'):
        model.set_grad_checkpointing(True)   # tiết kiệm VRAM

    train_df, val_df, calib_df = load_rows('train'), load_rows('val'), load_rows('calib')
    eval_tf = eval_transform(size, dc['mean'], dc['std'])
    sampler = WeightedRandomSampler(torch.as_tensor(sample_weights(train_df)), len(train_df), replacement=True,
                                    generator=torch.Generator().manual_seed(cfg['seed']))
    train_dl = DataLoader(LeafSet(train_df, train_transform(size, dc['mean'], dc['std'])), batch,
                          sampler=sampler, drop_last=True, num_workers=cfg['num_workers'], pin_memory=True,
                          persistent_workers=cfg['num_workers'] > 0)
    # val nhỏ, đỡ tốn RAM
    val_dl = DataLoader(LeafSet(val_df, eval_tf), batch * 2, num_workers=1, pin_memory=True,
                        persistent_workers=True)

    head_epochs, total = cfg['head_epochs'], cfg['head_epochs'] + cfg['finetune_epochs']
    if a.smoke:
        head_epochs, total = 1, 2
    steps = min(a.smoke, len(train_dl)) if a.smoke else len(train_dl)
    steps -= steps % accum

    head_ids = {id(p) for p in model.get_classifier().parameters()}
    head = [p for p in model.parameters() if id(p) in head_ids]
    body = [p for p in model.parameters() if id(p) not in head_ids]
    opt = torch.optim.AdamW([{'params': head, 'lr': cfg['lr_head']}, {'params': body, 'lr': mc['lr']}],
                            weight_decay=mc['wd'])
    scaler = torch.amp.GradScaler('cuda')
    loss_fn = torch.nn.CrossEntropyLoss()

    start, best, bad, minutes = 0, -1.0, 0, 0.0
    last = out / 'last.pt'
    if last.exists() and not a.smoke:
        ck = torch.load(last, map_location='cpu', weights_only=False)
        model.load_state_dict(ck['model'])
        opt.load_state_dict(ck['opt'])
        scaler.load_state_dict(ck['scaler'])
        start, best, bad, minutes = ck['epoch'] + 1, ck['best'], ck['bad'], ck['minutes']
        print(f'tiếp tục từ epoch {start + 1}', flush=True)

    for epoch in range(start, total):
        frozen = linear_only or epoch < head_epochs
        if linear_only and epoch >= head_epochs + 8:
            break
        for p in body:
            p.requires_grad_(not frozen)
        model.train()
        if frozen:                       # đóng băng backbone
            model.eval()
            model.get_classifier().train()
        t0, running = time.time(), 0.0
        opt.zero_grad(set_to_none=True)
        torch.cuda.reset_peak_memory_stats()
        for step, (x, y) in enumerate(train_dl):
            if step >= steps:
                break
            # lr: warmup rồi cosine
            if not frozen:
                done = (epoch - head_epochs) * steps + step
                span = max(1, (total - head_epochs) * steps)
                f = (done + 1) / steps if done < steps else 0.5 * (1 + math.cos(math.pi * (done - steps) / max(1, span - steps)))
                opt.param_groups[0]['lr'] = min(cfg['lr_head'], 10 * mc['lr']) * f
                opt.param_groups[1]['lr'] = mc['lr'] * f
            x, y = x.to(device, non_blocking=True), y.to(device, non_blocking=True)
            with torch.autocast('cuda', dtype=torch.float16):
                loss = loss_fn(model(x), y)
            scaler.scale(loss / accum).backward()
            if (step + 1) % accum == 0:
                scaler.unscale_(opt)
                torch.nn.utils.clip_grad_norm_([p for p in model.parameters() if p.requires_grad], 5.0)
                scaler.step(opt)
                scaler.update()
                opt.zero_grad(set_to_none=True)
            running += loss.item()
            if step % 20 == 0 or step == steps - 1:
                write_json(out / 'progress.json', {'epoch': epoch + 1, 'epochs': total, 'step': step + 1, 'steps': steps,
                                                   'loss': running / (step + 1), 'seconds': time.time() - t0,
                                                   'updated': time.time()})
        train_s = time.time() - t0

        m, _, _ = evaluate(model, val_dl, val_df, device)
        epoch_min = (time.time() - t0) / 60
        minutes += epoch_min
        peak = torch.cuda.max_memory_allocated() / 1e9
        improved = m['score'] > best
        best = max(best, m['score'])
        bad = 0 if improved else (bad + 1 if not frozen else bad)
        if improved:
            save_torch(out / 'best.pt', {'model': model.state_dict(), 'timm': mc['timm'], 'classes': CLASSES,
                                         'img_size': size, 'mean': dc['mean'], 'std': dc['std'],
                                         'epoch': epoch + 1, 'metrics': m})
        row = {'epoch': epoch + 1, 'stage': 'head' if frozen else 'finetune', 'train_loss': running / max(1, steps),
               'val_f1': m['val_f1'], 'val_acc': m['val_acc'], 'pk_f1': m['pk_f1'], 'pk_acc': m['pk_acc'],
               'score': m['score'], 'best': int(improved), 'train_seconds': round(train_s), 'peak_vram_gb': round(peak, 2)}
        new = not (out / 'metrics.csv').exists()
        with open(out / 'metrics.csv', 'a', encoding='utf-8', newline='') as f:
            w = csv.DictWriter(f, fieldnames=list(row))
            if new:
                w.writeheader()
            w.writerow(row)
        print(' '.join(f'{k}={v:.4f}' if isinstance(v, float) else f'{k}={v}' for k, v in row.items()), flush=True)
        if not a.smoke:
            save_torch(last, {'model': model.state_dict(), 'opt': opt.state_dict(), 'scaler': scaler.state_dict(),
                              'epoch': epoch, 'best': best, 'bad': bad, 'minutes': minutes})
        if bad >= cfg['patience']:
            print('dừng sớm', flush=True)
            break

    # load mh tốt nhất, lưu logits
    ck = torch.load(out / 'best.pt', map_location='cpu', weights_only=False)
    model.load_state_dict(ck['model'])
    m, logits, y = evaluate(model, val_dl, val_df, device)
    np.savez_compressed(out / 'logits_val.npz', logits=logits, labels=y, paths=val_df.path.to_numpy(str))
    c_logits, c_y = predict(model, DataLoader(LeafSet(calib_df, eval_tf), batch * 2, num_workers=0), device)
    np.savez_compressed(out / 'logits_calib.npz', logits=c_logits, labels=c_y, paths=calib_df.path.to_numpy(str))
    p = logits.argmax(1)
    one = torch.zeros(1, 3, size, size, device=device)
    model.eval()
    with torch.no_grad(), torch.autocast('cuda', dtype=torch.float16):
        for _ in range(10):
            model(one)
        torch.cuda.synchronize()
        t0 = time.time()
        for _ in range(50):
            model(one)
        torch.cuda.synchronize()
    present = sorted(set(y))
    write_json(out / 'result.json', {
        'model': a.model, 'timm': mc['timm'], 'linear_only': linear_only,
        'params_m': round(sum(q.numel() for q in model.parameters()) / 1e6, 1),
        'best_epoch': ck['epoch'], **m,
        'per_class_f1': {CLASSES[i]: float(v) for i, v in zip(present, f1_score(y, p, labels=present, average=None, zero_division=0))},
        'confusion_val': {'labels': CLASSES, 'matrix': confusion_matrix(y, p, labels=range(len(CLASSES))).tolist()},
        'ms_per_image_gpu': round((time.time() - t0) / 50 * 1000, 2),
        'train_minutes': round(minutes, 1), 'batch': batch, 'accum': accum,
    })
    if last.exists():
        last.unlink()
    print('xong', a.model, f'score={m["score"]:.4f}', flush=True)


if __name__ == '__main__':
    try:
        main()
    except torch.cuda.OutOfMemoryError as e:
        print('HẾT BỘ NHỚ GPU:', e, flush=True)
        sys.exit(3)
