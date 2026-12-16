import re, zipfile, hashlib, pathlib
for p in sorted(pathlib.Path('.').glob('*.apk')):
 with zipfile.ZipFile(p) as z:
    d=z.read('classes.dex')
    key=re.search(rb'r8-map-id-([0-9a-f]{64})',d).group(1)
    norm=d[:8]+d[32:].replace(key,b'0'*64)
    print(p,len(d),hashlib.sha256(norm).hexdigest())
