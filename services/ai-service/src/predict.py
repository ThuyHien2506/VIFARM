"""dự đoán bệnh từ ảnh lá"""
import argparse
import io
import json
import sys
from pathlib import Path

import numpy as np
import timm
import torch
import yaml
from PIL import Image, ImageOps

sys.path.insert(0, str(Path(__file__).resolve().parent / 'data'))
from dataset import ROOT, eval_transform  # noqa: E402

DISEASES = ['tylcv', 'late_blight', 'septoria', 'early_blight']   # 4 bệnh dùng bằng chứng ảnh


class Predictor:
    def __init__(self, model_dir='models/convnext_base', device='cpu', ckpt=None, calib=None):
        d = ROOT / model_dir
        ckpt = ROOT / ckpt if ckpt else d / 'best_fp16.pt'
        calib = ROOT / calib if calib else d / 'calib_lr.json'
        ck = torch.load(ckpt, map_location='cpu', weights_only=False)
        self.classes = ck['classes']
        self.model = timm.create_model(ck['timm'], pretrained=False, num_classes=len(self.classes))
        self.model.load_state_dict({k: v.float() for k, v in ck['model'].items()})
        self.model.eval().to(device)
        self.device = device
        self.tf = eval_transform(ck['img_size'], ck['mean'], ck['std'])
        cal = json.loads(Path(calib).read_text(encoding='utf-8'))
        self.t = cal['temperature']
        self.ro, self.nghi = cal['thresholds']['Rõ'], cal['thresholds']['Nghi ngờ']
        self.lr = cal['lr']['test']
        self.short = yaml.safe_load(open(ROOT / 'configs' / 'train.yaml', encoding='utf-8'))['resize_short']

    def level(self, p):
        return 'Rõ' if p >= self.ro else 'Nghi ngờ' if p >= self.nghi else 'Không thấy'

    @torch.no_grad()
    def __call__(self, img):
        img.draft('RGB', (self.short * 2, self.short * 2))   # giống lúc train
        img = ImageOps.exif_transpose(img).convert('RGB')
        scale = self.short / min(img.size)
        if scale < 1:
            img = img.resize((round(img.width * scale), round(img.height * scale)), Image.LANCZOS)
        buf = io.BytesIO()
        img.save(buf, 'JPEG', quality=92)
        buf.seek(0)
        img = Image.open(buf).convert('RGB')
        x =self.tf(img).unsqueeze(0).to(self.device)
        p = torch.softmax(self.model(x)[0].float().cpu() / self.t, 0).numpy()   # chia T để hiệu chỉnh
        i = int(np.argmax(p))
        out = {'label': self.classes[i], 'prob': round(float(p[i]), 4),
               'probs': {c: round(float(v), 4) for c, v in zip(self.classes, p)}, 'evidence': {}}
        for k in DISEASES:
            pk = float(p[self.classes.index(k)])
            lv = self.level(pk)
            out['evidence'][k] = {'prob': round(pk, 4), 'level': lv, 'LR': round(self.lr[k][lv]['LR'], 3)}
        return out


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument('images', nargs='+')
    ap.add_argument('--model-dir', default='models/convnext_base')
    ap.add_argument('--device', default='cuda' if torch.cuda.is_available() else 'cpu')
    a = ap.parse_args()
    pred = Predictor(a.model_dir, a.device)
    for f in a.images:
        with Image.open(f) as im:
            print(f, json.dumps(pred(im), ensure_ascii=False, indent=1))


if __name__ == '__main__':
    main()
