import subprocess,hashlib,zipfile,json
from pathlib import Path
def adb(*args):
    return subprocess.check_output(['adb','-s','emulator-5564',*args],text=True,timeout=60).strip()
def verify():
    assert adb('emu','avd','name').splitlines()[0]=='Paired37'
    assert adb('shell','getprop','sys.boot_completed')=='1'
    assert '420' in adb('shell','wm','density') and '1080x2424' in adb('shell','wm','size')
if __name__=='__main__':
    verify()
    print(adb('shell','getprop','ro.build.fingerprint'))
    adb('shell','input','keyevent','KEYCODE_WAKEUP')
    adb('shell','wm','dismiss-keyguard')
    adb('shell','settings','put','system','screen_off_timeout','3600000')
    hashes={}
    for v in ['main','combined']:
        path=v+'.apk'
        with zipfile.ZipFile(path) as z:
            hashes[v]={k:hashlib.sha256(z.read(k)).hexdigest() for k in z.namelist() if k.endswith('.dex')}
        print(v,hashes[v],flush=True)
        assert 'Success' in adb('install','--no-incremental','-r',path)
        assert 'Success' in adb('shell','cmd','package','compile','-m','speed','-f','coil3.scrollbench.'+v)
    assert hashes['main']!=hashes['combined']
    Path('hashes.json').write_text(json.dumps(hashes,indent=2))
