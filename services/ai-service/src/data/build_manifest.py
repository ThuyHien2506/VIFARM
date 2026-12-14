"""quét ảnh, tính md5 + pHash"""
import csv
import hashlib
import io
import re
from concurrent.futures import ProcessPoolExecutor
from pathlib import Path

import numpy as np
import yaml
from PIL import Image, ImageOps

ROOT = Path(__file__).resolve().parents[2]
EXT = {'.jpg', '.jpeg', '.png'}
N = 32
DCT = np.cos(np.pi * (2 * np.arange(N) + 1)[None, :] * np.arange(N)[:, None] / (2 * N))


def phash(im):
    a = np.asarray(im.convert('L').resize((N, N), Image.LANCZOS), dtype=np.float64)
    low = (DCT @ a @ DCT.T)[:8, :8].ravel()
    bits = low > np.median(low[1:])
    return int(''.join('1' if b else '0' for b in bits), 2)


def hash_file(path):
    try:
        data = Path(path).read_bytes()
        im = Image.open(io.BytesIO(data))
        im.draft('RGB', (256, 256))
        im = ImageOps.exif_transpose(im)
        return hashlib.md5(data).hexdigest(), f'{phash(im):016x}', ''
    except Exception as e:  # ảnh hỏng thì ghi lại
        return '', '', f'{type(e).__name__}: {e}'


def group_key(source, folder, name):
    """cùng group thì chung tập"""
    stem = Path(name).stem
    if source == 'bd1':  # ảnh chụp liên tiếp = cùng cây
        m = re.search(r'IMG_(\d+)', stem)
        if m:
            return f'bd1:{folder}:{int(m.group(1)) // 10}'
    if source == 'tv':  # bản xoay
        return f'tv:{folder}:{re.sub(r"_[0-9]+$", "", stem)}'
    if source == 'wur':  # ô cắt cùng 1 ảnh
        return f'wur:{stem.rsplit("_", 2)[0]}'
    return f'{source}:{folder}:{name}'


def crop_wur(cfg):
    out = ROOT / cfg['root']
    src = ROOT / cfg['crop_from']
    if not (ROOT / cfg['crop_csv']).exists():
        return
    rows = list(csv.DictReader(open(ROOT / cfg['crop_csv'], encoding='utf-8')))
    cache = {}
    for r in sorted(rows, key=lambda r: r['filename']):
        x, y = int(r['xmin']), int(r['ymin'])
        dst = out / r['status'] / f"{r['filename']}_{y}_{x}.jpg"
        if dst.exists():
            continue
        if r['filename'] not in cache:
            cache = {r['filename']: Image.open(src / f"{r['filename']}.jpg").convert('RGB')}
        im = cache[r['filename']]
        if x + 299 > im.width or y + 299 > im.height:
            continue
        dst.parent.mkdir(parents=True, exist_ok=True)
        im.crop((x, y, x + 299, y + 299)).save(dst, quality=95)


def main():
    conf = yaml.safe_load(open(ROOT / 'configs' / 'classes.yaml', encoding='utf-8'))
    rows = []
    for source, cfg in conf['sources'].items():
        if 'crop_csv' in cfg:
            crop_wur(cfg)
        found = 0
        for folder, label in cfg['folders'].items():
            assert label in conf['classes'], f'lớp lạ: {label}'
            for parent in cfg.get('parents', ['']):
                d = ROOT / cfg['root'] / parent / folder
                if not d.is_dir():
                    continue
                for p in sorted(d.iterdir()):
                    if p.suffix.lower() in EXT:
                        rows.append({'path': p.relative_to(ROOT).as_posix(), 'source': source, 'orig_label': folder,
                                     'label': label, 'group': group_key(source, folder, p.name)})
                        found += 1
        print(f'{source:9s} {found:6d} ảnh')

    with ProcessPoolExecutor() as ex:
        hashes = ex.map(hash_file, [str(ROOT / r['path']) for r in rows], chunksize=64)
        for r, (md5, ph, err) in zip(rows, hashes):
            r.update(md5=md5, phash=ph, error=err)

    out = ROOT / 'data' / 'interim' / 'files.csv'
    out.parent.mkdir(parents=True, exist_ok=True)
    with open(out, 'w', encoding='utf-8', newline='') as f:
        w = csv.DictWriter(f, fieldnames=list(rows[0]))
        w.writeheader()
        w.writerows(rows)
    bad = [r for r in rows if r['error']]
    print(f'tổng {len(rows)} ảnh, lỗi đọc {len(bad)} -> {out.relative_to(ROOT)}')
    for r in bad[:10]:
        print('  lỗi:', r['path'], r['error'])


if __name__ == '__main__':
    main()
