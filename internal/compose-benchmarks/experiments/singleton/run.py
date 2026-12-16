from pathlib import Path
import subprocess, time, csv, io, re, hashlib, zipfile, random, json, statistics
root=Path(__file__).resolve().parent
results=root/'results'
results.mkdir(exist_ok=True)
def adb(*args):
    return subprocess.check_output(['adb','-s','emulator-5564',*args],text=True,timeout=28)
assert adb('emu','avd','name').splitlines()[0]=='Factory37'
def run(version, mode, trial, label):
    pkg='coil3.restartbench.'+version
    out=results/label
    launch=adb('shell','am','start','-W','-S','-n',pkg+'/scroll.bench.MainActivity','--ei','trial',str(trial),'--es','mode',mode)
    assert 'Status: ok' in launch,launch
    time.sleep(3.13)
    for i in range(20):
        logs=adb('logcat','-d','-s','CoilRestartTest:I')
        latest=[l for l in logs.splitlines() if f'{pkg} trial={trial} mode={mode} ' in l]
        if latest: break
        time.sleep(0.35)
    if not latest:
        raise ValueError(adb('shell','logcat -d -s AndroidRuntime:E | tail -16'))
    summary=latest[-1].split('CoilRestartTest: ')[-1]
    data=adb('exec-out','cat',f'/sdcard/Android/data/{pkg}/files/result-{trial}.csv')
    rows=list(csv.DictReader(io.StringIO(data)))
    assert len(rows)==120 and 'misses=0 ' in summary and 'peak=18 end=0 ' in summary, summary
    for row in rows:
        i=int(row['n'])+1
        assert int(row['index'])*210+int(row['offset']) == 63*min(i,120-i)
    valid=[r for r in rows if r['vsync']]
    assert all(int(r['deadline'])>0 and r['stamp']==r['vsync'] for r in valid)
    print(label, summary.split('mode=')[1].split(' metrics=')[0], 'UI',round(statistics.median(sum(int(r[k]) for k in ('input','anim','layout','draw')) for r in valid)/1e6,3),flush=True)
    if len(valid)<118:out=results/('exclude-'+label+'-'+str(trial))
    costs=adb('exec-out','cat',f'/sdcard/Android/data/{pkg}/files/cost-{trial}.csv')
    samples=list(csv.DictReader(io.StringIO(costs)))
    assert len(samples)==(0 if mode=='plain' else 120),summary
    assert sum(int(c['ns']) for c in samples)==int(re.search(r'setupNs=(\d+)',summary)[1])
    out.with_suffix('.cost').write_text(costs)
    out.with_suffix('.csv').write_text(data)
    out.with_suffix('.txt').write_text(summary+'\n')
    return len(valid)>=118
versions=['before','after']
hashes={}
for v in versions:
    path=root/(v+'.apk')
    for _ in range(150):
        if path.exists() and zipfile.is_zipfile(path):break
        time.sleep(1)
    with zipfile.ZipFile(path) as z:
        hashes[v]={f:hashlib.sha256(z.read(f)).hexdigest() for f in z.namelist() if f.endswith('.dex')}
    print('install',v,hashes[v],flush=True)
    assert 'Success' in adb('install','--no-incremental','-r',str(path))
    assert 'Success' in adb('shell','cmd','package','compile','-m','speed','-f','coil3.restartbench.'+v)
(root/'hashes.json').write_text(json.dumps(hashes,indent=2))
def batch(v,trial,rep,reverse):
    pkg='coil3.restartbench.'+v
    path=results/f'{rep}-batch-{v}.csv'
    if path.exists():return
    launch=adb('shell','am','start','-W','-S','-n',pkg+'/scroll.bench.MainActivity','--ei','trial',str(trial),'--es','mode','batch','--ez','reverse',str(reverse).lower())
    assert 'Status: ok' in launch
    time.sleep(2.9)
    for _ in range(20):
        data=adb('exec-out','cat',f'/sdcard/Android/data/{pkg}/files/batch-{trial}.csv')
        if data.startswith('frame,'):break
        time.sleep(.3)
    rows=list(csv.DictReader(io.StringIO(data)))
    assert len(rows)==120 and all(int(r['count'])==1000 and min(int(r['stable_ns']),int(r['changing_ns']))>0 for r in rows),data[:120]
    path.write_text(data)
    print(path.stem,*[statistics.median(int(r[k])/1000 for r in rows) for k in ('stable_ns','changing_ns')],flush=True)
trial=int(time.time())%10000000
time.sleep(2)
modes=['ready','lazy','plain','change','batch']
for rep in range(6):
    order=modes[rep%5:]+modes[:rep%5]
    if rep%2: order.reverse()
    for mode in order:
        variants=versions.copy()
        if (modes.index(mode)+rep)%2: variants.reverse()
        for v in variants:
            label=f'{rep+1}-{mode}-{v}'
            if (results/(label+'.txt')).exists():continue
            if mode=='batch':
                trial+=1
                batch(v,trial,rep+1,rep in [1,2,5])
                continue
            for attempt in range(4):
                trial+=1
                if run(v,mode,trial,label):break
            else:raise RuntimeError(label)
