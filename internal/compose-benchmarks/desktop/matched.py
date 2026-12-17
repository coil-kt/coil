import subprocess,json,time,csv,statistics as st
from pathlib import Path
out=Path('matched')
out.mkdir(exist_ok=True)
def send(v,msg):
    p=procs[v]
    if msg:
        p.stdin.write(msg+'\n')
        p.stdin.flush()
    lines=[]
    while True:
        line=p.stdout.readline()
        if not line:raise ValueError((v,msg,p.poll()))
        logs[v].write(line)
        if line.startswith('OK '):return lines,line.split()[1:]
        lines.append(line.strip())
cases='churn fast grid plain offset sub painter bare placeholder callback defer'.split()
import random
rng=random.Random(3722)
rng.shuffle(cases)
n=len(cases)
zig=[(i+1)//2 * (1 if i%2 else -1) for i in range(n)]
batches=[]
for shift in range(n):
    row=[cases[(i+shift)%n] for i in zig]
    batches.extend([row,row[::-1]])
rng.shuffle(batches)
(out/'schedule.json').write_text(json.dumps(batches))
versions=['main','changed']
def start(v):
    import os
    cp=['classes']+[str(f) for f in sorted(Path(v).glob('*.jar'))]
    proc=subprocess.Popen(['java','-Xlog:gc:file='+str(out/f'round{rnd}-{v}.gc'),'-Djava.awt.headless=true','-Xms1536m','-Xmx1536m','-XX:+UseG1GC','-cp',os.pathsep.join(cp),'bench.Matched'],stdin=subprocess.PIPE,stdout=subprocess.PIPE,text=True,stderr=logs[v])
    return proc
for rnd,order in enumerate(batches,1):
    path=out/f'round{rnd}.csv'
    if path.exists() and len(path.read_text().splitlines())==1+11*2*52:continue
    logs={v:(out/f'round{rnd}-{v}.log').open('w') for v in versions}
    procs={v:start(v) for v in versions}
    try:
        for v in versions:assert send(v,'')[1]==['ready']
        with path.open('w',newline='') as fp:
            wr=csv.writer(fp)
            wr.writerow(['round','scenario','block','warm','first','build','elapsed_ns','cpu_ns','thread_bytes','checksum','rows','draws','hits','slots'])
            for name in order:
                reverse=(rnd+cases.index(name))%2
                pix=[]
                for v in versions[::1 if not reverse else -1]:
                    arr,reply=send(v,'open '+name)
                    assert reply==['open']
                    px,=[r for r in arr if r.startswith('PIXELS ')]
                    pix.append(px)
                assert pix[0]==pix[1]
                summary=[]
                for i in range(52):
                    index=int(i%4 in (1,2))^reverse
                    data={}
                    checks=[]
                    for v in versions[::1 if not index else -1]:
                        arr,vals=send(v,'go')
                        assert len(vals)==4 and all(int(x)>0 for x in vals[:3])
                        line,=[r for r in arr if r.startswith('COUNTERS ')]
                        _,case,count,rows,draws,hits,slots,misses,factories=line.split()
                        assert case==name and count==factories=='1' and misses=='0'
                        checks.append((rows,hits,slots))
                        ns,=[json.loads(r[3:]) for r in arr if r.startswith('NS ')]
                        assert len(ns)==80 and 0<sum(ns)<=int(vals[0]) and min(ns)>0
                        wr.writerow([rnd,name,i+1,int(i<20),versions[index],v,*vals,rows,draws,hits,slots])
                        data[v]=list(map(int,vals))
                    assert checks[0]==checks[1], checks
                    if i>=20:summary.append([100*(b/a-1) for a,b in zip(data['main'][:3],data['changed'][:3])])
                for v in versions:assert send(v,'close')[1]==['close']
                print(time.strftime('%H:%M:%S'),rnd,name,*[round(st.median(x),2) for x in zip(*summary)],flush=True)
                fp.flush()
    finally:
        for v,p in procs.items():
            p.stdin.close()
            assert p.wait(timeout=20)==0
            logs[v].close()
