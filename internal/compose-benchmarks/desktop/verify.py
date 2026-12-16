from stats import *
import re
for d,n,m,cases in [('repeat',8,60,['bare']),('stress',6,72,['bare','direct','both']),('omitted',6,40,['bare','omit','offset','plain'])]:
    files=sorted(Path(d).glob('*.csv'))
    assert len(files)==n
    nv=4 if d=='omitted' else 6
    hashes=collections.defaultdict(set)
    frames=0
    for f in files:
        rs=[r for r in load(f) if r['warm']=='0']
        assert len(rs)==len(cases)*nv*m
        frames+=len(rs)*80
        for mode in cases:
            q=[r for r in rs if r['mode']==mode]
            assert len(q)==nv*m
            c=collections.Counter((r['version'],r['position']) for r in q)
            assert len(c)==nv*nv and set(c.values())=={m//nv}
            assert {r['hits'] for r in q}==({'0'} if d=='stress' else {'23'})
            for r in q:
                old=r['version'] in ['main','stable']
                if d=='stress':
                    assert int(r['rows'])==7680
                    assert int(r['draws'])==(7680 if mode=='both' and old else 0)
                else:
                    assert int(r['rows'])==(23 if mode=='plain' else 1051)
                    assert int(r['draws'])==(1000 if mode=='offset' and old else 24)
    for f in Path(d).glob('*.log'):
        for k,s in re.findall(r'PIXELS (\w+) ([a-f0-9 ]+)',f.read_text()):
            hashes[k].add(s.strip())
    assert set(hashes)==set(cases)
    assert all(len(v)==1 for v in hashes.values())
    if d=='omitted':assert hashes['bare']==hashes['omit']
    print(d,frames,'measured frames verified')
