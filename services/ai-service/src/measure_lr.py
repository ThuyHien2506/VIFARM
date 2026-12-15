"""tìm T, tính ECE + LR"""
import argparse
import json
from pathlib import Path

import numpy as np

CLASSES = ['late_blight', 'early_blight', 'bacterial_spot', 'tylcv', 'spider_mite', 'leaf_mold', 'septoria',
           'target_spot', 'healthy', 'other']
DISEASES = ['tylcv', 'late_blight', 'septoria', 'early_blight', 'bacterial_spot']
RO, NGHI = 0.8, 0.3
LEVELS = ['Rõ', 'Nghi ngờ', 'Không thấy']


def softmax(z):
    z = z - z.max(1, keepdims=True)
    e = np.exp(z)
    return e / e.sum(1, keepdims=True)


def nll(logits, y, t):
    p = softmax(logits / t)
    return float(-np.log(p[np.arange(len(y)), y] + 1e-12).mean())


def fit_t(logits, y):
    grid = np.exp(np.linspace(np.log(0.05), np.log(20), 2000))
    return float(grid[np.argmin([nll(logits, y, t) for t in grid])])


def ece(p, y, bins=15):
    conf, pred = p.max(1), p.argmax(1)
    edges = np.linspace(0, 1, bins + 1)
    total = 0.0
    for lo, hi in zip(edges[:-1], edges[1:]):
        m = (conf > lo) & (conf <= hi)
        if m.any():
            total += m.mean() * abs((pred[m] == y[m]).mean() - conf[m].mean())
    return float(total)


def level(pk):
    return np.where(pk >= RO, 0, np.where(pk >= NGHI, 1, 2))


def lr_table(p, y, k):
    lv = level(p[:, k])
    pos, neg = y == k, y != k
    n1, n2 = int(pos.sum()), int(neg.sum())
    rows = {}
    for i, name in enumerate(LEVELS):
        a, c = int((lv[pos] == i).sum()), int((lv[neg] == i).sum())
        if a == 0 and c == 0:   # ko có ảnh thì bỏ
            rows[name] = {'a': a, 'n1': n1, 'c': c, 'n2': n2, 'LR': None, 'CI95': None}
            continue
        aa, cc, nn1, nn2 = (a + .5, c + .5, n1 + 1, n2 + 1) if 0 in (a, c, n1 - a, n2 - c) else (a, c, n1, n2)
        lr = (aa / nn1) / (cc / nn2)
        se = np.sqrt(1 / aa - 1 / nn1 + 1 / cc - 1 / nn2)
        rows[name] = {'a': a, 'n1': n1, 'c': c, 'n2': n2, 'LR': float(lr),
                      'CI95': [float(np.exp(np.log(lr) - 1.96 * se)), float(np.exp(np.log(lr) + 1.96 * se))]}
    return rows


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument('--run', default='outputs/remote/runs/convnext_base')
    run = Path(ap.parse_args().run)
    d = {s: np.load(run / f'logits_{s}.npz', allow_pickle=True) for s in ('calib', 'val', 'test')}
    t = fit_t(d['calib']['logits'], d['calib']['labels'])
    out = {'temperature': t, 'thresholds': {'Rõ': RO, 'Nghi ngờ': NGHI}, 'ece': {}, 'lr': {}}
    print(f'T = {t:.3f} (tìm trên {len(d["calib"]["labels"])} ảnh calib)\n')
    print(f'{"tập":6s} {"ảnh":>5s} {"ECE trước":>10s} {"ECE sau":>8s} {"NLL trước":>10s} {"NLL sau":>8s}')
    for s, v in d.items():
        z, y = v['logits'], v['labels']
        e0, e1 = ece(softmax(z), y), ece(softmax(z / t), y)
        out['ece'][s] = {'images': len(y), 'before': e0, 'after': e1, 'nll_before': nll(z, y, 1), 'nll_after': nll(z, y, t)}
        print(f'{s:6s} {len(y):5d} {e0:10.3f} {e1:8.3f} {nll(z, y, 1):10.3f} {nll(z, y, t):8.3f}')
    for s in ('val', 'test'):
        p, y = softmax(d[s]['logits'] / t), d[s]['labels']
        out['lr'][s] = {}
        print(f'\nLR trên tập {s} (ngưỡng Rõ >= {RO}, Nghi ngờ >= {NGHI})')
        for name in DISEASES:
            rows = lr_table(p, y, CLASSES.index(name))
            out['lr'][s][name] = rows
            print(f'  {name:15s}' + ''.join(
                f' | {lv}: ' + (f'{r["LR"]:6.2f} [{r["CI95"][0]:.2f}-{r["CI95"][1]:.2f}]' if r['LR'] else '   —  ')
                + f' ({r["a"]}/{r["n1"]} vs {r["c"]}/{r["n2"]})' for lv, r in rows.items()))
    (run / 'calib_lr.json').write_text(json.dumps(out, ensure_ascii=False, indent=1), encoding='utf-8')
    print(f'\nđã ghi {run / "calib_lr.json"}')


if __name__ == '__main__':
    main()
