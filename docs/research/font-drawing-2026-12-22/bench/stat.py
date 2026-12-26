import re,collections,statistics as st,sys
d=collections.defaultdict(list)
for l in open(sys.argv[1]):
    m=re.search(r'fp\.(old|new) run(\d) pass(\d) (\w+) ([\d.]+) ([\d.]+)',l)
    if m: d[m[4],m[1]].append((int(m[2]),float(m[5]),float(m[6])))
print('scene       old median [range]        new median [range]     ratio per run')
for s in dict.fromkeys(k[0] for k in d):
    o=[x[1] for x in d[s,'old']]; n=[x[1] for x in d[s,'new']]
    if not(o and n): continue
    rr=[]
    for r in sorted({x[0] for x in d[s,'old']}):
        a=[x[1] for x in d[s,'old'] if x[0]==r]; b=[x[1] for x in d[s,'new'] if x[0]==r]
        if a and b: rr.append(min(a)/min(b))
    print(f"{s:9} {st.median(o):6.2f} [{min(o):.2f}-{max(o):.2f}] n={len(o)}  {st.median(n):6.2f} [{min(n):.2f}-{max(n):.2f}] n={len(n)}  {' '.join('%.1f'%x for x in rr)}")
