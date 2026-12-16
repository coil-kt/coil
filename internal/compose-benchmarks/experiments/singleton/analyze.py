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
    assert count['creations']==int(mode!='lazy')
    assert count['setups']==(0 if mode=='plain' else 120)
    r['creations']=count['creations']
    r['first_us']=count['firstNs']/1000
    with p.with_suffix('.cost').open() as f:
        calls=list(csv.DictReader(f))
    assert len(calls)==count['setups'] and sum(int(row['ns']) for row in calls)==count['setupNs']
    def quant(data,pct):
        return st.quantiles(data,n=100,method='inclusive')[pct-1] if data else 0
    r['setter_p50_us']=quant([int(c['ns'])/1000 for c in calls],50)
    r['setter_p95_us']=quant([int(c['ns'])/1000 for c in calls],95)
    r['clock_ns']=st.mean([int(c['clock']) for c in calls]) if calls else 0
    r['call_us']=count['ns']/1000/count['rows']
    r['setter_us']=count['setupNs']/1000/max(1,count['setups'])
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
for mode in ['plain','ready','lazy','change']:
    by=collections.defaultdict(list)
    for r in data:
        if r['mode']==mode: by[r['variant']].append(r)
    for v,g in sorted(by.items(),key=lambda x:(x[0] not in ['current','before'],x[0])):
        d=dict(mode=mode,variant=v,n=len(g))
        for k in list(g[0])[3:]:
            vals=[r[k] for r in g]
            d[k]=sum(vals) if k in ['matched','reports_dropped','late','misses'] else st.median(vals)
        summary.append(d)
write('summary.csv',summary)
print('runs',len(data),'matched',sum(r['matched'] for r in data),'of',len(data)*120,'misses',sum(r['misses'] for r in data))

batch=[]
for p in sorted((root/'results').glob('[1-9]-batch-*.csv')):
    rep,_,v=p.stem.split('-')
    with p.open() as f:a=list(csv.DictReader(f))
    assert len(a)==120 and all(int(q['count'])==1000 for q in a)
    r=dict(rep=int(rep),variant=v,reversed=int(rep) in [2,3,6])
    for field in ['stable_ns','changing_ns']:
        r[field]=st.median(int(q[field])/int(q['count']) for q in a)
    batch.append(r)
if batch: write('batches.csv',batch)
def paired(rows,k,by_mode):
    pairs={}
    for row in rows:
        pairs.setdefault((row.get('mode'),row['rep']),{})[row['variant']]=row[k]
    pairs=[(p['before'],p['after']) for p in pairs.values() if len(p)==2]
    if not pairs:return
    x,y=st.median(p[0] for p in pairs),st.median(p[1] for p in pairs)
    print(f'{by_mode:9} {k:15} {x:8.3f} {y:8.3f} {x/y if y else 0:5.2f}x  {sum(a>b for a,b in pairs)}/{len(pairs)}')
paired(data,'first_us','all')
for mode in ['plain','ready','lazy','change']:
    rows=[r for r in data if r['mode']==mode]
    if mode!='plain':
        for k in ['setter_us','setter_p50_us','setter_p95_us','clock_ns']: paired(rows,k,mode)
    for k in ['ui_ms','total_ms','late']:paired(rows,k,mode)
for k in ['stable_ns','changing_ns']:paired(batch,k,'batch')
