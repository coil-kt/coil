import subprocess,csv,io,time,statistics,pathlib
def adb(*args):
    return subprocess.check_output(['adb','-s','emulator-5564',*args],text=True,timeout=40)
assert adb('emu','avd','name').splitlines()[0]=='ReadOnly37'
pkg='coil3.restartbench.micro'
assert 'Success' in adb('install','--no-incremental','-r','micro.apk')
assert 'Success' in adb('shell','cmd','package','compile','-m','speed','-f',pkg)
root=pathlib.Path('micro')
root.mkdir(exist_ok=True)
trial=int(time.time())%10000000
for n in range(4):
    for mode in ([False,True] if n%2==0 else [True,False]):
        reverse=n in (1,2)
        trial+=1
        launch=adb('shell','am','start','-W','-S','-n',pkg+'/scroll.bench.MainActivity','--ei','trial',str(trial),'--ez','inspection',str(mode).lower(),'--ez','reverse',str(reverse).lower())
        assert 'Status: ok' in launch
        time.sleep(3.2)
        for _ in range(15):
            data=adb('exec-out','cat',f'/sdcard/Android/data/{pkg}/files/micro-{trial}.csv')
            if data.startswith('frame,'):break
            time.sleep(.45)
        rows=list(csv.DictReader(io.StringIO(data)))
        assert len(rows)==120 and all(int(r['count'])==2000 and min(int(r['original_ns']),int(r['early_ns']))>0 for r in rows),data[:110]
        filename=f'{n+1}-preview{int(mode)}-reverse{int(reverse)}.csv'
        (root/filename).write_text(data)
        print(filename,*[statistics.median(int(r[k])/2000 for r in rows) for k in ['original_ns','early_ns']],flush=True)
