import pathlib,sys,shutil
from pathlib import Path
d=Path(sys.argv[1])
d.mkdir(exist_ok=True)
for i,path in enumerate(Path('src/desktopbench/build/paths.txt').read_text().split(':')):
    f=Path(path)
    assert f.is_file()
    shutil.copy2(f,d/(f'{i:03d}-'+f.name))
