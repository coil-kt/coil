from perfstats import *
new=[]
assert json.loads(Path("replay/expected.json").read_text())==json.loads(Path("replay/hashes.json").read_text())
for f in sorted(Path('replay/test').glob('*.json')):
    block,v,m=f.stem.split('-')
    metric=json.loads(f.read_text())['benchmarks'][-1]['sampledMetrics']
    a=metric['frameDurationCpuMs']['runs']
    b=metric['frameOverrunMs']['runs']
    assert len(a)==len(b)==2
    for i,(cpu,over) in enumerate(zip(a,b),1):
        raw=load(Path('replay/test')/f'{f.stem}-{i}-frames.csv')
        c=load(Path('replay/test')/f'{f.stem}-{i}-counts.csv')[0]
        assert len(raw)==120 and all(int(r['pos'])==51+j for j,r in enumerate(raw))
        assert c['misses']==c['hits']=='0' and c['factories']=='1' and c['rows']=='7200'
        assert int(c['draws'])==(7200 if v=='main' else 0)
        r=dict(block=int(block),build=v,iteration=i,draws=int(c['draws']),cpu=med(cpu)*1000,p95=st.quantiles(cpu,n=100,method='inclusive')[94]*1000,n=len(cpu),late=sum(o>0 for o in over))
        for k in ['draw','anim','active','sync','command','gpu','total']:
            r[k]=med(sum(int(q[t]) for t in (['input','anim','layout','draw'] if k=='active' else [k]))/1e3 for q in raw if q['vsync'])
        trace=Path('replay/slices')/f'{f.stem}-{i}.csv'
        assert trace.exists()
        rr=process(trace)
        valid=collections.Counter(round(n*1e6) for n in cpu)
        matched=[]
        for z in rr:
            duration=round(z['cpu']*1e3)
            if valid[duration]:
                matched.append(z)
                valid[duration]-=1
        r['matched']=len(matched)
        assert len(matched)>=len(cpu)-2,(f,len(matched),len(cpu))
        for k in ['pre','rt','RTrun','RTsleep','UIrun','UIready','recompose','prepare','record','wait','flush','swap','saveLayerN']:
            r[k]=med(z[k] for z in matched)
        new.append(r)
assert len(new)==32
save('standalone.csv',new)
for k in list(r)[4:]:
    a,b=[[d[k] for d in new if d['build']==v] for v in ['main','combined']]
    ma,mb=med(a),med(b)
    print(k,round(ma),round(mb),round(100*(mb/ma-1),1) if ma else '-',sum(y<x for x,y in zip(a,b)),[round(med(b[i:i+2])-med(a[i:i+2])) for i in range(0,16,2)])
