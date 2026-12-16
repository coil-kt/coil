from pathlib import Path
import sys,difflib
root=Path(__file__).resolve().parent
v=sys.argv[1]
assert v in ['before','after']
out=root/'reports'/v
out.mkdir(exist_ok=True,parents=True)
rel=Path('coil-compose/src/commonMain/kotlin/coil3/compose/singletonImageLoaders.kt')
old=(root/'setter.kt').read_text()
new=old
if v=='before':
    new=old.replace('import androidx.compose.runtime.NonRestartableComposable\n','').replace('@NonRestartableComposable\n','')
    assert len(old.splitlines())-len(new.splitlines())==2
(root/'src'/rel).write_text(new)
(out/'variant.patch').write_text(''.join(difflib.unified_diff(old.splitlines(True),new.splitlines(True),'a/'+str(rel),'b/'+str(rel))))
