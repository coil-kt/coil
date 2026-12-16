import csv,bisect,statistics as st,sys,json,math,collections
from pathlib import Path
from statistics import median as med,mean
def load(p):
    with open(p) as f:return list(csv.DictReader(f))
def save(p,data):
    with open(p,'w') as f:
        w=csv.DictWriter(f,fieldnames=list(data[0]))
        w.writeheader();w.writerows(data)
def process(p):
    pair,v,*extra=p.stem.split('-')
    events=[(x['role'],x['name'],int(x['ts']),int(x['dur'])) for x in load(p)]
    ts=[r[2] for r in events]
    modes=[(s,s+d,n[9:]) for role,n,s,d in events if role=='M']
    rt={n.split()[-1]:(s,d) for role,n,s,d in events if n.startswith('DrawFrames ')}
    results=[]
    for role,n,s,d in events:
        if not n.startswith('Choreographer#doFrame ') or n.split()[-1] not in rt:continue
        rs,rd=rt[n.split()[-1]]
        m=next((m for a,b,m in modes if a<=s<=b),None)
        if not m or rs<s:continue
        end=rs+rd
        r=dict(pair=int(pair),build=v,mode=m,t=s,id=n.split()[-1],cpu=(end-s)/1e3,pre=(rs-s)/1e3,rt=rd/1e3,ui=d/1e3)
        def cut(a,b):
            start=bisect.bisect_left(ts,a-15000000)
            return events[start:bisect.bisect_left(ts,b)]
        for role,a,b in [('UI',s,s+d),('RT',rs,end)]:
            e=[(l,t,z) for h,l,t,z in cut(a,b) if h==role and t+z>a]
            for label,state in [('run','Running'),('ready','R'),('preempt','R+'),('sleep','S')]:
                r[role+label]=sum(min(b,t+z)-max(a,t) for l,t,z in e if l=='sched-'+state)/1e3
            labels={'record':'Record View#draw()','owner':'AndroidOwner:draw','recompose':'Recomposer:recompose','apply':'Compose:applyChanges','wait':'postAndWait','animation':'animation'} if role=='UI' else {'sync':'syncFrameState','prepare':'prepareTree','swap':'eglSwap','drawRT':'Drawing ','flush':'flush commands','saveLayer':'alpha caused saveLayer','texture':'TextureOp'}
            for label,tag in labels.items():
                vals=[z for l,t,z in e if a<=t<b and l.startswith(tag)]
                r[label]=sum(vals)/1e3
                if label in ('saveLayer','texture'):r[label+'N']=len(vals)
        results.append(r)
    return results
if __name__=='__main__':
    for path in sorted(Path('slices').glob('*.csv')):
        rr=process(path)
        if 'prior' in path.name:
            print(path,len(rr),[(k,round(med(r[k] for r in rr),1)) for k in list(rr[0])[5:]])
        else:
            print(path,len(rr),[(m,round(med(r['cpu'] for r in rr if r['mode']==m))) for m in sorted(set(r['mode'] for r in rr))])
