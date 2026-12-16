from trace import *
import csv,io
verify()
dest=Path('replay/slices')
dest.mkdir(exist_ok=True)
for path in sorted(Path('replay/perf').glob('*.perfetto-trace')):
    target=dest/(path.stem+'.csv')
    if target.exists():continue
    result=query(path,Path('slices.sql').read_text())
    rows=list(csv.DictReader(io.StringIO(result)))
    print(path.name,len(rows),flush=True)
    assert len(rows)>1000 and any(r['role']=='M' for r in rows)
    target.write_text(result+'\n')
