from pathlib import Path
import csv, io, re, statistics, subprocess, time
from statistics import median
root=Path(__file__).resolve().parent
results=root/'results'
results.mkdir(exist_ok=True)
def adb(*args):
    return subprocess.check_output(['adb','-s','emulator-5564',*args],text=True,timeout=25)
assert adb('emu','avd','name').splitlines()[0]=='Scroll37'
def run(version, reactive, n):
    pkg='coil3.scrollbench.' + version
    name=f'{n:02d}-{"offset" if reactive else "plain"}-{version}'
    launch=adb('shell','am','start','-W','-S','-n',pkg+'/scroll.bench.MainActivity','--ei','trial',str(n),'--ez','reactive',str(reactive).lower())
    assert "Status: ok" in launch, launch
    time.sleep(7.4)
    for i in range(25):
        logs=adb('logcat','-d','-s','LazyScrollTest:I')
        latest=[l for l in logs.splitlines() if f'{pkg} trial={n} reactive={str(reactive).lower()} ' in l]
        if latest: break
        time.sleep(0.5)
    assert latest, name
    summary=latest[-1].split('LazyScrollTest: ')[-1]
    print(name,summary,flush=True)
    data=adb('exec-out','cat',f'/sdcard/Android/data/{pkg}/files/result-{n}.csv')
    (results/(name+'.csv')).write_text(data)
    (results/(name+'.txt')).write_text(summary+'\n')
    rows=list(csv.DictReader(io.StringIO(data)))
    assert len(rows)==300 and 'misses=0 ' in summary and 'peak=45 end=0 ' in summary
    for row in rows:
        i=int(row['n'])+1
        assert int(row['index'])*210+int(row['offset']) == 63*min(i,300-i)
    valid=[r for r in rows if r['vsync']]
    print('UI ms',round(median(sum(int(r[k]) for k in ('input','anim','layout','draw')) for r in valid)/1e6,3),'total ms',round(median(int(r['total']) for r in valid)/1e6,3),'late',sum(int(r['total'])>int(r['deadline']) for r in valid),'of',len(valid),flush=True)
    assert len(valid)>=295
run("fixed",False,1)
for pair in range(6):
    for offset in ([False, True] if pair%2==0 else [True,False]):
        for v in (['original','fixed'] if pair%2==0 else ['fixed','original']):
            run(v,offset,10+pair)
