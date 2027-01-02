#!/usr/bin/env python3
"""Counts the references that break the module layering of plan.md, and holds them.

    boundaries.py                  the modules, and what each has out of bounds
    boundaries.py --check          fails on a reference that boundaries.txt does not list, and on a line there
                                   that is no longer in the tree; scripts/contract-tests.sh runs it
    boundaries.py --write          takes the lines that are gone out of boundaries.txt
                  --write --moved  and lets new ones in while the total does not rise: a class changed its module
                  --write --raise  and lets the total rise: only on the developer's word

It reads text, in every source folder but the tests': a name in a comment counts, a name used inside its own
package does not, and a wildcard import of the app's packages is refused, for it hides what it names. In app/ the
package says which module a file is for; outside it the folder does (core/platform is core:platform).
"""
import collections,os,re,subprocess,sys
HERE=os.path.dirname(os.path.abspath(__file__))
R=[ # longest prefix wins
 ('app/settings','core:settings'),('app/state','core:settings'),('app/page','core:model'),('app/things','core:model'),('app/window','core:model'),('app/event','core:model'),('app/models','core:model'),('app/journal','core:model'),
 ('app/haptics','core:platform'),('app/touch','core:platform'),('app/network','core:platform'),('app/memory','core:platform'),('app/processlimit','core:platform'),('app/diagnostics','core:platform'),
 ('app/notice','core:notice'),('app/launcher/model','core:model'),('app/controlbar/dock/model','core:model'),
 ('ai','service:ai'),('app/install','service:install'),('app/store','service:install'),('privileged','service:privileged'),
 ('app/launcher/data','service:apps'),('app/launcher/icon','service:apps'),('app/launcher/notifications','service:apps'),
 ('app/colours','ui:look'),('app/material','ui:look'),('app/look','ui:look'),('app/theme','ui:look'),('app/fonts','ui:look'),
 ('app/chrome','ui:glass'),('app/glass','ui:glass'),
 ('app/chrome/wallpaper','feature:wallpaper'),('app/chrome/scene','feature:wallpaper'),
 ('app/controlbar','feature:dock'),('app/dock','feature:dock'),('app/statusbar','feature:dock'),
 ('app/tiling','feature:desktop'),('app/wall','feature:desktop'),('app/place','feature:desktop'),('app/overview','feature:desktop'),('app/leader','feature:desktop'),('app/sight','feature:desktop'),
 ('app/launcher','feature:home'),('app/azrail','feature:home'),('app/surfaces','feature:home'),
 ('app/launcher/drawer','feature:drawer'),('app/launcher/az','feature:drawer'),
 ('app/launcher/widget','feature:widgets'),
 ('app/editmode','surface:editmode'),('app/controlbar/dock/editor','surface:editmode'),('app/controlbar/dock/edit','surface:editmode'),
 ('app/terminal','feature:terminal'),('app/terminal/inappkeyboard','feature:keyboard'),('app/terminal/extrakeys','feature:keyboard'),('app/terminal/inappkeyboard/voice','feature:voice'),
 ('app/assistant','feature:assistant'),
 ('app/x11','feature:linux'),('app/wayland','feature:linux'),('app/sound','feature:linux'),
 ('app/fragments','surface:settings-ui'),('app/activities','surface:settings-ui'),('filepicker','surface:settings-ui'),
 ('app/setup','surface:setup'),('app/upgrade','surface:setup'),('app/tips','surface:help'),('app/help','surface:help'),
 ('launcherctl','surface:launcherctl'),('app/api','surface:launcherctl'),
 ('app','shell'),
 ('com/alibaba/mnnllm','vendor:mnn'),('com/github/mmin18','vendor:blur'), # not under com/termux
]
R.sort(key=lambda x:-len(x[0]))
HUB={'ReducedMotion':'core:platform','AnimationSpeed':'core:platform','Spring':'core:platform','AppEdition':'core:platform'}
AIW=re.compile(r'^(Layered|TaiLayered)')
LAYERS={'vendor':-1,'core':0,'service':1,'ui':1,'feature':2,'surface':3,'shell':4}
rank=lambda m:LAYERS[m.split(':')[0]]
SOURCE=re.compile(r'(.+?)/src/(?!test|androidTest)[^/]+/(?:java|aidl)/(.+)\.(?:java|kt|aidl)$')
VENDORS=('terminal-emulator','terminal-view','termux-shared','termux-am-library','inapp-keyboard','x11-server','wayland-host','phonon-host','repath')
def mod(path):
    """The module a source file is for, or None for a folder or a package of app/ that is not known here."""
    root,name=SOURCE.match(path).groups()
    if root!='app':
        m=root.replace('/',':')
        return m if m.split(':')[0] in LAYERS else 'vendor:'+m if m.split(':')[0] in VENDORS else None
    d,n=os.path.split(name.removeprefix('com/termux/'))
    if d=='app': return HUB.get(n,'shell')   # a package under it that has no line in R is not the shell's
    if d=='ai' and AIW.match(n): return 'feature:wallpaper'
    return next((m for p,m in R if p!='app' and (d==p or d.startswith(p+'/'))),None)
pat=re.compile(r'com\.termux\.(?:app|ai|launcherctl|privileged|filepicker)(?:\.[a-z0-9_]+)*\.[A-Z]\w+')
wildcard=re.compile(r'^import (?:static )?com\.termux\.(?:app|ai|launcherctl|privileged|filepicker)(?:\.[a-z0-9_]+)*\.\*;?',re.M)
coreok={("ui:glass","ui:look"),('core:settings','core:model'),('core:settings','core:platform'),('core:model','core:platform'),('core:notice','core:platform'),('core:notice','core:model')}
def bad(a,b,target):
    """Whether module a may not name the class target of module b: it sees the layers under it, nothing beside it."""
    if a=='shell' or (a,b) in coreok: return False
    if a.startswith('surface:') and b.startswith('feature:'): return not target.split('.')[-2]=='api'
    return rank(a)<=rank(b)
def references(files):
    """(module, class, module, class, out of bounds?) for each class of another module that a file names."""
    at={SOURCE.match(p)[2].replace('/','.'):mod(p) for p in files}
    for p,src in files.items():
        a=mod(p); me=os.path.basename(p).rsplit('.',1)[0]
        for fq in set(pat.findall(src)):
            b=at.get(fq)
            if b and a!=b: yield a,me,b,fq.split('.')[-1],bad(a,b,fq)
def read(root):
    ls=subprocess.run(['git','-C',root,'ls-files','-co','--exclude-standard','--','*.java','*.kt','*.aidl'],capture_output=True,text=True,check=True).stdout
    files={p:open(os.path.join(root,p),errors='ignore').read() for p in ls.splitlines() if SOURCE.match(p) and os.path.exists(os.path.join(root,p))}
    lost=sorted({os.path.dirname(p) for p in files if mod(p) is None})
    if lost: sys.exit('boundaries: no module for these packages; give each a line in R (or VENDORS) of boundaries.py:\n  '+'\n  '.join(lost))
    wild=sorted(p for p in files if wildcard.search(files[p]))
    if wild: sys.exit('boundaries: a wildcard import hides what it names; name the classes:\n  '+'\n  '.join(wild))
    return files
def report(files,refs):
    loc=collections.Counter(); nf=collections.Counter()
    for p,src in files.items(): loc[mod(p)]+=src.count('\n'); nf[mod(p)]+=1
    print('modules:');[print(f'  {m:24}{nf[m]:5} files {loc[m]:7} loc') for m in sorted(loc,key=lambda m:(rank(m),-loc[m]))]
    out=[r for r in refs if r[4]]
    print('violating refs',len(out),'of',len(refs))
    to=collections.defaultdict(collections.Counter); tcls=collections.defaultdict(collections.Counter)
    for a,_,b,t,_ in out: to[a][b]+=1; tcls[a][t]+=1
    for a in sorted(to,key=lambda m:(rank(m),-sum(to[m].values()))):
        print(f'\n{a}: {sum(to[a].values())} refs out-of-bounds -> '+', '.join(f'{b.split(":")[-1]} {n}' for b,n in to[a].most_common(9)))
        print('    classes: '+', '.join(f'{t}({n})' for t,n in tcls[a].most_common(8)))
def hold(what,now,args,kind=lambda line:'',why='NEW breaks the layering of plan.md: reach the class another way'):
    """Holds the lines against what.txt beside this file. kind sorts them into counts of which none may rise."""
    listed=os.path.join(HERE,what+'.txt'); C=collections.Counter
    held=open(listed).read().splitlines() if os.path.exists(listed) else []
    new=C(now)-C(held); gone=C(held)-C(now); had=C(map(kind,held))
    for l,n in new.items(): print('NEW  ',l,*([f'({n} times)'] if n>1 else []))
    if '--write' in args:
        up=[f'{k or "the total"} rose from {had[k]} to {n}' for k,n in C(map(kind,now)).items() if n>had[k]]
        if new and '--raise' not in args and ('--moved' not in args or up):
            sys.exit(f'{what}: nothing written, for NEW is not let in: {"; ".join(up) or "no count rose, so --moved takes it"} (see the top of boundaries.py)')
        open(listed,'w').write(''.join(l+'\n' for l in sorted(now))); return print(f'{what}: {len(held)} to {len(now)}')
    for l,n in gone.items(): print('GONE ',l,*([f'({n} times)'] if n>1 else []))
    if new: print(f'{what}: {why}')
    if gone: print(f'{what}: GONE is no longer in the tree: run {what}.py --write and commit {what}.txt')
    print(f'{what}: {len(now)} in the tree, {len(held)} listed')
    return 1 if new or gone else 0
def tree():
    return read(subprocess.run(['git','-C',HERE,'rev-parse','--show-toplevel'],capture_output=True,text=True,check=True).stdout.strip())
def main(args):
    files=tree(); refs=list(references(files))
    if not args: return report(files,refs)
    return hold('boundaries',[f'{a} {s} -> {b} {t}' for a,s,b,t,out in refs if out],args)
if __name__=='__main__': sys.exit(main(sys.argv[1:]))
