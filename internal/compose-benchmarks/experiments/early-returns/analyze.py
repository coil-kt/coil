from pathlib import Path
import csv,re,statistics as st,collections
root=Path(__file__).resolve().parent
def summarize(p):
    rep,mode,v=p.stem.split('-')
    count={k:int(val) for k,val in re.findall(r'(\w+)=(\d+)',p.with_suffix('.txt').read_text())}
    with p.open() as f:
        frames=list(csv.DictReader(f))
    assert len(frames)==120 and count['misses']==0 and count['hits']>0
    for i,r in enumerate(frames):
        assert int(r['n'])==i
        assert int(r['index'])*210+int(r['offset'])==min(i+1,119-i)*63
    valid=[{k:int(v) for k,v in r.items()} for r in frames if r['vsync']]
    assert len(valid)==count['match'] and len(valid)>=118
    assert all(x['stamp']==x['vsync'] and x['deadline']>0 for x in valid)
    r=dict(mode=mode,variant=v,rep=int(rep),matched=len(valid),reports_dropped=sum(x['dropped'] for x in valid),late=sum(x['total']>=x['deadline'] for x in valid))
    for k in ['rows','hits','misses','draws','slots','setups']:
        r[k]=count[k]
    r['call_us']=count['ns']/1000/count['rows']
    r['factory_us']=count['setupNs']/1000/max(1,count['setups'])
    for k in ['ui','total','draw','anim','layout']:
        t=[(sum(x[i] for i in ('input','anim','layout','draw')) if k=='ui' else x[k])/1e6 for x in valid]
        r[k+'_ms']=st.median(t)
        r[k+'_p95_ms']=st.quantiles(t,n=100,method='inclusive')[94]
    r['elapsed_ms']=(int(frames[-1]['stamp'])-int(frames[0]['stamp']))/1e6
    return r

def write(name,rows):
    with (root/name).open('w') as f:
        w=csv.DictWriter(f,fieldnames=rows[0]);w.writeheader()
        for r in rows:w.writerow({k:round(v,6) if type(v)==float else v for k,v in r.items()})
data=[summarize(p) for p in sorted((root/'results').glob('[1-9]-*.csv')) if p.with_suffix('.txt').exists()]
write('runs.csv',data)
summary=[]
for mode in ['plain','painter','sub']:
    by=collections.defaultdict(list)
    for r in data:
        if r['mode']==mode: by[r['variant']].append(r)
    for v,g in sorted(by.items(),key=lambda x:(x[0] not in ['baseline','requests'],x[0])):
        d=dict(mode=mode,variant=v,n=len(g))
        for k in list(g[0])[3:]:
            vals=[r[k] for r in g]
            d[k]=sum(vals) if k in ['matched','reports_dropped','late','misses'] else st.median(vals)
        summary.append(d)
write('summary.csv',summary)
print('runs',len(data),'matched',sum(r['matched'] for r in data),'of',len(data)*120,'misses',sum(r['misses'] for r in data))
print('mode      variant      N    UI50   UI95 total50    call   draws slots    rows    late    factory')
for d in summary:
    print('{mode:9} {variant:12} {n:1}   {ui_ms:.3f}  {ui_p95_ms:.3f}  {total_ms:.2f}  {call_us:6.2f}  {draws:5}  {slots:5} {rows:7}  {late:5}  {factory_us:7.3f}'.format(**d))

micro=[]
for path in sorted((root/'results').glob('[1-9]-micro-*.csv')):
    rep,_,variant=path.stem.split('-')
    with path.open() as f: rows=list(csv.DictReader(f))
    assert len(rows)==120 and all(int(row['verified'])>=170 for row in rows)
    entry=dict(rep=rep,variant=variant,shift=(int(rep)-1)%5)
    for k in ['raw','request','sizedRaw','sizedRequest','explicit']:
        vals=[int(row[k])/int(row['count']) for row in rows]
        entry[k]=st.median(vals)
    micro.append(entry)
write('micro.csv',micro)
for k in ['raw','request','sizedRaw','sizedRequest','explicit']:
    a,b=[[r[k] for r in micro if r['variant']==v] for v in ('baseline','requests')]
    print(k, st.median(a),st.median(b),st.median(a)/st.median(b),sum(x>y for x,y in zip(a,b)),'/',min(len(a),len(b)))

slots=[]
for path in sorted((root/'results').glob('[1-9]-slot-*.csv')):
    with path.open() as f:rows=list(csv.DictReader(f))
    assert len(rows)==120
    entry=dict(rep=path.name[0])
    for k in ['original','guard']:
        entry[k]=st.median(int(row[k])/int(row['count']) for row in rows)
    slots.append(entry)
if slots:
    write('slots.csv',slots)
    a,b=[[r[k] for r in slots] for k in ['original','guard']]
    print('slot',st.median(a),st.median(b),st.median(a)/st.median(b),sum(x>y for x,y in zip(a,b)),len(a))
