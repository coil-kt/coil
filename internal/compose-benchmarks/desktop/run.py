import time,os,sys,json,subprocess,random,re,statistics
from pathlib import Path
out=Path('results')
out.mkdir(exist_ok=True)
cases='grid plain offset sub painter bare placeholder callback defer'.split()
rng=random.Random(40137)
# Each workload has four pairs in each direction. Each successive two rounds invert the order.
schedule=[]
for k in range(4):
    order=cases[:]
    rng.shuffle(order)
    for j in range(2):
        for index,name in enumerate(order if j==0 else order[::-1]):
            which=(cases.index(name)+k+j)%2
            schedule.append(dict(pair=2*k+j+1,scenario=name,order=['main','changed'][::1 if which==0 else -1]))
(out/'schedule.json').write_text(json.dumps(schedule,indent=2))
def launch(i,name,v):
    tag=f'{i:02}-{name}-{v}'
    target=out/(tag+'.json')
    log=out/(tag+'.log')
    if not target.exists() or not target.stat().st_size:
        args=['bash','jmh.sh',v,'-f','1','-wi','6','-w','500ms','-i','8','-r','400ms','-p','scenario='+name,'-rf','json','-rff',str(target)]
        with log.open('w') as fp:subprocess.run(args,stdout=fp,stderr=subprocess.STDOUT,check=True,timeout=120)
    data,=json.loads(target.read_text())
    assert data['forks']==1 and data['params']['scenario']==name and len(data['primaryMetric']['rawData'][0])==8
    text=log.read_text()
    pixels,=re.findall('PIXELS '+name+' ([a-f0-9 ]+)',text)
    counters=re.findall('COUNTERS '+name+' ([0-9 ]+)',text)
    assert len(counters)==14 and len(pixels.split())==4
    score=data['primaryMetric']['score']
    alloc=data['secondaryMetrics']['gc.alloc.rate.norm']['score']
    print(time.strftime('%H:%M:%S'),tag,round(score,2),round(alloc,2),flush=True)
    return pixels,score,alloc
for idx,s in enumerate(schedule):
    i,n=s['pair'],s['scenario']
    a={v:launch(i,n,v) for v in s['order']}
    main,b=a['main'],a['changed']
    assert main[0]==b[0],(n,i,main[0],b[0])
    print(f"pair {idx+1}/{len(schedule)} {n} time {100*(b[1]/main[1]-1):+.1f}% alloc {100*(b[2]/main[2]-1):+.1f}%",flush=True)
