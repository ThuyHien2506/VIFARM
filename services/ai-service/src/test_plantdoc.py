"""test trên PlantDoc"""
import argparse
import json
import sys
from pathlib import Path

import numpy as np
import pandas as pd
import timm
import torch
from sklearn.metrics import accuracy_score, confusion_matrix, f1_score, recall_score
from torch.utils.data import DataLoader

sys.path.insert(0, str(Path(__file__).resolve().parent / 'data'))
from dataset import CLASSES, ROOT, LeafSet, cache_path, eval_transform, load_rows  # noqa: E402

RUNS = ROOT / 'outputs' / 'runs'


@torch.no_grad()
def predict(model, df, tf):
    logits, labels = [], []
    for x, y in DataLoader(LeafSet(df, tf), 64, num_workers=4, pin_memory=True):
        with torch.autocast('cuda', dtype=torch.float16):
            logits.append(model(x.cuda(non_blocking=True)).float().cpu())
        labels.append(y)
    return torch.cat(logits).numpy(), torch.cat(labels).numpy()


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument('--only', help='chỉ chạy các mô hình này, cách nhau bằng dấu phẩy')
    a = ap.parse_args()
    test_df, val_df = load_rows('lr_test'), load_rows('val')
    missing = [p for p in test_df.path if not cache_path(p).exists()]
    if missing:
        sys.exit(f'thiếu {len(missing)} ảnh test đã thu nhỏ')
    names = a.only.split(',') if a.only else sorted(p.parent.name for p in RUNS.glob('*/result.json'))
    rows, failed = [], []
    for name in names:
        try:
            run = RUNS / name
            result = json.loads((run / 'result.json').read_text(encoding='utf-8'))
            ck = torch.load(run / 'best.pt', map_location='cpu', weights_only=False)
            extra = {'img_size': ck['img_size']} if 'dinov2' in ck['timm'] else {}
            model = timm.create_model(ck['timm'], pretrained=False, num_classes=len(CLASSES), **extra)
            model.load_state_dict(ck['model'])
            model.cuda().eval()
            tf = eval_transform(ck['img_size'], ck['mean'], ck['std'])
            # đo lại val cho chắc
            v_logits, v_y = predict(model, val_df, tf)
            val_check = float(accuracy_score(v_y, v_logits.argmax(1)))
            logits, y = predict(model, test_df, tf)
            p = logits.argmax(1)
            present = sorted(set(y))
            enough = [c for c in present if (y == c).sum() >= 10]
            m = {'model': name, 'val_score': result['score'], 'val_f1': result['val_f1'], 'val_acc': result['val_acc'],
                 'val_acc_check': val_check, 'test_images': len(y),
                 'test_acc': float(accuracy_score(y, p)),
                 'test_f1': float(f1_score(y, p, labels=present, average='macro', zero_division=0)),
                 'test_f1_classes_ge10': float(f1_score(y, p, labels=enough, average='macro', zero_division=0)),
                 'params_m': result['params_m']}
            np.savez_compressed(run / 'logits_test.npz', logits=logits, labels=y, paths=test_df.path.to_numpy(str))
            detail = {**m, 'per_class': {CLASSES[c]: {'images': int((y == c).sum()),
                                                      'recall': float(recall_score(y == c, p == c, zero_division=0))}
                                         for c in present},
                      'confusion_test': {'labels': CLASSES,
                                         'matrix': confusion_matrix(y, p, labels=range(len(CLASSES))).tolist()}}
            (run / 'test.json').write_text(json.dumps(detail, ensure_ascii=False, indent=1), encoding='utf-8')
            rows.append(m)
            print(f'OK  {name:20s} val_acc={val_check:.4f} (lúc train {result["val_acc"]:.4f}) '
                  f'test_acc={m["test_acc"]:.4f} test_f1={m["test_f1"]:.4f}', flush=True)
            del model
            torch.cuda.empty_cache()
        except Exception as e:
            failed.append(name)
            print(f'LỖI {name}: {type(e).__name__}: {str(e)[:300]}', flush=True)
    if rows and not a.only:   # xếp theo val
        pd.DataFrame(rows).sort_values('val_score', ascending=False).round(4).to_csv(
            ROOT / 'outputs' / 'reports' / 'test_plantdoc.csv', index=False, encoding='utf-8')
    print('lỗi:', failed or 'không', flush=True)
    sys.exit(1 if failed else 0)


if __name__ == '__main__':
    main()
