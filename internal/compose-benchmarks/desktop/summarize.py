"""Rebuild this report from paired CSVs and raw JVM logs, Python 3.10+."""
import csv, json, sys, math, statistics as st
from pathlib import Path
from collections import Counter, defaultdict

folder = Path('matched')
schedule = json.loads((folder/'schedule.json').read_text())
N = int(sys.argv[1]) if len(sys.argv)>1 else 22
assert 2 <= N <= 22
crit = [None,12.706,4.303,3.182,2.776,2.571,2.447,2.365,2.306,2.262,2.228,2.201,
        2.179,2.160,2.145,2.131,2.120,2.110,2.101,2.093,2.086,2.079614][N-1]
names = 'plain offset fast bare placeholder callback painter sub grid churn defer'.split()
versions = ['main','changed']  # main is the common ancestor, not tip
for i in range(11):
    assert Counter(row[i] for row in schedule)==Counter({k:2 for k in names})
assert all(sorted(row)==sorted(names) for row in schedule)
def save(name, rows):
    with open(name+'.csv','w',newline='') as f:
        writer=csv.DictWriter(f,fieldnames=list(rows[0]),lineterminator='\n')
        writer.writeheader()
        writer.writerows(rows)
def geometric(data):
    return math.exp(st.fmean(map(math.log,data)))
def delta(r):
    return 100*(r-1)
def interval(ratios):
    logs = list(map(math.log,ratios))
    mean = st.fmean(logs)
    half = crit*st.stdev(logs)/math.sqrt(N)
    return [100*math.expm1(x) for x in (mean,mean-half,mean+half)]
def readlog(path):
    series=defaultdict(list)
    pixels={}
    for line in path.read_text().splitlines():
        if line.startswith('PIXELS '):
            _,name,*hashes=line.split()
            assert len(hashes)==4 and len(set(hashes))>=3
            pixels[name]=hashes
        elif line.startswith('NS '):
            series[name].append(json.loads(line[3:]))
    return series,pixels

pairs = []
counters=defaultdict(set)
num_frames=0
for r in range(1,N+1):
    with open(folder/f'round{r}.csv') as f:
        raw=list(csv.DictReader(f))
    assert len(raw)==1144
    data=defaultdict(list)
    sig=[]
    for v in versions:
        frames,pix=readlog(folder/f'round{r}-{v}.log')
        assert list(pix)==schedule[r-1]
        sig.append(pix)
        for row in raw:
            if row['build']!=v: continue
            k=row['scenario']
            block=int(row['block'])
            assert int(row['round'])==r and int(row['warm'])==(block<=20)
            t=frames[k][block-1]
            assert len(t)==80 and min(t)>0 and sum(t)<=int(row['elapsed_ns'])
            if block<=20:continue
            num_frames+=80
            counts=tuple(int(row[f]) for f in ('rows','draws','hits','slots'))
            assert sum(counts)==int(row['checksum'])
            counters[k,v].add(counts)
            data[k,v].append((int(row['elapsed_ns'])/80000,int(row['cpu_ns'])/80000,
                              int(row['thread_bytes'])/80,t,row['first'],block))
    assert sig[0]==sig[1]
    for k in names:
        rec=dict(round=r,scenario=k,position=schedule[r-1].index(k)+1)
        A,B=[data[k,v] for v in versions]
        for d in [A,B]:
            assert [x[5] for x in d]==list(range(21,53))
            assert Counter(x[4] for x in d)==Counter({v:16 for v in versions})
        assert all(a[4:]==b[4:] for a,b in zip(A,B))
        for i,m in enumerate(('wall_us','cpu_us','bytes')):
            a,b=([x[i] for x in d] for d in (A,B))
            for metric,func in ((m,st.mean),('typical_'+m,st.median)):
                rec[metric+'_base']=func(a)
                rec[metric+'_pr']=func(b)
                rec[metric+'_ratio']=func(b)/func(a)
            rec['paired_'+m+'_ratio']=st.median(y/x for x,y in zip(a,b))
        for v in versions:
            rec[v+'_first_ratio']=st.median(b[0]/a[0] for a,b in zip(A,B) if a[4]==v)
        rec['late_ratio']=st.median(b[0]/a[0] for a,b in list(zip(A,B))[16:])
        for suffix,d in zip(('base','pr'),(A,B)):
            ns=sorted(t for x in d for t in x[3])
            for q in (50,95,99):
                rec[f'p{q}_us_'+suffix]=ns[math.ceil(q*len(ns)/100)-1]/1000
            rec['max_us_'+suffix]=ns[-1]/1000
            rec['over_5ms_'+suffix]=sum(t>5e6 for t in ns)
        for q in (50,95,99):
            rec[f'p{q}_us_ratio']=rec[f'p{q}_us_pr']/rec[f'p{q}_us_base']
        pairs.append(rec)
assert num_frames==N*11*2*32*80
save('pairs',pairs)
metrics='typical_wall_us wall_us cpu_us bytes p50_us p95_us p99_us typical_cpu_us typical_bytes paired_wall_us paired_cpu_us paired_bytes main_first changed_first late'.split()
summary=[]
for k in names:
    rows=[p for p in pairs if p['scenario']==k]
    assert len(rows)==N
    info=dict(scenario=k,jvm_pairs=N,frames_per_build=N*2560)
    for m in metrics:
        rr=[p[m+'_ratio'] for p in rows]
        if m+'_base' in rows[0]:
            for suffix in ('base','pr'):
                info[m+'_'+suffix]=geometric([p[m+'_'+suffix] for p in rows])
        for label,val in zip(('pct','lo','hi'),interval(rr)):
            info[m+'_'+label]=val
        info[m+'_wins']=sum(x<1 for x in rr)
        info[m+'_median_pct']=delta(st.median(rr))
    for v,suffix in zip(versions,('base','pr')):
        assert len(counters[k,v])==1,(k,v,counters[k,v])
        for label,val in zip(('rows','draws','hits','slots'),next(iter(counters[k,v]))):
            info[label+'_'+suffix]=val
        info['over_5ms_'+suffix]=sum(p['over_5ms_'+suffix] for p in rows)
        info['max_us_'+suffix]=max(p['max_us_'+suffix] for p in rows)
    assert all(info[f+'_base']==info[f+'_pr'] for f in ['rows','hits','slots'])
    summary.append(info)
    print(f"{k:12}",' '.join(f"{info[m+'_pct']:+5.1f}[{info[m+'_lo']:+5.1f},{info[m+'_hi']:+5.1f}]" for m in metrics[:4]))
save('summary',summary)
print(num_frames,'measured frames | typical wall, all wall, CPU, allocated bytes (%)')
if Path('template.html').exists():
    payload=dict(summary=summary)
    Path('report.html').write_text(Path('template.html').read_text().replace('__DATA__',json.dumps(payload,separators=(',',':'))))
