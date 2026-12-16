from pathlib import Path
import sys,subprocess,re,shutil
root=Path(__file__).resolve().parent
v=sys.argv[1]
out=root/'reports'/v
for m in ['coil-compose-core','coil-compose']:
 mod=root/'src'/m
 for f in (mod/'build/composeMetrics').glob('*-composables.*'):shutil.copy(f,out/f.name)
 classes=mod/'build/classes/kotlin/android/main'
 for path in (classes/'coil3/compose').rglob("*.class"):
    jname=str(path.relative_to(classes))[:-6].replace('/','.')
    if "SubcomposeAsyncImageKt" not in jname and not jname.endswith("Kt"):continue
    dis=subprocess.check_output(['javap','-p','-c','-classpath',str(classes),jname],text=True)
    if 'androidx/compose/runtime/Composer' not in dis: continue
    dis=re.sub(r'#\d+', '#',dis)
    dis=re.sub(r'\(\w+\.kt:\d+\)', '(source)',dis)
    dis=re.sub(r'// String (?:C|P|\d+@)[^\n]*','// source',dis)
    (out/(jname+'.txt')).write_text(dis)
