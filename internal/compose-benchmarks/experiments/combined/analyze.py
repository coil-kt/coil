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
    info={k:int(v) for k,v in re.findall(r'(draws|rows|hits|misses|peak|end|match|setups|slots|factories)=(\d+)',path.with_suffix('.txt').read_text())}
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
    row['misses_after_first_step']=sum(x['total']>=x['deadline'] for x in r if x['n']>0)
    row['scroll_ms']=(int(raw[-1]['stamp'])-int(raw[0]['stamp']))/1e6
    for k in ['ui','draw','total','gpu','anim','layout','command']:
        times=[(sum(x[i] for i in ('input','anim','layout','draw')) if k=='ui' else x[k])/1e6 for x in r]
        row[k+'_p50_ms']=round(median(times),6)
        row[k+'_p95_ms']=round(p95(times),6)
    assert info['factories']==1 and info['peak']==45 and info['end']==0
    delta=[(int(b['stamp'])-int(a['stamp']))/1e6 for a,b in zip(raw,raw[1:])]
    row['intervals_over_25ms']=sum(t>25 for t in delta)
    row['longest_interval_ms']=round(max(delta),3)
    row['ui_mean_ms']=round(sum(sum(x[k] for k in ['input','anim','layout','draw']) for x in r)/len(r)/1e6,6)
    return row
for p in sorted((root/'results').glob('1?-*.csv')):
    runs.append(summarize(p))
with (root/'runs.csv').open('w') as f:
    w=csv.DictWriter(f,fieldnames=runs[0].keys())
    w.writeheader()
    w.writerows(runs)
scenarios=['plain','offset','painter','sub']
builds=['main','combined']
def select(mode,version):return [r for r in runs if r['scenario']==mode and r['version']==version]
groups=[]
for mode in scenarios:
    for v in builds:
        a=select(mode,v)
        if not a:continue
        g=dict(scenario=mode,version=v,n=len(a))
        for k in list(a[0])[3:]:
            values=[r[k] for r in a]
            g[k]=sum(values) if k in ('match','misses','setups','missed_deadlines','dropped_reports','intervals_over_25ms','misses_after_first_step') else median(values)
        groups.append(g)
with (root/'summary.csv').open('w') as f:
    w=csv.DictWriter(f,fieldnames=groups[0].keys())
    w.writeheader()
    w.writerows(groups)
for mode in scenarios:
    a,b=[select(mode,v) for v in builds]
    if not a or not b:continue
    print(mode, len(a),len(b))
    for k in ('ui_p50_ms','ui_p95_ms','draw_p50_ms','total_p50_ms','total_p95_ms','scroll_ms','draws','hits','rows'):
        x,y=([r[k] for r in g] for g in [a,b])
        print(k,round(median(x),4),round(median(y),4),'paired changes %',[round(100*(f/o-1),1) for o,f in zip(x,y) if o])
    for k in ('match','dropped_reports','missed_deadlines','intervals_over_25ms'):
        print(k,*[sum(r[k] for r in g) for g in [a,b]])

pairs=[]
for mode in scenarios:
    base={r['pair']:r for r in select(mode,'main')}
    combined={r['pair']:r for r in select(mode,'combined')}
    assert base.keys()==combined.keys()
    for number,a in base.items():
        b=combined[number]
        pair=dict(scenario=mode,pair=number,first='main' if (number%2==1)!=(mode in ['offset','sub']) else 'combined')
        for k in ('ui_p50_ms','ui_p95_ms','ui_mean_ms','draw_p50_ms','anim_p50_ms','layout_p50_ms','total_p50_ms','total_p95_ms','draws','rows','hits','missed_deadlines','scroll_ms'):
            pair['main_'+k]=a[k]
            pair['combined_'+k]=b[k]
            pair['delta_pct_'+k]=round(100*(b[k]/a[k]-1),4) if a[k] else None
        pairs.append(pair)
with (root/'paired.csv').open('w') as f:
    w=csv.DictWriter(f,fieldnames=pairs[0].keys())
    w.writeheader()
    w.writerows(pairs)
