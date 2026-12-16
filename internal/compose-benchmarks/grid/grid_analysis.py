from results import *
def median_change(a,b):return med([percent(x,y) for x,y in zip(a,b) if x])
def group(v,m,stage=1):
    return {r['pair']:r for r in rows if r['build']==v and r['mode']==m and (r['pair']<10)==(stage==1)}
def tabledata(a,b,title,stage=1):
    samples=[]
    for k in fields:
        order=sorted(a.keys() & b.keys())
        if not order:continue
        x=[a[i][k] for i in order]
        y=[b[i][k] for i in order]
        if k=='cpu':
            print(title,' '.join(f'{percent(c,d):+.1f}' for c,d in zip(x,y)))
        samples.append(dict(stage=stage,comparison=title,metric=k,n=len(x),base=med(x),other=med(y),
                            median_delta=med(d-c for c,d in zip(x,y)),paired_pct=median_change(x,y) if min(x)>0 else None,
                            overall_pct=percent(med(x),med(y)),lower=sum(d<c for c,d in zip(x,y)),higher=sum(d>c for c,d in zip(x,y))))
    return samples
rows,frames=combine()
save('per-run.csv',rows)
save('per-frame.csv',frames)
old,of=combine(True)
if old:
    save('prior-traces.csv',old)
    save('prior-frames.csv',of)
fields=['cpu','p95','pre','rt','active','ui','recompose','apply','record','owner','wait','sync','prepare','drawRT','flush','swap','saveLayerN','textureN','UIrun','UIready','UIsleep','RTrun','RTready','RTsleep','draw','command','gpu','total','draws','rows']
comparisons=[]
for m in names:
    comparisons+=tabledata(group('main',m),group('combined',m),'main vs combined '+m)
for v in ['main','combined']:
    for m in names[1:]:
        comparisons+=tabledata(group(v,'grid'),group(v,m),v+' grid vs '+m)
for m in ['image','force','direct','redraw','pace','defer']:
    comparisons+=tabledata(group('combined','grid',2),group('combined',m,2),'controls grid vs '+m,2)
comparisons+=tabledata(group('combined','image',2),group('combined','redraw',2),'image vs redraw',2)
save('effects.csv',comparisons)
print('Total',len(rows),len(frames),'frame range',min(r['frames'] for r in rows),max(r['frames'] for r in rows))
for stage,modes in [(1,names),(2,['grid','image','redraw','force','pace','direct','defer'])]:
    for v in ['main','combined']:
        for m in modes:
            r=group(v,m,stage)
            if not r:continue
            print(stage,v,m,len(r),*(round(med(z[k] for z in r.values())) for k in ['cpu','pre','rt','active','draw','record','wait','sync','command','swap','saveLayerN','gpu','total','draws']))
