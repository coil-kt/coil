from pathlib import Path
from statistics import median as med
from collections import defaultdict
import csv,sys,json
partial='--partial' in sys.argv
xs=[]
for f in sorted(Path('matched').glob('round*.csv')):
    with f.open() as fp:xs.extend([r for r in csv.DictReader(fp) if r['warm']=='0'])
if not partial:assert len(xs)==4*9*24*2
rows=[]
def save(path,rs):
    with open(path,'w',newline='') as fp:
        writer=csv.DictWriter(fp,fieldnames=list(rs[0]))
        writer.writeheader();writer.writerows(rs)
for a,b in zip(xs[::2],xs[1::2]):
    assert a['first']==a['build'] and b['first']==a['first']
    if a['build']=='changed':a,b=b,a
    assert a['build']=='main' and b['build']=='changed'
    assert all(a[k]==b[k] for k in ('scenario','round','block','first','hits','rows'))
    r={k:a[k] for k in ('scenario','round','block','first')}
    for k,tag,scale in [('elapsed_ns','wall',80000),('cpu_ns','cpu',80000),('thread_bytes','bytes',80)]:
        r[tag+'_main']=int(a[k])/scale
        r[tag+'_changed']=int(b[k])/scale
        r[tag+'_pct']=100*(int(b[k])/int(a[k])-1)
    rows.append(r)
summary=[]
for mode in 'grid plain offset placeholder callback bare painter sub defer'.split():
    rs=[r for r in rows if r['scenario']==mode]
    if not rs:continue
    by=defaultdict(list)
    for r in rs:by[r['round']].append(r)
    if not partial:
        assert len(by)==4
        assert all(len(group)==24 and sum(i['first']=='main' for i in group)==12 for group in by.values())
    o=dict(scenario=mode)
    for tag in ['wall','cpu','bytes']:
        effects=[med(r[tag+'_pct'] for r in group) for group in by.values()]
        o[tag+'_main']=med(r[tag+'_main'] for r in rs)
        o[tag+'_changed']=med(r[tag+'_changed'] for r in rs)
        o[tag+'_pct']=med(effects)
        o[tag+'_low']=min(effects)
        o[tag+'_high']=max(effects)
        o[tag+'_wins']=sum(k<0 for k in effects)
        for v in ['main','changed']:
            o[tag+'_'+v+'First']=med(r[tag+'_pct'] for r in rs if r['first']==v)
    summary.append(o)
    print(mode,len(rs),*[round(o[t],2) for t in ['wall_pct','cpu_pct','cpu_low','cpu_high','cpu_wins','bytes_pct']])
if not partial:
    save('cross-pairs.csv',rows)
    save('cross-summary.csv',summary)
