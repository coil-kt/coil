from pathlib import Path
import csv,statistics as s,math,json,sys
from statistics import median as med
from run import modes,versions
root=Path('data')
def read(p):
    with open(p) as f:return list(csv.DictReader(f))
def write(p,rows):
    with open(p,'w') as f:
        out=csv.DictWriter(f,fieldnames=list(rows[0]))
        out.writeheader()
        out.writerows(rows)
def p95(x):
    return s.quantiles(x,n=100,method='inclusive')[94]
def collect():
    runs=[]
    for i,vs,seq in json.loads((root/'order.json').read_text()):
        if not all((root/f'{i:02d}-{v}-counts.csv').exists() for v in vs): continue
        for v in vs:
            raw=read(root/f'{i:02d}-{v}-frames.csv')
            counts=read(root/f'{i:02d}-{v}-counts.csv')
            assert [r['mode'] for r in counts]==seq
            for n,c in enumerate(counts):
                m=c['mode']
                row=dict(pair=i,version=v,first=vs[0],order=n+1,mode=m)
                row.update({k:int(z) for k,z in c.items() if k!='mode'})
                assert row['misses']==0 and row['factories']==1
                allf=[r for r in raw if r['mode']==m]
                assert len(allf)==80
                ticks=[int(f['stamp']) for f in allf]
                row['repeated_stamp']=len(ticks)-len(set(ticks))
                for j,f in enumerate(allf):
                    assert int(f['n'])==j and int(f['pos'])==(41+j if m=='grid' else 63*min(j+1,79-j))
                frames=[{k:int(v) for k,v in r.items() if k!='mode'} for r in allf if r['vsync']]
                frames=list({f['stamp']:f for f in reversed(frames)}.values())[::-1]
                assert all(f['vsync']==f['stamp'] and f['deadline']>0 for f in frames)
                row['match']=len(frames)
                row['afterComplete']=sum(f['n']>0 for f in frames)==79
                row['dropped']=sum(f['dropped'] for f in frames)
                row['long_gap']=sum(b-a>25000000 for a,b in zip(ticks,ticks[1:]))
                row['deadline_miss']=sum(f['total']>=f['deadline'] for f in frames)
                row['late_after_first']=sum(f['total']>=f['deadline'] and f['n']>0 for f in frames)
                for f in frames:
                    f['ui']=sum(f[k] for k in ['input','anim','layout','draw'])
                for k in ['ui','draw','total','anim','layout','gpu']:
                    values=[f[k]/1000 for f in frames]
                    row[k]=med(values)
                    row[k+'95']=p95(values)
                    row[k+'mean']=s.mean(values)
                row['by_step']={r['n']:r['ui']/1000 for r in frames}
                runs.append(row)
    for r in runs:
        other=next(z for z in runs if z['pair']==r['pair'] and z['mode']==r['mode'] and z['version']!=r['version'])
        common=(r['by_step'].keys() & other['by_step'].keys())-{0}
        r['aligned']=med(r['by_step'][j] for j in common)
        r['common_steps']=len(common)
    for r in runs:del r['by_step']
    return runs
metrics='ui ui95 uimean draw total total95 draws rows hits aligned'.split()
def analyze(runs):
    pairs=[];summary=[]
    for mode in modes:
        matched=[]
        for i in sorted(set(r['pair'] for r in runs)):
            a,b=[next(r for r in runs if r['mode']==mode and r['version']==v and r['pair']==i) for v in versions]
            d=dict(mode=mode,pair=i,first=a['first'],order=a['order'],complete=a['afterComplete'] and b['afterComplete'],
                sameRows=a['rows']==b['rows'],sameHits=a['hits']==b['hits'])
            for k in metrics:
                d[k+'A']=a[k];d[k+'B']=b[k]
                d[k+'Change']=100*(b[k]/a[k]-1) if a[k] else None
            pairs.append(d)
            matched.append(d)
        for k in metrics:
            sample=[d for d in matched if d[k+'Change'] is not None]
            if not sample:continue
            vals=sorted(d[k+'Change'] for d in sample)
            low=vals[2] if len(vals)==12 else None
            high=vals[-3] if len(vals)==12 else None
            def mid(sub):
                q=[d[k+'Change'] for d in sample if sub(d)]
                return med(q) if q else None
            summary.append(dict(mode=mode,metric=k,main=med(d[k+'A'] for d in sample),
                combined=med(d[k+'B'] for d in sample),delta=med(vals),lo=low,hi=high,
                lower=sum(x<0 for x in vals),pairs=len(vals),
                mainFirst=mid(lambda d:d['first']=='main'),combinedFirst=mid(lambda d:d['first']=='combined'),
                full=mid(lambda d:d['complete'] and d['sameHits'] and d['sameRows']),
                fullN=sum(d['complete'] and d['sameHits'] and d['sameRows'] for d in sample)))
    return pairs,summary
if __name__=='__main__':
    runs=collect()
    if not runs:sys.exit()
    pairs,summary=analyze(runs)
    write('runs.csv',runs);write('pairs.csv',pairs);write('summary.csv',summary)
    for r in summary:
        if r['metric'] not in ('ui','draw','draws','total'):continue
        fmt=lambda x:round(x,2) if type(x)==float else x
        print(*(fmt(x) for x in r.values()))
    for v in versions:
        rr=[r for r in runs if r['version']==v]
        print(v,len(rr),[(k,sum(r[k] for r in rr)) for k in ['match','dropped','long_gap','deadline_miss','late_after_first']])
