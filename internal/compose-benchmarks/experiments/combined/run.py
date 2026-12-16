from pathlib import Path
import csv, io, re, statistics, subprocess, time, hashlib, json, zipfile
from statistics import median
root=Path(__file__).resolve().parent
results=root/'results'
results.mkdir(exist_ok=True)
def adb(*args):
    return subprocess.check_output(['adb','-s','emulator-5564',*args],text=True,timeout=30)
assert adb('emu','avd','name').splitlines()[0]=='Combined37'
assert '420' in adb('shell','wm','density') and '1080x2424' in adb('shell','wm','size')
versions=['main','combined']
hashes={}
for v in versions:
    path=root/(v+'.apk')
    with zipfile.ZipFile(path) as z:
        hashes[v]={f:hashlib.sha256(z.read(f)).hexdigest() for f in z.namelist() if f.endswith('.dex')}
    print('install',v,hashes[v],flush=True)
    assert 'Success' in adb('install','--no-incremental','-r',str(path))
    assert 'Success' in adb('shell','cmd','package','compile','-m','speed','-f','coil3.scrollbench.'+v)
assert hashes['main']!=hashes['combined']
(root/'hashes.json').write_text(json.dumps(hashes,indent=2))
def run(v,mode,trial):
    pkg='coil3.scrollbench.'+v
    launch=adb('shell','am','start','-W','-S','-n',pkg+'/scroll.bench.MainActivity','--ei','trial',str(trial),'--es','mode',mode)
    assert 'Status: ok' in launch,launch
    time.sleep(7.3)
    for _ in range(18):
        logs=adb('logcat','-d','-s','LazyScrollTest:I')
        latest=[l for l in logs.splitlines() if f'{pkg} trial={trial} mode={mode} ' in l]
        if latest:break
        time.sleep(.4)
    if not latest:raise ValueError(adb('shell','logcat -d -s AndroidRuntime:E | tail -20'))
    summary=latest[-1].split('LazyScrollTest: ')[-1]
    data=adb('exec-out','cat',f'/sdcard/Android/data/{pkg}/files/result-{trial}.csv')
    rows=list(csv.DictReader(io.StringIO(data)))
    assert len(rows)==300 and 'misses=0 ' in summary and 'peak=45 end=0 ' in summary and 'factories=1 ' in summary,summary
    for row in rows:
        i=int(row['n'])+1
        assert int(row['index'])*210+int(row['offset']) == 63*min(i,300-i)
    valid=[r for r in rows if r['vsync']]
    assert all(int(r['deadline'])>0 and r['stamp']==r['vsync'] for r in valid)
    ui=median(sum(int(r[k]) for k in ('input','anim','layout','draw')) for r in valid)/1e6
    print(v,summary.split('mode=')[1].split(' metrics=')[0], 'UI',round(ui,3),flush=True)
    return summary,data,len(valid)>=295
trial=int(time.time())%10000000
time.sleep(2)
for rep in range(1,7):
    order=['plain','offset']
    if rep in [2,3,4,5]:order+=['painter','sub']
    if rep%2==0:order.reverse()
    for mode in order:
        variants=versions if (rep%2==1) != (mode in ['offset','sub']) else versions[::-1]
        if all((results/f'{rep+9}-{mode}-{v}.txt').exists() for v in variants):continue
        for attempt in range(4):
            trial+=1
            print('pair',rep,mode,'trial',trial,flush=True)
            pair={v:run(v,mode,trial) for v in variants}
            accepted=all(a[2] for a in pair.values())
            for v,(summary,data,_) in pair.items():
                base=results/(f'{rep+9}-{mode}-{v}' if accepted else f'excluded-{trial}-{mode}-{v}')
                base.with_suffix('.csv').write_text(data)
                base.with_suffix('.txt').write_text(summary+'\n')
            if accepted: break
            print('excluded for too few matching frames',flush=True)
        else: raise RuntimeError('frame matching failed')
