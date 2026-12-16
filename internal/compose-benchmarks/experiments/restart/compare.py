from pathlib import Path
import zipfile,hashlib,re,json
root=Path(__file__).resolve().parent
def dex(v):return zipfile.ZipFile(root/(v+'.apk')).read('classes.dex')
def normalized(data):
    # Ignore the signature, checksum, and the R8 mapping identifier that encodes source positions.
    key=re.search(rb'r8-map-id-([0-9a-f]{64})',data).group(1)
    return data[:8]+data[32:].replace(key,b'0'*64)
def sha(data):return hashlib.sha256(data).hexdigest()
out={}
for name in ['current','helpers','clean']:
 data=dex(name)
 out[name]={'raw':sha(data),'no_signature_checksum_map_id':sha(normalized(data))}
print(out)
(root/'dex.json').write_text(json.dumps(out,indent=2))
assert dex('current')==dex('helpers')
assert normalized(dex('current'))==normalized(dex('clean'))
