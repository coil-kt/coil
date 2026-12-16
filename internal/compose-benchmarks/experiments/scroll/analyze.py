from pathlib import Path
from statistics import median,quantiles
from collections import defaultdict
import csv,re
root=Path(__file__).resolve().parent
runs=[]
def p95(v):
    return quantiles(v, n=100, method='inclusive')[94]
def summarize(path):
    trial,mode,build=path.stem.split('-')
    info={k:int(v) for k,v in re.findall(r'(draws|rows|hits|misses|peak|end|match)=(\d+)',path.with_suffix('.txt').read_text())}
    with path.open() as f:
        raw=list(csv.DictReader(f))
    assert len(raw)==300 and info['misses']==0 and info['hits']>0
    for n,row in enumerate(raw):
        assert int(row['n'])==n
        assert 210*int(row['index'])+int(row['offset'])==63*min(n+1,299-n)
    r=[{k:int(v) for k,v in s.items()} for s in raw if s['vsync']]
    assert info['match']==len(r) and len(r)>=295
    assert all(v['vsync']==v['stamp'] and v['deadline']>0 for v in r)
    assert len(set(v['stamp'] for v in r))==len(r)
    row=dict(pair=int(trial)-9,scenario=mode,version=build,**info)
    row['dropped_reports']=sum(x['dropped'] for x in r)
    row['missed_deadlines']=sum(x['total']>=x['deadline'] for x in r)
    row['scroll_ms']=(int(raw[-1]['stamp'])-int(raw[0]['stamp']))/1e6
    for k in ['ui','draw','total','gpu','anim','layout','command']:
        times=[(sum(x[i] for i in ('input','anim','layout','draw')) if k=='ui' else x[k])/1e6 for x in r]
        row[k+'_p50_ms']=round(median(times),6)
        row[k+'_p95_ms']=round(p95(times),6)
    return row
for p in sorted((root/'results').glob('1?-*.csv')):
    runs.append(summarize(p))
with (root/'runs.csv').open('w') as f:
    w=csv.DictWriter(f,fieldnames=runs[0].keys())
    w.writeheader()
    w.writerows(runs)
for mode in ['plain','offset']:
    a,b=([x for x in runs if x['scenario']==mode and x['version']==v] for v in ('original','fixed'))
    print(mode, len(a),len(b))
    if not a or not b:continue
    for k in ('ui_p50_ms','ui_p95_ms','draw_p50_ms','total_p50_ms','total_p95_ms','scroll_ms','draws','hits','rows'):
        x,y=([r[k] for r in g] for g in [a,b])
        print(k, round(median(x),4),round(median(y),4),'paired changes %',[round(100*(f/o-1),1) for o,f in zip(x,y) if o])
    for k in ('match','dropped_reports','missed_deadlines'):
        print(k,*[sum(r[k] for r in g) for g in [a,b]])
