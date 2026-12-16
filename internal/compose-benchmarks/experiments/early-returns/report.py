from pathlib import Path
from statistics import median
import sys, csv, zipfile
out=Path(sys.argv[1])
def read(n):
    with open(n) as f:return list(csv.DictReader(f))
trials=read('micro.csv')
slots=read('slots.csv')
runs=read('runs.csv')
summary=read('summary.csv')
assert len(runs)==24 and len(trials)==12 and len(slots)==6 and len(summary)==6
html=['''<!doctype html><html lang="en"><meta charset="utf-8"><meta name="viewport" content="width=device-width, initial-scale=1">
<title>Coil · Early returns in Compose</title>
<style>body{max-width:980px;margin:auto;padding:28px 14px 64px;font:16px/1.55 system-ui;color:#20334b}h1{font-size:clamp(25px,4vw,36px);line-height:1.2;margin:12px 0}small{color:#166759;font-weight:650;letter-spacing:.08em}h2{font-size:20px;margin:25px 0 10px}aside{background:#e7f4f1;padding:14px 18px;border-radius:9px;border-left:4px solid #007267}div{overflow:auto}table{width:100%;font-size:14px;border-collapse:collapse;font-variant-numeric:tabular-nums}td,th{text-align:right;padding:10px 8px;border-bottom:1px solid #e3e8ed;white-space:nowrap}td:first-child,th:first-child{text-align:left}th{background:#f1f5f8}summary{cursor:pointer;color:#165f80;font-weight:500}details{padding:9px 0}td b{color:#007267}p{max-width:91ch}code{overflow-wrap:anywhere}</style>
<small>COIL · ANDROID API 37 · R8 RELEASE</small>
<h1>Early returns in Compose</h1>
<aside>The strongest result was for a request with an explicit size. The early return reduced the number of Compose groups on this path from three to one. Scrolling results were mixed.</aside>
<h2>Warm calls in isolation</h2>
<p>Times are per call on a Pixel 10 emulator. We used timed blocks of 500 calls to the actual request helpers or 200 success-slot invocations. Each entry is the median of six trial medians. Faster pairs count how often the revised code beat the original. Small differences can be noise.</p>''']
def table(headers,items):
    html.append('<div><table><tr>'+''.join('<th>'+x+'</th>' for x in headers)+'</tr>')
    for row in items:html.append('<tr>'+''.join('<td>'+str(x)+'</td>' for x in row)+'</tr>')
    html.append('</table></div>')
rows=[]
def add(title,group,a,b):
    x,y=median(a),median(b)
    rows.append([title,group,f'{x:.0f}',f'{y:.0f}',f'{x/y:.2f}×',str(sum(m>n for m,n in zip(a,b)))+' / 6'])
names=['raw','request','sizedRaw','sizedRequest','explicit']
for k,desc,group in zip(names,['requestOf · raw data','requestOf · ImageRequest','With resolver · raw data','With resolver · implicit size','With resolver · explicit size'],['2 → 1','2 → 1','2 → 2','3 → 2','3 → 1']):
    add(desc,group,*[[float(t[k]) for t in trials if t['variant']==v] for v in ['baseline','requests']])
add('Subcompose · success slot','3 → 2',*[list(map(lambda t:float(t[k]),slots)) for k in ['original','guard']])
table(['Workload','Groups¹','Before ns','After ns','Ratio','Faster pairs'],rows)
html.append('<p>¹ Groups added by the helper or by slot selection, excluding nested functions. With raw data, the resolver path kept two groups and improved in only two of six pairs. The slot result was small and one pair was effectively tied.</p><details><summary>Individual request trials in nanoseconds</summary>')
table(['Trial','Build']+names,[[r['rep'],r['variant']]+[round(float(r[k]),1) for k in names] for r in trials])
html.append('</details><details><summary>Individual success-slot trials in nanoseconds</summary>')
table(['Trial','Before','After'],[[r['rep'],round(float(r['original']),1),round(float(r['guard']),1)] for r in slots])
html.append('</details><h2>LazyColumn · 24 scrolls</h2><p>We compared the request changes against the baseline for AsyncImage and the painter. For SubcomposeAsyncImage we added the slot change on top of the request changes. Each workload used cached images and four pairs of runs. Late frames are totals across the four runs per build.</p>')
def t(data):
    table(['Workload','Build','UI P50 ms','UI P95 ms','Total P50 ms','Draws','Late'],[[r['mode'],r['variant'],*[f"{float(r[k]):.3f}" for k in ['ui_ms','ui_p95_ms','total_ms']],int(float(r['draws'])),r['late']] for r in data])
t(summary)
html.append('<details><summary>Individual scrolling trials</summary>')
t(runs)
html.append('</details><p>Plain uses AsyncImage. Painter and sub read the scroll offset on each row. Android FrameMetrics matched 2,878 of 2,880 scroll steps. The two omitted frames were in the painter runs with the request changes. UI time includes input, animation, layout and draw.</p></html>')
name='Compose-early-returns'
(out/(name+'.html')).write_text(''.join(html))
with zipfile.ZipFile(out/(name+'.zip'),'w',compression=zipfile.ZIP_DEFLATED) as z:
    for f in ['README.md','baseline.patch','slot.patch','utils.kt','SubcomposeAsyncImage.kt','RequestProbe.kt','build.sh','collect.py','variants.py','groups.py','run.py','analyze.py','extract.py','hashes.json','runs.csv','micro.csv','summary.csv','report.py','slots.csv','slot-hashes.json','slot-run.py','slot-build.py','SlotActivity.kt','SlotProbe.txt','slot.sh']:z.write(f)
    for d in ['scrolltest','reports','results']:
        for p in Path(d).rglob('*'):
            if p.is_file() and p.name!='variant.patch.bak':z.write(p)
    z.write(out/(name+'.html'),'report.html')
