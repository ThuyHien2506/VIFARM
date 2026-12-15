"""gom ảnh trùng"""
from pathlib import Path

import numpy as np
import pandas as pd
import yaml
from PIL import Image, ImageOps

ROOT = Path(__file__).resolve().parents[2]


def thumbnail(path):
    im = Image.open(ROOT / path)
    im.draft('RGB', (256, 256))
    im = ImageOps.exif_transpose(im).convert('RGB')
    return np.asarray(im.resize((64, 64), Image.LANCZOS), dtype=np.float32)


class UnionFind:
    def __init__(self, n):
        self.p = list(range(n))

    def find(self, i):
        while self.p[i] != i:
            self.p[i] = self.p[self.p[i]]
            i = self.p[i]
        return i

    def union(self, a, b):
        a, b = self.find(a), self.find(b)
        if a != b:
            self.p[max(a, b)] = min(a, b)


def main():
    conf = yaml.safe_load(open(ROOT / 'configs' / 'split.yaml', encoding='utf-8'))
    dist, max_diff = conf['dedupe']['max_distance'], conf['dedupe']['max_pixel_diff']
    df = pd.read_csv(ROOT / 'data' / 'interim' / 'files.csv', dtype=str, keep_default_na=False)
    df = df[df['error'] == ''].reset_index(drop=True)

    uf = UnionFind(len(df))
    h = np.array([int(x, 16) for x in df['phash']], dtype=np.uint64)
    thumbs = {}
    for i in range(len(h) - 1):
        for j in np.nonzero(np.bitwise_count(h[i + 1:] ^ h[i]) <= dist)[0]:
            a, b = i, i + 1 + int(j)
            for k in (a, b):
                if k not in thumbs:
                    thumbs[k] = thumbnail(df['path'][k])
            if np.abs(thumbs[a] - thumbs[b]).mean() <= max_diff:
                uf.union(a, b)
    for _, idx in df.groupby('md5').indices.items():
        for j in idx[1:]:
            uf.union(int(idx[0]), int(j))

    df['cluster'] = [uf.find(i) for i in range(len(df))]
    df.to_csv(ROOT / 'data' / 'interim' / 'hashes.csv', index=False, encoding='utf-8')

    g = df.groupby('cluster').agg(n=('path', 'size'), sources=('source', 'nunique'), labels=('label', 'nunique'))
    print(f'{len(df)} ảnh, {len(g)} cụm (Hamming <= {dist} và chênh lệch ảnh thu nhỏ <= {max_diff})')
    print(f'cụm có từ 2 ảnh: {(g.n > 1).sum()}, ảnh nằm trong đó: {g.n[g.n > 1].sum()}, cụm lớn nhất: {g.n.max()}')
    print(f'cụm nối nhiều nguồn: {(g.sources > 1).sum()}, cụm lệch nhãn: {(g.labels > 1).sum()}')
    pairs = df[df.cluster.isin(g.index[g.sources > 1])].groupby('cluster')['source'].agg(lambda s: '+'.join(sorted(set(s))))
    print(pairs.value_counts().to_string())


if __name__ == '__main__':
    main()
