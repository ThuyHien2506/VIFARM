"""phân tích lỗi test, lớp khác, ktra chéo LR"""
import json
from pathlib import Path

import numpy as np
import pandas as pd

from measure_lr import CLASSES, DISEASES, level, lr_table, softmax

ROOT = Path(__file__).resolve().parents[1]
RUN = ROOT / 'outputs' / 'remote' / 'runs' / 'convnext_base'
REPEAT = 500


def load(split, t, man):
    d = np.load(RUN / f'logits_{split}.npz', allow_pickle=True)
    p = softmax(d['logits'] / t)
    return p, d['labels'], man.loc[d['paths']]


def auroc(pos, neg):
    r = pd.Series(np.r_[pos, neg]).rank().values[:len(pos)]
    return float((r.sum() - len(pos) * (len(pos) + 1) / 2) / (len(pos) * len(neg)))


def main():
    t = json.loads((RUN / 'calib_lr.json').read_text(encoding='utf-8'))['temperature']
    man = pd.read_csv(ROOT / 'data' / 'manifest.csv').set_index('path')
    p, y, info = load('test', t, man)
    pred, conf = p.argmax(1), p.max(1)
    out = {}
    cm = pd.crosstab(pd.Series([CLASSES[i] for i in y], name='true'), pd.Series([CLASSES[i] for i in pred], name='pred'))
    cm = cm.reindex(columns=CLASSES, fill_value=0)
    print(cm.to_string())
    out['confusion'] = {k: v for k, v in cm.to_dict(orient='index').items()}
    bs = CLASSES.index('bacterial_spot')
    out['acc'] = float((pred == y).mean())
    out['acc_without_bs'] = float((pred[y != bs] == y[y != bs]).mean())
    wrong = pred != y
    out['errors'] = int(wrong.sum())
    out['errors_bs'] = int((wrong & (y == bs)).sum())
    out['errors_conf_ge_0.8'] = int((wrong & (conf >= .8)).sum())
    out['conf_median_right'] = float(np.median(conf[~wrong]))
    out['conf_median_wrong'] = float(np.median(conf[wrong]))
    for th in (.3, .5, .6, .7, .8, .9):
        keep = conf >= th
        out[f'thr_{th}'] = {'kept': float(keep.mean()), 'acc_kept': float((pred[keep] == y[keep]).mean()),
                            'other_rejected': float((~keep)[y == CLASSES.index('other')].mean())}
    oth = y == CLASSES.index('other')
    out['msp_auroc_mosaic'] = auroc(conf[~oth], conf[oth])
    out['other_n'] = int(oth.sum())
    pv, yv, iv = load('val', t, man)
    o = iv.label.values == 'other'
    g = pd.DataFrame({'orig': iv.orig_label.values[o], 'src': iv.source.values[o],
                      'hit': pv.argmax(1)[o] == yv[o]}).groupby(['src', 'orig']).hit.agg(['size', 'mean'])
    print(g.to_string())
    out['other_val_recall'] = float((pv.argmax(1)[o] == yv[o]).mean())

    rng = np.random.default_rng(42)
    out['lr_cv'] = {}
    for name in DISEASES:
        k = CLASSES.index(name)
        lv = level(p[:, k])
        res = []
        lr_ro = []
        for _ in range(REPEAT):
            half = np.zeros(len(y), bool)
            for c in np.unique(y):
                idx = rng.permutation(np.where(y == c)[0])
                half[idx[:len(idx) // 2 + (rng.random() < .5) * (len(idx) % 2)]] = True
            for est, ev in ((half, ~half), (~half, half)):
                rows = lr_table(p[est], y[est], k)
                lrs = np.array([r['LR'] if r['LR'] else 1.0 for r in rows.values()])
                lr_ro.append(lrs[0])
                p0 = (y[est] == k).mean()
                h = p0 * lrs[lv[ev]] / (1 - p0 + p0 * lrs[lv[ev]])
                z = (y[ev] == k).astype(float)
                ll = lambda q: -np.mean(z * np.log(np.clip(q, 1e-6, 1)) + (1 - z) * np.log(np.clip(1 - q, 1e-6, 1)))
                row = {'ll_prior': ll(np.full(len(z), p0)), 'll_h': ll(h),
                       'br_prior': np.mean((p0 - z) ** 2), 'br_h': np.mean((h - z) ** 2)}
                for i, lname in enumerate(('ro', 'nghi', 'khong')):
                    m = lv[ev] == i
                    row[f'pred_{lname}'] = h[m].mean() if m.any() else np.nan
                    row[f'obs_{lname}'] = z[m].mean() if m.any() else np.nan
                    row[f'gap_{lname}'] = abs(row[f'pred_{lname}'] - row[f'obs_{lname}'])
                res.append(row)
        r = pd.DataFrame(res).mean().to_dict()
        r['better_share'] = float(np.mean([x['ll_h'] < x['ll_prior'] for x in res]))
        r['lr_ro_p2.5'], r['lr_ro_p97.5'] = (float(v) for v in np.percentile(lr_ro, [2.5, 97.5]))
        out['lr_cv'][name] = {a: float(b) for a, b in r.items()}
        # so với LR từ val
        rv = lr_table(pv, yv, k)
        lrs = np.array([x['LR'] if x['LR'] else 1.0 for x in rv.values()])
        z = (y == k).astype(float)
        p0 = z.mean()
        h = p0 * lrs[lv] / (1 - p0 + p0 * lrs[lv])
        out['lr_cv'][name]['ll_h_val_lr'] = float(-np.mean(z * np.log(np.clip(h, 1e-6, 1)) + (1 - z) * np.log(np.clip(1 - h, 1e-6, 1))))
    print(pd.DataFrame(out['lr_cv']).T.round(3).to_string())
    print(json.dumps({k: v for k, v in out.items() if k not in ('lr_cv', 'confusion')}, indent=1))
    (RUN / 'analyze_test.json').write_text(json.dumps(out, ensure_ascii=False, indent=1), encoding='utf-8')


if __name__ == '__main__':
    main()
