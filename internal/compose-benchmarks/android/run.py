from setup import adb,verify
from pathlib import Path
import time,random,csv,io,sys,json
modes='plain bare placeholder callback offset grid painter sub'.split()
versions=['main','combined']
def order():
    rng=random.Random(81763)
    # shuffle then use cyclic rotations and their reverses
    base=modes.copy()
    rng.shuffle(base)
    offsets=list(range(8));rng.shuffle(offsets)
    offsets+=rng.sample(range(8),4)
    for i,j in enumerate(offsets):
        sequence=base[j:]+base[:j]
        if i%4>=2:sequence.reverse()
        yield i+1, (versions if i%4 in (0,3) else versions[::-1]),sequence
def run(v,seq,rep,steps=80,warm=40):
    pkg='coil3.scrollbench.'+v
    trial=int(time.time()*100)%1000000000
    start=time.time()
    flag=adb('shell','am','start','-W','-S','-n',pkg+'/scroll.bench.MainActivity','--ei','trial',str(trial),'--es','modes','-'.join(seq),'--ei','steps',str(steps),'--ei','warm',str(warm))
    assert 'Status: ok' in flag,flag
    time.sleep(len(seq)*((steps+warm)/60+.245))
    for _ in range(40):
        log=adb('logcat','-d','-s','CoilPaired:I')
        found=[l for l in log.splitlines() if f'DONE {pkg} {trial} ' in l]
        if found: break
        time.sleep(.32)
    if not found:raise ValueError(adb('shell','logcat -d -s AndroidRuntime:E | tail -40'))
    print(time.strftime('%H:%M:%S'),rep,v,found[-1].split('DONE')[-1],round(time.time()-start,2),flush=True)
    rows={}
    for k in ['frames','counts']:
        data=adb('exec-out','cat',f'/sdcard/Android/data/{pkg}/files/{k}-{trial}.csv')
        (folder/f'{rep:02d}-{v}-{k}.csv').write_text(data+'\n')
        rows[k]=list(csv.DictReader(io.StringIO(data)))
    assert len(rows['counts'])==len(seq) and len(rows['frames'])==steps*len(seq)
    for i,m in enumerate(seq):
        count=rows['counts'][i]
        assert count['mode']==m and count['misses']=='0' and count['factories']=='1',count
        for j,s in enumerate(rows['frames'][i*steps:(i+1)*steps]):
            assert s['mode']==m and int(s['n'])==j and int(s['pos'])==(warm+j+1 if m=='grid' else 63*min(j+1,steps-1-j)),s
            if s['vsync']:assert s['stamp']==s['vsync'] and int(s['deadline'])>0
        print(m,count['draws'],count['rows'],count['hits'],end=' / ')
    print(flush=True)
if __name__=='__main__':
    verify()
    pilot='pilot' in sys.argv
    folder=Path('pilot' if pilot else 'data')
    folder.mkdir(exist_ok=True)
    schedule=list(order())
    (folder/'order.json').write_text(json.dumps(schedule))
    for i,vs,seq in schedule:
        if pilot and i>1:break
        if all((folder/f'{i:02d}-{v}-counts.csv').exists() for v in vs):continue
        print('pair',i,vs,seq,flush=True)
        for v in vs:
            run(v,seq,i,20,10) if pilot else run(v,seq,i)
