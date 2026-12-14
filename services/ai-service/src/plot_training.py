"""vẽ hình train"""
import json
import sys
from pathlib import Path

import matplotlib
matplotlib.use('Agg')
import matplotlib.pyplot as plt
import pandas as pd

ROOT = Path(__file__).resolve().parents[1]
RUNS = ROOT / 'outputs' / 'remote' / 'runs'
IN1K = {'mobilenetv3_large', 'efficientnet_b0', 'densenet121', 'resnet50', 'efficientnet_b3', 'maxvit_tiny'}
NAMES = {'convnext_base': 'ConvNeXt-Base', 'dinov2_large': 'DINOv2 ViT-L', 'mobilenetv3_large': 'MobileNetV3-L',
         'efficientnet_b0': 'EfficientNet-B0', 'resnet50': 'ResNet-50', 'maxvit_tiny': 'MaxViT-Tiny',
         'convnext_large': 'ConvNeXt-Large', 'efficientnetv2_s': 'EfficientNetV2-S', 'densenet121': 'DenseNet-121'}
plt.rcParams.update({'font.size': 9, 'font.family': 'DejaVu Sans'})


XANH, DO, DEN = '#0000FF', '#D62728', 'black'


def curve(out):
    m = pd.read_csv(RUNS / 'convnext_base' / 'metrics.csv')
    fig, ax = plt.subplots(figsize=(6.2, 3.2))
    ax.plot(m.epoch, m.val_f1, 'o-', ms=3, color=XANH, label='Macro-F1 tập kiểm định')
    ax.plot(m.epoch, m.pk_f1, 's--', ms=3, color=DO, label='Macro-F1 ảnh ruộng Pakistan')
    ax.set_xlabel('Epoch'); ax.set_ylabel('Macro-F1'); ax.set_ylim(0.6, 0.98)
    ax.axvline(2.5, color='grey', lw=0.8, ls=':')
    ax.text(1.5, 0.958, 'Giai đoạn 1', ha='center', fontsize=8); ax.text(9.5, 0.958, 'Giai đoạn 2', ha='center', fontsize=8)
    best = int(m.loc[m.score.idxmax(), 'epoch'])
    ax.axvline(best, color='grey', lw=0.8, ls='--', label='Epoch được chọn')
    ax2 = ax.twinx()
    ax2.plot(m.epoch, m.train_loss, '^-', ms=3, color=DEN, label='Loss huấn luyện')
    ax2.set_ylabel('Loss huấn luyện'); ax2.set_ylim(0, 1.0)
    h1, l1 = ax.get_legend_handles_labels(); h2, l2 = ax2.get_legend_handles_labels()
    ax.legend(h1 + h2, l1 + l2, loc='lower right', bbox_to_anchor=(0.99, 0.09), fontsize=8)
    ax.set_xticks(range(1, len(m) + 1))
    fig.tight_layout(); fig.savefig(out / 'hinh_7_1_duong_cong_convnext_base.pdf'); plt.close(fig)


def scatter(out):
    rows = []
    for d in sorted(RUNS.iterdir()):
        r = json.loads((d / 'result.json').read_text()); t = json.loads((d / 'test.json').read_text())
        rows.append({'m': d.name, 'p': r['params_m'], 'acc': t['test_acc'] * 100, 'in1k': d.name in IN1K})
    df = pd.DataFrame(rows)
    fig, ax = plt.subplots(figsize=(6.2, 3.4))
    for flag, mk, col, lab in ((True, 'o', XANH, 'Học trước trên ImageNet-1k'),
                               (False, 's', DO, 'Học trước trên dữ liệu lớn hơn')):
        g = df[df.in1k == flag]
        ax.scatter(g.p, g.acc, marker=mk, s=28, color=col, label=lab)
    for _, r in df.iterrows():
        if r.m in NAMES:
            ax.annotate(NAMES[r.m], (r.p, r.acc), textcoords='offset points', fontsize=7,
                        xytext=(-6, -2) if r.m == 'dinov2_large' else (4, 3),
                        ha='right' if r.m == 'dinov2_large' else 'left')
    ax.set_xscale('log'); ax.set_xlabel('Số tham số, triệu'); ax.set_ylabel('Độ chính xác trên PlantDoc, %')
    ax.legend(fontsize=8, loc='lower right'); ax.grid(alpha=0.3)
    fig.tight_layout(); fig.savefig(out / 'hinh_7_2_tham_so_va_kiem_thu.pdf'); plt.close(fig)


if __name__ == '__main__':
    out = Path(sys.argv[1]); out.mkdir(parents=True, exist_ok=True)
    curve(out); scatter(out)
    print('ok')
