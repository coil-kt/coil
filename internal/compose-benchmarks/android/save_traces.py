from pathlib import Path
import re,subprocess
from setup import verify,adb
verify()
dir=Path('traces')
dir.mkdir(exist_ok=True)
available=adb('shell','ls /sdcard/Android/media/coil3.timing').splitlines()
for path in sorted(Path('macro').glob('0[1234]-*.log')):
    files=re.findall(r'additionalTestOutputFile_RealFrames_measure_iter\d+_[^=\n]+=(/storage/emulated/0/Android/media/coil3.timing/RealFrames_measure_iter\d+_[\d-]+\.perfetto-trace)',path.read_text())
    assert len(files)==2,(path,files)
    for i,file in enumerate(files,1):
        dest=dir/(path.stem+f'-{i}.perfetto-trace')
        if Path(file).name in available:
            adb('pull',file,str(dest))
        elif i==2 and path.with_suffix('.perfetto-trace').exists():
            import shutil
            shutil.copyfile(path.with_suffix('.perfetto-trace'),dest)
        elif not dest.exists():
            continue
        assert dest.stat().st_size>2000
print('Retained traces',len(list(dir.glob('*.perfetto-trace'))))
for v in ['main','combined']:
    info=adb('shell','pm','art','dump','coil3.scrollbench.'+v)
    Path(v+'-dex.txt').write_text(info)
    print(v,info[:500])
