from trace import *
import csv,io
verify()
dest=Path('slices')
dest.mkdir(exist_ok=True)
for path in sorted(Path('traces').glob('*grid*'))+sorted(Path('perf').glob('*.perfetto-trace')):
    target=dest/(path.stem.split('-')[0]+'-'+path.stem.split('-')[1]+('-prior' if path.parent.name=='traces' else '')+'.csv')
    if target.exists():continue
    result=query(path,Path('slices.sql').read_text())
    rows=list(csv.DictReader(io.StringIO(result)))
    print(path.name,len(rows),[r['name'] for r in rows if r['role']=='M'],flush=True)
    assert len(rows)>1000 and any(r['role']=='M' for r in rows)
    target.write_text(result+'\n')
