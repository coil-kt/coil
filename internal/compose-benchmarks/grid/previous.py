from perfstats import *
metrics=[]
for r in load('macro-results.csv'):
    if r['mode']!='grid':continue
    p=Path("macro")/f"0{r['block']}-{r['build']}-grid-{r['iteration']}-frames.csv"
    event=[x for x in load(p) if x['vsync']]
    d=dict(block=int(r['block']),launch=int(r['iteration']),build=r['build'],cpu=1000*float(r['cpuMs']))
    for k in ['anim','draw','layout','sync','command','gpu','total','active']:
        d[k]=med(sum(int(x[j]) for j in (['input','anim','layout','draw'] if k=='active' else [k]))/1000 for x in event)
    metrics.append(d)
save('original.csv',metrics)
for k in list(metrics[0])[3:]:
    a,b=[[x[k] for x in metrics if x['build']==v] for v in ['main','combined']]
    print(k,round(med(a)),round(med(b)),round(med(b)-med(a)),[round(j-i) for i,j in zip(a,b)])
