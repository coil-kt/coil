from pathlib import Path
import subprocess,sys,random,csv,time,statistics as st
from contextlib import ExitStack
key=sys.argv[1]
stress=key.startswith('stress')
app='stress.jar' if stress else 'omit.jar' if key=='omitted' else None
out=Path(key)
out.mkdir(exist_ok=True)
versions=sys.argv[2].split(',')
modes=sys.argv[3].split(',')
rounds,warm,samples=map(int,sys.argv[4:7])
n=len(versions)
assert warm%n==samples%n==0
rng=random.Random(12561)
def start(v):
    tag='changed' if v=='control' else v
    cp=['classes']+([app] if app else [])+[str(f) for f in sorted(Path(tag).glob('*.jar')) if not(app and f.name.startswith('000-'))]
    return subprocess.Popen(['java','-Djava.awt.headless=true','-Xms512m','-Xmx512m','-XX:+UseG1GC','-cp',':'.join(cp),'bench.Matched'],stdin=subprocess.PIPE,stdout=subprocess.PIPE,text=True,stderr=logs[v])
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
for rnd in range(1,rounds+1):
    order=modes[(rnd-1)%len(modes):]+modes[:(rnd-1)%len(modes)]
    vs=versions[(rnd-1)%n:]+versions[:(rnd-1)%n]
    if rnd%2==0:vs=vs[::-1]
    path=out/f'{rnd:02}.csv'
    if path.exists() and len(path.read_text().splitlines())==1+len(modes)*n*(warm+samples):continue
    with ExitStack() as stack:
        logs={v:stack.enter_context((out/f'{rnd:02}-{v}.log').open('w')) for v in versions}
        procs={v:start(v) for v in vs}
        try:
            for v in vs:assert send(v,'')[1]==['ready']
            with path.open('w',newline='') as fp:
                wr=csv.writer(fp)
                wr.writerow(['round','mode','block','warm','position','version','wall','cpu','bytes','checksum','rows','draws','hits','slots'])
                for mode in order:
                    hashes=[]
                    for v in vs:
                        arr,r=send(v,'open '+mode)
                        assert r==['open']
                        px,=[x for x in arr if x.startswith('PIXELS ')]
                        hashes.append(px)
                    assert len(set(hashes))==1,hashes
                    stats={v:[] for v in vs}
                    for i in range(warm+samples):
                        if i%n==0:
                            rotation=vs[:]
                            rng.shuffle(rotation)
                            indices=list(range(n))
                            rng.shuffle(indices)
                        offset=indices[i%n]
                        for k,v in enumerate(rotation[offset:]+rotation[:offset]):
                            arr,vals=send(v,'go')
                            assert len(vals)==4 and all(int(x)>0 for x in vals[:3])
                            line,=[x for x in arr if x.startswith('COUNTERS ')]
                            _,case,count,rows,draws,hits,slots,misses,factories=line.split()
                            assert case==mode and count==factories=='1' and misses=='0'
                            if mode in ('bare','omit') and not stress:assert (rows,draws,hits)==('1051','24','23')
                            if stress:assert rows=='7680' and hits=='0'
                            wr.writerow([rnd,mode,i+1,int(i<warm),k+1,v,*vals,rows,draws,hits,slots])
                            if i>=warm:stats[v].append(int(vals[1])/80000)
                    for v in vs:assert send(v,'close')[1]==['close']
                    print(time.strftime('%H:%M:%S'),rnd,mode,' '.join(f'{v} {st.median(stats[v]):.2f}' for v in versions),flush=True)
                    fp.flush()
        finally:
            for v,p in procs.items():
                p.stdin.close()
                p.wait(timeout=15)
