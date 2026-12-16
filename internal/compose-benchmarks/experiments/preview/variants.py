from pathlib import Path
import sys,shutil
d=Path(__file__).resolve().parent
v=sys.argv[1]
assert v in ['original','early']
dest=d/'src/coil-compose-core/src/commonMain/kotlin/coil3/compose/internal/utils.kt'
shutil.copyfile(d/(v+'.kt'),dest)
(d/'reports'/v).mkdir(exist_ok=True,parents=True)
