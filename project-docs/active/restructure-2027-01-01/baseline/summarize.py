#!/usr/bin/env python3
"""summarize.py [DIR]: cold start (TotalTime: median and quartiles as in #564) and missed frames, from DIR/start.tsv and frames.tsv."""
import sys, os, statistics as st, collections
d = sys.argv[1] if len(sys.argv) > 1 else os.environ['RAW'] + '/htc'
start, states = collections.defaultdict(list), collections.Counter()
for line in open(f'{d}/start.tsv'):
    label, rnd, _, state, total, _wait = line.rstrip('\n').split('\t')
    states[label, state] += 1
    for key in ((label, rnd), (label, 'all')):
        start[key].append(int(total))
print('launch states', dict(states))
for key in sorted(start):
    v = start[key]; q = st.quantiles(v, n=4)
    print('start', *key, f'n={len(v)} median={st.median(v)} middle half={q[0]}..{q[2]} range={min(v)}..{max(v)}')
frames = collections.defaultdict(dict)
for line in open(f'{d}/frames.tsv'):
    label, rnd, movement, *rest = line.rstrip('\n').split('\t')
    frames[movement, label][rnd] = dict(x.split('=') for x in rest)
for (movement, label), rounds in sorted(frames.items()):
    def col(k): return [int(rounds[r][k].rstrip('ms')) for r in sorted(rounds)]
    m, f = col('missed'), col('frames')
    print('frames', movement, label, f'missed mean={st.mean(m):.1f} rounds={m} drawn mean={st.mean(f):.1f} rounds={f} p50={col("p50")} p90={col("p90")}')
