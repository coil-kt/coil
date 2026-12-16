from perfstats import *
def percent(a,b):return (b/a-1)*100 if a else None
def percentile(data,p=95):return st.quantiles(data,n=100,method='inclusive')[p-1]
def combine(prior=False):
    rows=[]
    raw=[]
    for f in sorted(Path('slices').glob('*.csv')):
        if ('prior' in f.name)!=prior:continue
        pair,v=f.stem.split('-')[:2]
        directory=Path('macro' if prior else 'test')
        tag=f'{pair}-{v}-grid' if prior else next(directory.glob(f'{pair}-{v}-*.json')).stem
        ix=2 if prior else 1
        metric=json.loads((directory/(tag+'.json')).read_text())['benchmarks'][-1]['sampledMetrics']
        durations=metric['frameDurationCpuMs']['runs'][ix-1]
        overruns=metric['frameOverrunMs']['runs'][ix-1]
        valid=collections.Counter(round(t*1000000) for t in durations)
        counters=load(directory/f'{tag}-{ix}-counts.csv')
        events=load(directory/f'{tag}-{ix}-frames.csv')
        rr=process(f)
        for i,c in enumerate(counters):
            m=c['mode']
            frames=[r for r in rr if r['mode']==m]
            kept=[]
            for r in frames:
                key=round(r['cpu']*1000)
                if valid[key]>0:
                    valid[key]-=1
                    kept.append(r)
            if not kept:print('missing',f,m);continue
            raw.extend(kept)
            screen=[r for r in events if r['mode']==m and r['stamp']==r['vsync']]
            d=dict(pair=int(pair),build=v,mode=m,order=i+1,frames=len(kept),matched=len(screen),draws=int(c['draws']),rows=int(c['rows']),hits=int(c['hits']))
            for key in list(kept[0])[5:]:d[key]=med(r[key] for r in kept)
            d['p95']=percentile([r['cpu'] for r in kept])
            for k in ['draw','command','total','gpu']:
                d[k]=med(int(r[k])/1e3 for r in screen)
            d['active']=med(sum(int(r[k]) for k in ['draw','input','anim','layout'])/1e3 for r in screen)
            d['late']=sum(int(r['total'])>=int(r['deadline']) for r in screen)
            rows.append(d)
    return rows,raw
def compare(a,b,keys):
    matched=sorted(set(a)&set(b))
    for k in keys:
        aa=[a[i][k] for i in matched]
        bb=[b[i][k] for i in matched]
        diff=[y-x for x,y in zip(aa,bb)]
        changes=[percent(x,y) for x,y in zip(aa,bb) if x]
        yield dict(metric=k,base=med(aa),other=med(bb),diff=med(diff),pct=med(changes) if changes else None,up=sum(x>0 for x in diff),n=len(matched))
def group(v,m):return {r['pair']:r for r in rows if r['build']==v and r['mode']==m}
names=['grid','bare','fresh','one','force','flat','modulate']
if __name__=='__main__':
    rows,frames=combine()
    if not rows:sys.exit()
    save('per-run.csv',rows)
    save('per-frame.csv',frames)
    keys=['cpu','pre','rt','record','recompose','sync','prepare','drawRT','flush','swap','saveLayerN','textureN','RTready','RTrun','RTsleep','UIrun','UIready','active','draw','wait','command','total','gpu','p95','draws']
    allcomparisons=[]
    for x,y in [((a,m),(b,m)) for a,b in [('main','combined')] for m in names]+[((v,'grid'),(v,m)) for v in ['main','combined'] for m in names[1:]]:
        a,b=group(*x),group(*y)
        if not set(a)&set(b):continue
        txt=' '.join(x)+' -> '+' '.join(y)
        r=list(compare(a,b,keys))
        for z in r:allcomparisons.append(dict(comparison=txt,**z))
        print(txt, ' '.join('%s %.0f/%.0f %+.1f%% %d/%d'%(z['metric'],z['base'],z['other'],z['pct'] or 0,z['up'],z['n']) for z in r if z['metric'] in ('cpu','pre','rt','active')))
    if allcomparisons:save('effects.csv',allcomparisons)
    print('Frame counts',len(frames),min(r['frames'] for r in rows),max(r['frames'] for r in rows))
