from suite import *
verify()
order=['grid','image','force','direct','redraw','pace','defer']
for i in range(len(order)):
    modes=order[i:]+order[:i]
    name='-'.join(modes)
    run(11+i,'combined',name,1)
    prefix=f'{11+i:02d}-combined-{name}'
    counts=list(csv.DictReader(open('test/'+prefix+'-1-counts.csv')))
    assert [c['mode'] for c in counts]==modes
    frames=list(csv.DictReader(open('test/'+prefix+'-1-frames.csv')))
    assert len(frames)==90*len(modes)
    assert all(int(r['pos'])==31+j%90 and int(r['n'])==j%90 and r['mode']==modes[j//90] for j,r in enumerate(frames))
    print(' | '.join(r['mode']+' '+r['draws']+'/'+r['rows'] for r in counts),flush=True)
    assert all(r['misses']=='0' and r['factories']=='1' and r['hits']=='0' for r in counts)
    assert Path('perf/'+prefix+'-1.perfetto-trace').exists()
