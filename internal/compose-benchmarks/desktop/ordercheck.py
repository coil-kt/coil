from stats import *
def split(key):
    runs=collections.defaultdict(dict)
    for f in sorted(Path(key).glob('*.csv')):
        for r in load(f):
            if r['warm']=='1' or r.get('scenario',r.get('mode'))!='bare':continue
            k=(r['round'],r['block'])
            tag=r.get('build',r.get('version'))
            runs[k][tag]=(int(r.get('cpu_ns',r.get('cpu'))),int(r.get('position',1 if r.get('first')==tag else 2)))
    print(key,'bare')
    for a,b in [('main','changed'),('changed','control'),('stable','changed'),('changed','restart')]:
        pairs=[(g[a],g[b]) for g in runs.values() if a in g and b in g]
        if not pairs:continue
        print(a,b,[(len(l),round(med(l),3)) for x in (True,False,None) if (l:=[100*(v/u-1) for (u,i),(v,j) in pairs if x==None or (i<j)==x])])
if __name__=='__main__':
    for d in sys.argv[1:]:split(d)
