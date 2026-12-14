"""kq theo nguồn ảnh"""
import argparse
from pathlib import Path

import numpy as np
import pandas as pd
from sklearn.metrics import accuracy_score, f1_score

ROOT = Path(__file__).resolve().parents[1]


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument('--run', default='outputs/remote/runs/convnext_base')
    run = ROOT / ap.parse_args().run
    src = pd.read_csv(ROOT / 'data' / 'manifest.csv').set_index('path').source
    rows = []
    for split in ('val', 'test'):
        d = np.load(run / f'logits_{split}.npz', allow_pickle=True)
        df = pd.DataFrame({'source': src.loc[d['paths']].values, 'y': d['labels'], 'p': d['logits'].argmax(1)})
        for name, g in df.groupby('source'):
            present = sorted(set(g.y))
            rows.append({'split': split, 'source': name, 'images': len(g), 'classes': len(present),
                         'acc': accuracy_score(g.y, g.p),
                         'macro_f1': f1_score(g.y, g.p, labels=present, average='macro', zero_division=0)})
    out = pd.DataFrame(rows).round(4)
    out.to_csv(run / 'per_source.csv', index=False)
    print(out.to_string(index=False))


if __name__ == '__main__':
    main()
