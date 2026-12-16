import csv,json,collections
from analyze import *
runs=collect()
pairs,summary=analyze(runs)
for m in modes:
    print(m)
    for version in versions:
        samples=[r for r in runs if r['mode']==m and r['version']==version]
        print(' ',version,'draws',collections.Counter(r['draws'] for r in samples),'cache',collections.Counter(r['hits'] for r in samples),'matched',sum(r['match'] for r in samples), 'late',sum(r['deadline_miss'] for r in samples),'long',sum(r['long_gap'] for r in samples))
print('Diagnostics per launch')
for i in sorted(set(r['pair'] for r in runs)):
    print(i,*[tuple(sum(r[k] for r in runs if r['pair']==i and r['version']==v) for k in ['match','long_gap','deadline_miss','repeated_stamp']) for v in versions])
print('Paired median changes by workload with at least 95% of frames matched in both builds')
for m in modes:
    eligible=[d for d in pairs if d['mode']==m and all(r['match']>=76 for r in runs if r['pair']==d['pair'] and r['mode']==m)]
    print(m,len(eligible),*[round(med(d[k+'Change'] for d in eligible),2) for k in ['ui','draw','total']])
