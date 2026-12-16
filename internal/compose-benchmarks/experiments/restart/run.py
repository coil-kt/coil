from pathlib import Path
import subprocess, time, csv, io, re, hashlib, zipfile, random, json, statistics
root=Path(__file__).resolve().parent
results=root/'results'
results.mkdir(exist_ok=True)
def adb(*args):
    return subprocess.check_output(['adb','-s','emulator-5564',*args],text=True,timeout=28)
assert adb('emu','avd','name').splitlines()[0]=='Restart37'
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
    out.with_suffix('.csv').write_text(data)
    out.with_suffix('.txt').write_text(summary+'\n')
    return len(valid)>=118
versions='current helpers all inner slotplain content factory core'.split()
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
assert hashes['current']==hashes['helpers']
modes={
    'plain':['current','helpers','all','inner'],
    'offset':['current','helpers','all','inner'],
    'single':['current','core','all'],
    'sub':['current','all','slotplain','inner','content'],
    'subplain':['current','slotplain','all'],
    'painter':['current','all'],
    'factory':['current','factory']
}
trial=int(time.time())%10000000
time.sleep(2)
for rep in range(4):
    order=list(modes)
    if rep%2: order.reverse()
    for mode in order:
        variants=modes[mode].copy()
        if rep>=2:variants=variants[len(variants)//2:]+variants[:len(variants)//2]
        if rep%2:variants.reverse()
        for v in variants:
            label=f'{rep+1}-{mode}-{v}'
            if (results/(label+'.txt')).exists():continue
            for attempt in range(4):
                trial+=1
                if run(v,mode,trial,label):break
            else:raise RuntimeError(label)
