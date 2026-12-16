from pathlib import Path
import shutil
d=Path(__file__).resolve().parent
root=d/'src'
shutil.copytree(d/'scrolltest',root/'scrolltest',dirs_exist_ok=True)
p=root/'settings.gradle.kts'
s=p.read_text()
if 'include("scrolltest")' not in s:p.write_text(s+'\ninclude("scrolltest")\n')
p=root/'gradle/libs.versions.toml'
p.write_text(p.read_text().replace('roborazzi = "1.82.0"', 'roborazzi = "1.81.0"'))
