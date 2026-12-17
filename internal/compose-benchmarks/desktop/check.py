from pathlib import Path
import csv, math, statistics as st, json
d=Path('matched')
S=list(csv.DictReader(open('summary.csv')))
assert len(S)==11
for s in S:
    k=s['scenario']
    raw=[]
    for r in range(1,23):
        x=list(csv.DictReader(open(d/f'round{r}.csv')))
        builds=[[row for row in x if row['scenario']==k and row['build']==b and int(row['block'])>20] for b in ('main','changed')]
        assert all(len(b)==32 for b in builds)
        raw.append(builds)
    for measure,op,field,scale in [('typical_wall_us',st.median,'elapsed_ns',80000),('wall_us',st.mean,'elapsed_ns',80000),('cpu_us',st.mean,'cpu_ns',80000),('bytes',st.mean,'thread_bytes',80)]:
        vals=[[op(int(q[field]) for q in b)/scale for b in pair] for pair in raw]
        for ix,ver in enumerate(('base','pr')):
            val=st.geometric_mean(row[ix] for row in vals)
            assert math.isclose(val,float(s[measure+'_'+ver]),rel_tol=1e-10)
        ratio=st.geometric_mean(v[1]/v[0] for v in vals)
        assert abs(100*(ratio-1)-float(s[measure+'_pct']))<1e-8
    print(f"{k:12}",' '.join(f"{float(s[m]):.2f}" for m in 'wall_us_base wall_us_pr typical_wall_us_pct p95_us_base p95_us_pr p95_us_pct p99_us_pct cpu_us_pct bytes_base bytes_pr bytes_pct main_first_pct changed_first_pct late_pct'.split()))
html=Path('report.html').read_text()
checks="""
for (const button of $('buttons').children) {
    button.click();
    if ($('chart').querySelectorAll('tbody tr').length!==11 ||
        $('chart').querySelectorAll('circle').length!==11 ||
        /undefined|NaN|Infinity/.test(document.body.innerText) ||
        $('chart').querySelector('tbody').clientHeight===0 && !$('chart').offsetHeight)
            throw Error(button.innerText);
}
if ($('buttons').children.length!==7 || $('counts').querySelectorAll('tbody tr').length!==11 || $('checks').querySelectorAll('tbody tr').length!==11) throw Error('incomplete');
display('typical_wall_us');
document.body.dataset.validated='ok';
"""
Path('validate.html').write_text(html.replace('</script>',checks+'</script>'))
