from pathlib import Path
import csv,sys,statistics as st,collections,json
from statistics import median as med
def load(f):
    with open(f) as fp:return list(csv.DictReader(fp))
def save(path,rows):
    if not rows:return
    with open(path,'w',newline='') as fp:
        w=csv.DictWriter(fp,fieldnames=list(rows[0]))
        w.writeheader()
        w.writerows(rows)
def analyze(key,compare):
    groups=collections.defaultdict(dict)
    for f in sorted(Path(key).glob('*.csv')):
        for r in load(f):
            if r['warm']=='1':continue
            if 'version' in r:
                p=(r['mode'],int(r['round']),int(r['block']))
                groups[p][r['version']]=r
            else:
                p=(r['scenario'],int(r['round']),int(r['block']))
                groups[p][r['build']]=dict(cpu=r['cpu_ns'],wall=r['elapsed_ns'],bytes=r['thread_bytes'],position=1 if r['first']==r['build'] else 2,rows=r['rows'],draws=r['draws'],hits=r['hits'])
    summary=[]
    rounds=[]
    for mode in sorted({p[0] for p in groups}):
        for x,y in compare:
            by=collections.defaultdict(list)
            for (m,r,b),g in groups.items():
                if m!=mode or x not in g or y not in g:continue
                a,c=g[x],g[y]
                assert a['hits']==c['hits'] and a['rows']==c['rows']
                if mode in ('bare','direct'):assert a['draws']==c['draws']
                by[r].append((a,c))
            if not by:continue
            batch=[]
            for r,pairs in by.items():
                row=dict(suite=key,mode=mode,base=x,other=y,round=r,blocks=len(pairs))
                for metric in ['cpu','wall','bytes']:
                    scale=80 if metric=='bytes' else 80000
                    vals=[(int(a[metric])/scale,int(b[metric])/scale,int(a['position'])<int(b['position'])) for a,b in pairs]
                    row[metric+'Base']=med(z[0] for z in vals)
                    row[metric+'Other']=med(z[1] for z in vals)
                    row[metric+'Pct']=med(100*(b/a-1) for a,b,_ in vals)
                    row[metric+'Diff']=med(b-a for a,b,_ in vals)
                    if metric=='cpu':
                        for order in [True,False]:
                            changes=[100*(b/a-1) for a,b,o in vals if o==order]
                            row['baseFirst' if order else 'otherFirst']=med(changes) if changes else 0
                        row['lastHalf']=med(100*(b/a-1) for a,b,_ in vals[len(vals)//2:])
                row['drawsBase']=med(int(a['draws']) for a,b in pairs)
                row['drawsOther']=med(int(b['draws']) for a,b in pairs)
                batch.append(row)
            rounds+=batch
            s={k:v for k,v in batch[0].items() if k in ['suite','mode','base','other']}
            s['rounds']=len(batch)
            s['blocks']=sum(z['blocks'] for z in batch)
            for k in list(batch[0])[6:]:s[k]=med(z[k] for z in batch)
            effects=[z['cpuPct'] for z in batch]
            s.update(faster=sum(v<0 for v in effects),lo=min(effects),hi=max(effects))
            summary.append(s)
            print(f"{mode:8} {x:8} {y:8} {s['cpuBase']:7.2f} → {s['cpuOther']:7.2f} {s['cpuPct']:+6.2f}% {s['cpuDiff']:+6.2f} µs {s['bytesPct']:+6.2f}% {s['faster']}/{s['rounds']} " + ' '.join(f'{v:+.1f}' for v in effects))
    return summary,rounds
if __name__=='__main__':
    summary=[];rounds=[]
    for key in sys.argv[1:]:
        print(key)
        pairs=[('main','changed'),('changed','control'),('main','stable'),('stable','changed'),('changed','stable'),('changed','early'),('changed','restart'),('main','restart')]
        a,b=analyze(key,pairs)
        summary+=a;rounds+=b
    save('null-summary.csv',summary);save('rounds.csv',rounds)
