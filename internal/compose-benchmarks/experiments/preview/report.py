from pathlib import Path
from statistics import median
from html import escape
import sys, csv, zipfile
out=Path(sys.argv[1])
def read(n):
    with open(n) as f:return list(csv.DictReader(f))
trials=read('micro.csv')
runs=read('runs.csv')
summary=read('summary.csv')
assert len(runs)==16 and len(trials)==12 and len(summary)==4
assert all(r['n']=='4' for r in summary)
html=['''<!doctype html><html lang="en"><meta charset="utf-8"><meta name="viewport" content="width=device-width, initial-scale=1">
<title>Coil · previewHandler verification</title>
<style>body{max-width:880px;margin:auto;padding:30px 14px 64px;font:16px/1.55 system-ui;color:#20334b}h1{font-size:clamp(25px,4vw,36px);line-height:1.2;margin:12px 0}small{color:#166759;font-weight:650;letter-spacing:.08em}h2{font-size:20px;margin:27px 0 10px}aside{background:#e7f4f1;padding:14px 19px;border-radius:9px;border-left:4px solid #007267}div{overflow:auto}table{width:100%;font-size:14px;border-collapse:collapse;font-variant-numeric:tabular-nums}td,th{text-align:right;padding:10px 9px;border-bottom:1px solid #e3e8ed;white-space:nowrap}td:first-child,th:first-child{text-align:left}th{background:#f1f5f8}summary{cursor:pointer;color:#165f80;font-weight:500}details{padding:9px 0}td b{color:#007267}pre{overflow:auto;background:#f2f5f8;padding:15px;font-size:13px}p{max-width:90ch}</style>
<small>COIL · ANDROID API 37 · R8 RELEASE</small>
<h1>Does the early return change previewHandler?</h1>
<aside>Both versions returned the expected value in normal and inspection mode, including when the mode or handler changed. The early return eliminates one Compose group per lookup. The optimized app still shows the difference.</aside>
<h2>Time per lookup</h2>
<p>Two release builds called the actual internal function from a temporary measurement loop. We checked every return value. Each trial included 50 warm-up frames and 120 measured frames with 2,000 calls per mode per frame. The table shows medians across six paired trials on a Pixel 10 emulator.</p>''']
def table(headers,lines):
    html.append('<div><table><tr>'+''.join('<th>'+x+'</th>' for x in headers)+'</tr>')
    for line in lines:html.append('<tr>'+''.join('<td>'+str(x)+'</td>' for x in line)+'</tr>')
    html.append('</table></div>')
table1=[]
for k,mode in [('normal_ns','Normal'),('preview_ns','Inspection')]:
    a,b=[[float(t[k]) for t in trials if t['variant']==v] for v in ['original','early']]
    x,y=median(a),median(b)
    table1.append([mode,f'{x:.1f}',f'{y:.1f}',f'{x-y:.1f}',f'<b>{x/y:.2f}×</b>',f'{sum(i>j for i,j in zip(a,b))} / 6'])
table(['Mode','Original ns','Early return ns','Saved ns','Speedup','Faster pairs'],table1)
html.append('<details><summary>Individual lookup trials</summary>')
table(['Trial','Build','First block','Normal ns','Inspection ns'],[[r['rep'],r['variant'],r['first'],f"{float(r['normal_ns']):.2f}",f"{float(r['preview_ns']):.2f}"] for r in trials])
html.append('</details><h2>Scrolling in a LazyColumn</h2><p>Each workload ran four times per build. Ordinary AsyncImage uses cached thumbnails. The painter workload reads the scroll offset in each row to force recomposition. Late frames are summed across trials.</p>')
names={'plain':'AsyncImage','painter':'rememberAsyncImagePainter'}
def t(data):
    table(['Workload','Build','UI P50 ms','Total P50 ms','Draws','Late'],[[names[r['mode']],r['variant'],f"{float(r['ui_ms']):.3f}",f"{float(r['total_ms']):.3f}",int(float(r['draws'])),r['late']] for r in data])
t(summary)
html.append('<details><summary>Individual scrolling trials in trial order</summary>')
t(runs)
html.append('</details><h2>Compiler evidence</h2><p>The original conditional opens a replace group on each of its two paths. Only one path executes per call. Both paths in the new version avoid that work. The excerpts below show the generated calls before optimization and the final DEX instructions.</p>')
for variant in ['original','early']:
    base=Path('reports')/variant
    body=(base/'lookup-javap.txt').read_text()
    lines=[l.strip().split(' // ')[-1].replace('InterfaceMethod androidx/compose/runtime/Composer.', '') for l in body.splitlines() if 'Composer.consume:' in l or 'ReplaceGroup:' in l or 'areturn' in l]
    html.append('<details><summary>'+variant.title()+' · selected JVM calls and optimized Android method</summary><pre>'+escape('\n'.join(lines))+'</pre><pre>'+escape((base/'lookup-dex.txt').read_text())+'</pre></details>')
html.append('</html>')
name='Preview-handler-benchmark'
(out/(name+'.html')).write_text(''.join(html))
with zipfile.ZipFile(out/(name+'.zip'),'w',compression=zipfile.ZIP_DEFLATED) as z:
    for f in ['README.md','early.patch','lookup.patch','early.kt','original.kt','PreviewProbe.kt','build.sh','collect.py','variants.py','run.py','analyze.py','extract.py','hashes.json','runs.csv','micro.csv','summary.csv','report.py']:z.write(f)
    for d in ['scrolltest','reports','results']:
        for p in Path(d).rglob('*'):
            if p.is_file(): z.write(p)
    z.write(out/(name+'.html'),'report.html')
