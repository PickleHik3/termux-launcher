import json,collections,os,re
base='app/src/main/java/com/termux'
R=[ # longest prefix wins
 ('app/settings','core:settings'),('app/page','core:model'),('app/things','core:model'),('app/window','core:model'),('app/event','core:model'),('app/models','core:model'),('app/journal','core:model'),
 ('app/haptics','core:platform'),('app/touch','core:platform'),('app/network','core:platform'),('app/memory','core:platform'),('app/processlimit','core:platform'),('app/diagnostics','core:platform'),
 ('app/notice','core:notice'),('app/launcher/model','core:model'),
 ('ai','service:ai'),('app/install','service:install'),('app/store','service:install'),('privileged','service:privileged'),
 ('app/launcher/data','service:apps'),('app/launcher/icon','service:apps'),('app/launcher/notifications','service:apps'),
 ('app/colours','ui:look'),('app/material','ui:look'),('app/look','ui:look'),('app/theme','ui:look'),('app/fonts','ui:look'),
 ('app/chrome','ui:glass'),('app/glass','ui:glass'),
 ('app/chrome/wallpaper','feature:wallpaper'),('app/chrome/scene','feature:wallpaper'),
 ('app/controlbar','feature:dock'),('app/dock','feature:dock'),('app/statusbar','feature:dock'),
 ('app/tiling','feature:desktop'),('app/wall','feature:desktop'),('app/place','feature:desktop'),('app/overview','feature:desktop'),('app/leader','feature:desktop'),
 ('app/launcher','feature:home'),('app/azrail','feature:home'),('app/surfaces','feature:home'),
 ('app/launcher/drawer','feature:drawer'),('app/launcher/az','feature:drawer'),
 ('app/launcher/widget','feature:widgets'),
 ('app/editmode','feature:editmode'),('app/controlbar/dock/editor','feature:editmode'),('app/controlbar/dock/edit','feature:editmode'),
 ('app/terminal','feature:terminal'),('app/terminal/inappkeyboard','feature:keyboard'),('app/terminal/extrakeys','feature:keyboard'),('app/terminal/inappkeyboard/voice','feature:voice'),
 ('app/assistant','feature:assistant'),
 ('app/x11','feature:linux'),('app/wayland','feature:linux'),('app/sound','feature:linux'),
 ('app/fragments','feature:settings-ui'),('app/activities','feature:settings-ui'),('filepicker','feature:settings-ui'),
 ('app/setup','feature:setup'),('app/upgrade','feature:setup'),('app/tips','feature:help'),('app/help','feature:help'),
 ('launcherctl','feature:launcherctl'),('app/api','feature:launcherctl'),
 ('app','shell'),
]
R.sort(key=lambda x:-len(x[0]))
HUB={'ReducedMotion':'core:platform','AnimationSpeed':'core:platform','Spring':'core:platform','AppEdition':'core:platform'}
AIW=re.compile(r'^(Layered|TaiLayered)')
def mod(rel):
    n=os.path.basename(rel)[:-5]; d=os.path.dirname(rel)
    if d=='app' and n in HUB: return HUB[n]
    if d=='ai' and AIW.match(n): return 'feature:wallpaper'
    for p,m in R:
        if d==p or d.startswith(p+'/'): return m
    raise Exception(rel)
files={}
for d,_,fs in os.walk(base):
    for f in fs:
        if f.endswith('.java'):
            p=os.path.join(d,f); files[os.path.relpath(p,base)]=open(p,errors='ignore').read()
cls={'com.termux.'+r[:-5].replace('/','.'):r for r in files}
pat=re.compile(r'com\.termux\.(?:app|ai|launcherctl|privileged|filepicker)(?:\.[a-z0-9_]+)*\.[A-Z]\w+')
rank=lambda m:{'core':0,'service':1,'ui':1,'feature':2,'shell':3}[m.split(':')[0]]
E=collections.defaultdict(list); loc=collections.Counter(); nf=collections.Counter()
for rel,src in files.items():
    a=mod(rel); loc[a]+=src.count('\n'); nf[a]+=1
    for fq in set(pat.findall(src)):
        if fq in cls:
            b=mod(cls[fq])
            if a!=b: E[(a,b)].append((rel,os.path.basename(cls[fq])[:-5]))
def bad(a,b):
    ra,rb=rank(a),rank(b)
    if a=='shell': return False
    if ra<rb: return True
    if ra==rb: return True   # siblings in a layer do not see each other (core modules excepted below)
    return False
coreok={("ui:glass","ui:look"),('core:settings','core:model'),('core:settings','core:platform'),('core:model','core:platform'),('core:notice','core:platform'),('core:notice','core:model')}
out={}
for (a,b),v in E.items():
    if (a,b) in coreok: continue
    if bad(a,b): out[(a,b)]=v
tot=sum(len(v) for v in out.values())
print('modules:');[print(f'  {m:20}{nf[m]:5} files {loc[m]:7} loc') for m in sorted(loc,key=lambda m:(rank(m),-loc[m]))]
print('violating refs',tot,'of',sum(len(v) for v in E.values()))
# per source module: refs to cut, and per target
src=collections.defaultdict(lambda: collections.Counter()); inb=collections.Counter(); tcls=collections.defaultdict(collections.Counter)
for (a,b),v in out.items():
    src[a][b]+=len(v); inb[b]+=len(v)
    for s,t in v: tcls[a][t]+=1
for a in sorted(src,key=lambda m:(rank(m),-sum(src[m].values()))):
    print(f'\n{a}: {sum(src[a].values())} refs out-of-bounds -> '+', '.join(f'{b.split(":")[-1]} {n}' for b,n in src[a].most_common(9)))
    print('    classes: '+', '.join(f'{t}({n})' for t,n in tcls[a].most_common(8)))
json.dump({f'{a}>{b}':v for (a,b),v in out.items()},open('/tmp/bad2.json','w'))
