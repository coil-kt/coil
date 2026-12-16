from setup import adb,verify
from pathlib import Path
from macro import run
import csv,json,sys,random,time
modes=['grid','one','force','bare','fresh','flat','modulate']
def sequence():
    rng=random.Random(204)
    perm=modes.copy();rng.shuffle(perm)
    for i in range(8):
        seq=perm[i:]+perm[:i] if i<7 else list(reversed(perm))
        yield i+1,['main','combined'] if i%4 in (0,3) else ['combined','main'],seq
if __name__=='__main__':
    verify()
    schedule=list(sequence())
    Path('test/order.json').write_text(json.dumps(schedule))
    for i,versions,seq in schedule:
        for v in versions:
            name='-'.join(seq)
            run(i,v,name,1)
            prefix=f'{i:02d}-{v}-{name}'
            counts=list(csv.DictReader(open('test/'+prefix+'-1-counts.csv')))
            assert [c['mode'] for c in counts]==seq
            frames=list(csv.DictReader(open('test/'+prefix+'-1-frames.csv')))
            assert len(frames)==90*len(seq)
            for j,r in enumerate(frames):assert int(r['pos'])==31+j%90 and int(r['n'])==j%90 and r['mode']==seq[j//90]
            print(' | '.join(r['mode']+' '+r['draws'] for r in counts),flush=True)
            assert all(r['misses']=='0' and r['factories']=='1' and r['hits']=='0' and r['rows']=='5400' for r in counts),counts
            assert Path('perf/'+prefix+'-1.perfetto-trace').exists()
