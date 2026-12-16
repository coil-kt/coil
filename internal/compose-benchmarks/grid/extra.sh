set -eu
cp controls/src/main/kotlin/scroll/bench/MainActivity.kt src/scrolltest/src/main/kotlin/scroll/bench/
(cd src && ./gradlew --offline --max-workers=4 :scrolltest:assembleRelease -PprobeVariant=combined > ../extra-build.log 2>&1) || { tail -25 extra-build.log; exit 1; }
cp src/scrolltest/build/outputs/apk/release/scrolltest-release.apk controls.apk
python3 -B - <<'PY'
from setup import *
verify()
assert 'Success' in adb('install','--no-incremental','-r','controls.apk')
assert 'Success' in adb('shell','cmd','package','compile','-m','speed','-f','coil3.scrollbench.combined')
with zipfile.ZipFile('controls.apk') as z:
    Path('controls-hash.txt').write_text(hashlib.sha256(z.read('classes.dex')).hexdigest())
PY
caffeinate -i python3 -B extra.py
