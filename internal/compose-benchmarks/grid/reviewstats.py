from perfstats import *
new=load('standalone.csv')
for r in new:print(r['block'],r['build'],r['iteration'],*[round(float(r[k])) for k in ['cpu','active','pre','rt','RTrun','RTsleep','flush','command','swap','total','late']])
for subset in [range(1,5),range(5,9),range(1,9),(1,3,6,8),(2,4,5,7)]:
 print(subset)
 for key in ['cpu','active','command','flush','p95','total']:
    a,b=[[float(r[key]) for r in new if r['build']==v and int(r['block']) in subset] for v in ('main','combined')]
    deltas=[100*(y/x-1) for x,y in zip(a,b)]
    print(key,round(med(a),2),round(med(b),2),'% overall',round(100*(med(b)/med(a)-1),2),'paired',round(med(deltas),2),sum(x<0 for x in deltas))
print(sum(int(r['matched']) for r in new),sum(int(r['n']) for r in new))
