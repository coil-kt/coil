from pathlib import Path
import subprocess
f=Path('desktopbench/src/jvmMain/kotlin/bench/Workload.kt')
s=f.read_text().replace('                        when (mode) {','''                        when (mode) {
                            "omit" -> AsyncImage(model = models[i], contentDescription = null,
                                modifier = thumb, contentScale = ContentScale.Crop)''')
target=Path('src')/f
target.write_text(s)
Path('OmittedWorkload.kt').write_text(s)
try:
    with open('omit-build.log','w') as log:
        subprocess.run(['./gradlew','--offline','--max-workers=4','--no-configuration-cache',':desktopbench:gather'],cwd='src',stdout=log,stderr=subprocess.STDOUT,check=True)
    Path('omit.jar').write_bytes(Path(Path('src/desktopbench/build/paths.txt').read_text().split(':')[0]).read_bytes())
finally:target.write_text(f.read_text())
import zipfile
with zipfile.ZipFile('omit.jar') as z, open('call-sites.txt','w') as fp:
    names=[f[:-6].replace('/','.') for f in z.namelist() if f.endswith('.class') and f.startswith('bench/')]
    subprocess.run(['javap','-p','-c','-classpath','omit.jar',*names],stdout=fp,check=True)
