from pathlib import Path
import subprocess,time,json,csv,re,statistics as st
out=Path('jmh-focus')
out.mkdir(exist_ok=True)
versions=['main','changed','stable','restart']
orders=[[0,1,3,2],[1,2,0,3],[2,3,1,0],[3,0,2,1]]
rows=[]
pixels=set()
for rnd,order in enumerate(orders,1):
    for pos,k in enumerate(order,1):
        v=versions[k]
        cp=':'.join(['classes','stress.jar']+[str(f) for d in ['jmh',v] for f in sorted(Path(d).glob('*.jar')) if not f.name.startswith('000-')])
        tag=f'{rnd:02}-{v}'
        target=out/(tag+'.json');log=out/(tag+'.log')
        cmd=['java','-Djava.awt.headless=true','-Xms512m','-Xmx512m','-XX:+UseG1GC','-cp',cp,'org.openjdk.jmh.Main','bench.Frames.frame','-t','1','-foe','true','-prof','gc','-tu','us','-f','1','-wi','6','-w','350ms','-i','8','-r','350ms','-p','scenario=bare','-rf','json','-rff',str(target)]
        if not target.exists() or not target.stat().st_size:
            with log.open('w') as fp:subprocess.run(cmd,stdout=fp,stderr=subprocess.STDOUT,check=True)
        d,=json.loads(target.read_text())
        s=log.read_text()
        hashes,=re.findall('PIXELS bare ([a-f0-9 ]+)',s)
        pixels.add(hashes.strip())
        assert len(pixels)==1 and len(hashes.strip().split())==4
        counts=re.findall('COUNTERS bare ([0-9 ]+)',s)
        assert len(counts)==14
        frames=0
        for z in counts[-8:]:
            cy,r,draws,hits,slots,miss,factories=map(int,z.split())
            assert r==7680*cy and miss==hits==draws==slots==0 and factories==1
            frames+=cy*80
        us=d['primaryMetric']['score']
        rows.append(dict(version=v,round=rnd,order=pos,us=us,frames=frames,bytes=d['secondaryMetrics']['gc.alloc.rate.norm']['score']))
        print(time.strftime('%H:%M:%S'),tag,round(us,3),flush=True)
with open('jmh-scores.csv','w',newline='') as fp:
    w=csv.DictWriter(fp,fieldnames=list(rows[0]));w.writeheader();w.writerows(rows)
for v in versions:
    print(v,st.median(r['us'] for r in rows if r['version']==v))
print('measured frames',sum(r['frames'] for r in rows))
