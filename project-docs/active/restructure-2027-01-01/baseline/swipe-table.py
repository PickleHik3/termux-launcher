#!/usr/bin/env python3
"""swipe-table.py [DIR]: the finger-swipe table, from DIR/turns.tsv (turns.sh; DIR is RAW/htc-swipes). For each movement and
build: late frames a swipe (mean, least to most), frames drawn a swipe (mean), the middle swipe's median frame time (the percentile
of #564's basetable.py), and where the swipes started and ended, by the app's own report."""
import sys, os, re, statistics as st, collections
d = sys.argv[1] if len(sys.argv) > 1 else os.environ['RAW'] + '/htc-swipes'
rows = collections.defaultdict(list)
for line in open(f'{d}/turns.tsv'):
    label, _round, movement, _number, _way, start, end, drawn, late, histogram = line.rstrip('\n').split('\t')
    rows[movement, label].append((int(drawn), int(late), {int(a): int(b) for a, b in re.findall(r'(\d+)ms=(\d+)', histogram)}, f'{start} > {end}'))
def median_frame(histogram):
    seen = 0
    for ms in sorted(histogram):
        seen += histogram[ms]
        if seen >= sum(histogram.values()) / 2:
            return ms

for (movement, label), swipes in sorted(rows.items()):
    late = [s[1] for s in swipes]
    print(f'{movement}, {label}: {len(swipes)} swipes, late {st.mean(late):.1f} ({min(late)} to {max(late)}), '
          f'drawn {st.mean(s[0] for s in swipes):.1f}, middle {st.median(median_frame(s[2]) for s in swipes)} ms, '
          f'{dict(collections.Counter(s[3] for s in swipes))}')
