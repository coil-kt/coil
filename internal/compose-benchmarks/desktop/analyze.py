from pathlib import Path
import csv,json,statistics as st,math,re,sys
from statistics import median as med,mean
from collections import defaultdict
partial='--partial' in sys.argv
root=Path('results')
schedule=json.loads((root/'schedule.json').read_text())
cases='grid plain offset placeholder callback bare painter sub defer'.split()
def save(p,rows):
    with open(p,'w',newline='') as f:
        w=csv.DictWriter(f,fieldnames=list(rows[0]))
        w.writeheader()
        w.writerows(rows)
def pct(x,y):
    return 100*(y/x-1)
def gm(r):
    return 100*math.expm1(mean(math.log1p(y/100) for y in r))
def interval(r):
    # 97.5th percentile of the t distribution, df=7
    log=[math.log1p(x/100) for x in r]
    h=2.364624251*st.stdev(log)/math.sqrt(8)
    return [100*math.expm1(mean(log)+k*h) for k in [-1,1]]
def get(s,v):
    tag=f"{s['pair']:02}-{s['scenario']}-{v}"
    mode=s['scenario']
    jfile=root/(tag+'.json')
    if partial and (not jfile.exists() or not jfile.stat().st_size):return None
    d,=json.loads(jfile.read_text())
    assert d['warmupIterations']==6 and d['measurementIterations']==8
    assert d['params']['scenario']==mode and d['forks']==1 and d['threads']==1
    assert d['mode']=='avgt' and d['primaryMetric']['scoreUnit']=='us/op'
    assert d['warmupTime']=='500 ms' and d['measurementTime']=='400 ms'
    assert d['secondaryMetrics']['gc.alloc.rate.norm']['scoreUnit']=='B/op'
    log=(root/(tag+'.log')).read_text()
    px,=re.findall('PIXELS '+mode+' ([a-f0-9 ]+)',log)
    counts=[list(map(int,r.split())) for r in re.findall('COUNTERS '+mode+' ([0-9 ]+)',log)]
    assert len(counts)==14 and len(px.split())==4 and len(set(px.split()))>=3
    clocks=d['primaryMetric']['rawData'][0]
    alloc=d['secondaryMetrics']['gc.alloc.rate.norm']['rawData'][0]
    assert len(clocks)==len(alloc)==8 and all(x>0 for x in clocks+alloc)
    assert abs(mean(clocks)-d['primaryMetric']['score'])<1e-6
    base=dict(scenario=mode,pair=s['pair'],first=s['order'][0],build=v)
    it=[]
    for k,(cy,rows,draws,hits,slots,misses,factories) in enumerate(counts[6:]):
        assert cy>0 and misses==0 and factories==1
        if mode in ['defer','grid']:
            assert hits==0 and rows==(0 if mode=='defer' else 4800*cy)
        else:
            assert hits>0 and rows>0
        if mode=='sub':assert slots>0
        it.append(dict(**base,iteration=k+1,us=clocks[k],bytes=alloc[k],frames=80*cy,
                       rowsPer80=rows/cy,drawsPer80=draws/cy,cacheHitsPer80=hits/cy,slotsPer80=slots/cy))
    r=dict(**base,us=mean(clocks),bytes=mean(alloc),last4=mean(clocks[4:]),first4=mean(clocks[:4]),
           medianUs=med(clocks),frames=sum(i['frames'] for i in it),
           gcCount=d['secondaryMetrics']['gc.count']['score'],pixels=px.strip())
    for k in ['rowsPer80','drawsPer80','cacheHitsPer80','slotsPer80']:
        r[k]=sum(i[k]*i['frames'] for i in it)/r['frames']
    return r,it
runs=[]
iters=[]
pairs=[]
for s in schedule:
    tt=[get(s,v) for v in ['main','changed']]
    if None in tt:continue
    (a,aa),(b,bb)=tt
    assert a['pixels']==b['pixels']
    runs.extend([a,b]);iters.extend(aa+bb)
    r=dict(scenario=s['scenario'],pair=s['pair'],first=s['order'][0])
    for k in ['us','bytes','last4','medianUs','first4','drawsPer80','cacheHitsPer80','rowsPer80','slotsPer80']:
        r['main_'+k]=a[k];r['changed_'+k]=b[k]
        if a[k]>0 and k in ['us','bytes','last4','medianUs','first4']:r['delta_'+k]=pct(a[k],b[k])
    pairs.append(r)
print(f"{len(pairs)} complete pairs | {len(iters)} iterations | {sum(i['frames'] for i in iters):,} rendered measurement frames | {sum(i['gcCount'] for i in runs):g} GCs")
if not partial:
    assert len(runs)==144 and len(iters)==1152
    save('iterations.csv',iters);save('runs.csv',runs);save('pairs.csv',pairs)
summary=[]
for c in cases:
    group=[p for p in pairs if p['scenario']==c]
    if not group: continue
    if not partial:
        for row in group:
            for v in ['main','changed']:
                assert row[v+'_cacheHitsPer80']==(0 if c in ('grid','defer') else 23)
                assert row[v+'_rowsPer80']==dict(plain=23,grid=4800,defer=0).get(c,1051)
                draws=0 if c in ('grid','defer') else 24
                if v=='main' and c in ('callback','offset','placeholder','grid'):draws=4800 if c=='grid' else 1000
                assert row[v+'_drawsPer80']==draws
        assert len(group)==8 and sum(r['first']=='main' for r in group)==4
        assert len(set(i['pixels'] for i in runs if i['scenario']==c))==1
    def vs(k):return [p[k] for p in group]
    t=vs('delta_us')
    base=dict(scenario=c,n=len(t),mainUs=med(vs('main_us')),changedUs=med(vs('changed_us')),pairedMedianPct=med(t),
              pairedGeoPct=gm(t),faster=sum(x<0 for x in t),minPct=min(t),maxPct=max(t),
              medianPairedUs=med([p['changed_us']-p['main_us'] for p in group]),
              mainBytes=med(vs('main_bytes')),changedBytes=med(vs('changed_bytes')),bytesPct=med(vs('delta_bytes')),
              mainDraws=med(vs('main_drawsPer80')),changedDraws=med(vs('changed_drawsPer80')),
              mainSlots=med(vs('main_slotsPer80')),changedSlots=med(vs('changed_slotsPer80')),
              firstHalfPct=med(vs('delta_first4')),lastHalfPct=med(vs('delta_last4')),iterationMedianPct=med(vs('delta_medianUs')))
    if len(group)==8:
        base['low95'],base['high95']=interval(t)
        for v in ['main','changed']:
            base[v+'FirstPct']=med([p['delta_us'] for p in group if p['first']==v])
    summary.append(base)
    print(f"{c:12} {base['mainUs']:6.1f} -> {base['changedUs']:6.1f} µs  {med(t):+5.1f}% {base['faster']}/{len(t)}  alloc {base['bytesPct']:+5.1f}%  draws {base['mainDraws']:.0f} -> {base['changedDraws']:.0f}   " + ' '.join(f'{x:+.1f}' for x in t))
if not partial:
    save('summary.csv',summary)
    kit={k:[i for i in runs if i['build']=='changed' and i['scenario']==k] for k in ['grid','defer']}
    for k in ['us','bytes']:
        a,b=[[i[k] for i in kit[n]] for n in ['grid','defer']]
        print('defer on changed build',k,med(a),med(b),med(pct(x,y) for x,y in zip(a,b)),sum(y<x for x,y in zip(a,b)))
