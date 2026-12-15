"""load ảnh, augment, trọng số lấy mẫu"""
import hashlib
import os
from concurrent.futures import ProcessPoolExecutor
from functools import partial
from pathlib import Path

import numpy as np
import pandas as pd
import yaml
from PIL import Image, ImageOps
from torch.utils.data import Dataset
from torchvision import transforms as T

ROOT = Path(__file__).resolve().parents[2]
CACHE = ROOT / 'data' / 'interim' / 'resized'
CLASSES = yaml.safe_load(open(ROOT / 'configs' / 'classes.yaml', encoding='utf-8'))['classes']


def load_rows(split):
    df = pd.read_csv(ROOT / 'data' / 'manifest.csv', dtype=str, keep_default_na=False)
    return df[df.split == split].reset_index(drop=True)


def cache_path(path):
    return CACHE / (hashlib.md5(path.encode('utf-8')).hexdigest() + '.jpg')


def resize_one(path, short):
    dst = cache_path(path)
    if dst.exists():
        return
    im = Image.open(ROOT / path)
    im.draft('RGB', (short * 2, short * 2))
    im = ImageOps.exif_transpose(im).convert('RGB')
    scale = short / min(im.size)
    if scale < 1:
        im = im.resize((round(im.width * scale), round(im.height * scale)), Image.LANCZOS)
    tmp = dst.with_suffix('.tmp')
    im.save(tmp, 'JPEG', quality=92)
    os.replace(tmp, dst)


def build_cache(splits, short, workers=6):
    CACHE.mkdir(parents=True, exist_ok=True)
    paths = [p for s in splits for p in load_rows(s).path]
    with ProcessPoolExecutor(workers) as ex:
        list(ex.map(partial(resize_one, short=short), paths, chunksize=32))
    return len(paths)


class LeafSet(Dataset):
    def __init__(self, df, transform):
        self.files = [cache_path(p) for p in df.path]
        self.labels = [CLASSES.index(c) for c in df.label]
        self.transform = transform

    def __len__(self):
        return len(self.files)

    def __getitem__(self, i):
        with Image.open(self.files[i]) as im:
            return self.transform(im.convert('RGB')), self.labels[i]


def train_transform(size, mean, std):
    return T.Compose([
        T.RandomResizedCrop(size, scale=(0.5, 1.0)),
        T.RandomHorizontalFlip(),
        T.RandomVerticalFlip(),
        T.RandomRotation(20),
        T.ColorJitter(0.3, 0.3, 0.3, 0.05),   # hue nhỏ, tránh mất màu lá vàng
        T.RandomApply([T.GaussianBlur(3)], p=0.2),
        T.ToTensor(),
        T.Normalize(mean, std),
    ])


def eval_transform(size, mean, std):
    return T.Compose([T.Resize(round(size / 0.875)), T.CenterCrop(size), T.ToTensor(), T.Normalize(mean, std)])


def sample_weights(df):
    """cân bằng lớp, nguồn lớn ko lấn át"""
    n = df.groupby(['label', 'source']).size()
    root = np.sqrt(n)
    share = root / root.groupby(level='label').transform('sum')
    per_image = share / n / df.label.nunique()
    return per_image.reindex(pd.MultiIndex.from_frame(df[['label', 'source']])).to_numpy()
