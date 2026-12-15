"""chia train/val/calib/test, chống rò rỉ"""
from pathlib import Path

import numpy as np
import pandas as pd
import yaml

from dedupe import UnionFind

ROOT = Path(__file__).resolve().parents[2]
SPLITS = ['train', 'val', 'calib', 'lr_test']


def md_table(t):
    head = [t.index.name or ''] + [str(c) for c in t.columns]
    lines = ['| ' + ' | '.join(head) + ' |', '|' + '---|' * len(head)]
    lines += ['| ' + ' | '.join([str(i)] + [str(v) for v in row]) + ' |' for i, row in zip(t.index, t.values)]
    return '\n'.join(lines)


def main():
    conf = yaml.safe_load(open(ROOT / 'configs' / 'split.yaml', encoding='utf-8'))
    classes = yaml.safe_load(open(ROOT / 'configs' / 'classes.yaml', encoding='utf-8'))['classes']
    rng = np.random.default_rng(conf['seed'])
    df = pd.read_csv(ROOT / 'data' / 'interim' / 'hashes.csv', dtype=str, keep_default_na=False)
    cfg = conf['sources']
    test_sources = {s for s, c in cfg.items() if 'lr_test' in c['ratios']}
    df['split'] = ''
    df['reason'] = ''

    def drop(mask, why):
        df.loc[mask & (df.reason == ''), 'reason'] = why

    in_test = df.source.isin(test_sources)
    drop(df.cluster.isin(df.cluster[in_test]) & ~in_test, 'gan_trung_voi_lr_test')
    drop(df.groupby('cluster')['label'].transform('nunique') > 1, 'cum_lech_nhan')
    drop(df[df.reason == ''].duplicated('md5').reindex(df.index, fill_value=False), 'trung_het')

    # giới hạn ảnh mỗi lớp
    for source, c in cfg.items():
        if 'cap' not in c:
            continue
        for _, idx in df[(df.source == source) & (df.reason == '')].groupby('orig_label').groups.items():
            if len(idx) > c['cap']:
                extra = rng.permutation(np.asarray(idx))[c['cap']:]
                df.loc[extra, 'reason'] = 'vuot_gioi_han'

    # unit = group + cụm trùng
    uf = UnionFind(len(df))
    for key in ('group', 'cluster'):
        for _, idx in df.groupby(key).indices.items():
            for j in idx[1:]:
                uf.union(int(idx[0]), int(j))
    df['unit'] = [uf.find(i) for i in range(len(df))]

    # chia theo nguồn, lớp
    kept = df[df.reason == '']
    owner = kept.drop_duplicates('unit').set_index('unit')[['source', 'label']]
    size = kept.groupby('unit').size()
    for (source, _), units in owner.groupby(['source', 'label']):
        ratios = cfg[source]['ratios']
        order = rng.permutation(units.index.to_numpy())
        order = sorted(order, key=lambda u: -size[u])
        total = size[units.index].sum()
        have = dict.fromkeys(ratios, 0)
        for u in order:
            s = max(ratios, key=lambda k: ratios[k] * total - have[k])
            have[s] += size[u]
            df.loc[(df.unit == u) & (df.reason == ''), 'split'] = s

    # calib, test: 1 ảnh/cụm
    for s in ('calib', 'lr_test'):
        part = df[df.split == s]
        dup = part.index[part.duplicated('cluster')]
        df.loc[dup, ['split', 'reason']] = ['', 'gan_trung_trong_tap_danh_gia']

    used = df[df.split != '']
    assert used.groupby('unit')['split'].nunique().max() == 1, 'một unit nằm ở hai tập'
    assert used.groupby('cluster')['split'].nunique().max() == 1, 'ảnh gần trùng nằm ở hai tập'
    assert not used.md5.duplicated().any(), 'còn ảnh trùng hệt'
    assert set(used[used.split == 'lr_test'].source) <= test_sources
    assert not used[used.source.isin(test_sources)].split.ne('lr_test').any()

    cols = ['path', 'source', 'orig_label', 'label', 'group', 'cluster', 'unit', 'split', 'reason']
    df[cols].to_csv(ROOT / 'data' / 'manifest.csv', index=False, encoding='utf-8')

    by_split = pd.crosstab(used.label, used.split).reindex(index=classes, columns=SPLITS, fill_value=0)
    by_split.loc['tổng'] = by_split.sum()
    by_split.index.name = 'lớp'
    report = ['# Thống kê dữ liệu', '', '## Số ảnh theo lớp và tập', '', md_table(by_split)]
    for s in SPLITS:
        part = used[used.split == s]
        if part.empty:
            continue
        t = pd.crosstab(part.label, part.source).reindex(index=classes, fill_value=0)
        t.index.name = 'lớp'
        report += ['', f'## Tập {s}: lớp theo nguồn', '', md_table(t)]
    reasons = pd.crosstab(df[df.reason != ''].reason, df[df.reason != ''].source)
    reasons.index.name = 'lý do bỏ'
    report += ['', '## Ảnh không dùng', '', md_table(reasons)]
    out = ROOT / 'outputs' / 'reports' / 'dataset_stats.md'
    out.parent.mkdir(parents=True, exist_ok=True)
    out.write_text('\n'.join(report) + '\n', encoding='utf-8')
    print('\n'.join(report))


if __name__ == '__main__':
    main()
