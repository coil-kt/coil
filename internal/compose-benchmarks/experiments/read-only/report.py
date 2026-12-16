from pathlib import Path
from statistics import median
import csv, sys, zipfile, shutil
out=Path(sys.argv[1])
rows=list(csv.DictReader(open('summary.csv')))
assert len(rows)==11 and all(int(r['n'])==4 for r in rows)
labels={'plain':'AsyncImage','offset':'AsyncImage with offset reads','painter':'rememberAsyncImagePainter with offset reads','factory':'Root recomposed every frame'}
variants={'current':'Baseline','removed':'Remove all three','early':'Early return'}
data=[]
for p in sorted(Path('micro').glob('*.csv')):
    a=list(csv.DictReader(p.open()))
    assert len(a)==120
    t=[median(int(r[k])/int(r['count']) for r in a) for k in ['original_ns','early_ns']]
    data.append([p.stem,*t])
assert len(data)==8
with open('micro-summary.csv','w') as f:
    w=csv.writer(f)
    w.writerow(['trial','original_ns_per_call','early_ns_per_call'])
    w.writerows(data)
html=['''<!doctype html><html lang="en"><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">
<title>Coil · ReadOnlyComposable</title>
<style>body{max-width:880px;margin:auto;padding:28px 15px 60px;font:16px/1.55 system-ui;color:#1b3042}h1{font-size:clamp(21px,4vw,32px);line-height:1.25}small{color:#176458;font-weight:650}h2{font-size:19px;margin:26px 0 8px}aside{background:#e7f4f1;padding:15px;border-radius:10px}div{overflow:auto}table{width:100%;font-size:14px;border-collapse:collapse;font-variant-numeric:tabular-nums}td,th{text-align:right;padding:9px 6px;border-bottom:1px solid #ddd;white-space:nowrap}td:first-child,th:first-child{text-align:left}th{background:#f2f6fa}summary{cursor:pointer;color:#165f80}details{margin-top:14px}</style>
<small>COIL · ANDROID API 37 · R8 RELEASE</small><h1>ReadOnlyComposable in a LazyColumn</h1>
<aside>Removing the three annotations left optimized Android instructions unchanged. Differences between those two builds show the measurement noise. The early return keeps all three annotations and eliminates a group in the preview lookup.</aside>''']
html.append(f'<p>Pixel 10 emulator · 60 Hz · 44 scrolls · {sum(int(r["matched"]) for r in rows):,} matched frames out of 5,280. All images were in the memory cache. Times are medians of four trials. Each trial scrolls 18 rows down and back.</p>')
def table(headers,lines):
    html.append('<div><table><tr>'+''.join('<th>'+x+'</th>' for x in headers)+'</tr>')
    for line in lines: html.append('<tr>'+''.join('<td>'+str(x)+'</td>' for x in line)+'</tr>')
    html.append('</table></div>')
for mode,title in labels.items():
    html.append('<h2>'+title+'</h2>')
    def show(src,detail=False):
        timing='factory_us' if mode=='factory' else 'call_us'
        table(['Build','UI P50 ms','UI P95 ms','Total P50 ms','Setter µs' if mode=='factory' else 'Call µs','Draws','Late'],[
            [(r['rep']+' · ' if detail else '')+variants[r['variant']],*[f'{float(r[k]):.3f}' for k in ['ui_ms','ui_p95_ms','total_ms',timing]],int(float(r['draws'])),r['late']] for r in src if r['mode']==mode])
    show(rows)
    html.append('<details><summary>Individual runs</summary>')
    show(csv.DictReader(open('runs.csv')),True)
    html.append('</details>')
html.append('<p>UI includes input, animation, layout and draw. Total includes GPU and scheduling time. Late counts missed frame deadlines across four runs. Draws are per run. Calls measure only synchronous work.</p><h2>Preview lookup in isolation</h2>')
summary=[]
for i in range(2):
    a,b=[median(r[k] for r in data if 'preview'+str(i) in r[0]) for k in (1,2)]
    summary.append([['Normal','Inspection'][i],f'{a:.1f}',f'{b:.1f}',f'{a-b:.1f}'])
print(summary)
table(['Mode','Baseline ns','Early return ns','Saved per call ns'],summary)
html.append('<p>Each run times 2,000 lookups per variant per frame after warm-up and checks every result. Four runs of 120 frames per mode balance the order. The table reports medians of per-run medians. These isolated timings include the loop and result check.</p></html>')
name='ReadOnlyComposable'
(out/(name+'.html')).write_text(''.join(html))
shutil.copyfile('runs.csv',out/(name+'-runs.csv'))
with zipfile.ZipFile(out/(name+'.zip'),'w',compression=zipfile.ZIP_DEFLATED) as z:
    for f in ['README.md','baseline.patch','utils.kt','singletonImageLoaders.kt','build.sh','collect.py','variants.py','run.py','analyze.py','compare.py','normalized.txt','hashes.json','Micro.kt','micro.sh','micro.py','micro-summary.csv','micro-methods.txt','summary.csv','runs.csv','report.py']:z.write(f)
    for base in ['scrolltest','micro','reports','results']:
        for p in Path(base).rglob('*'):
            if p.is_file() and 'prior' not in p.parts:z.write(p)
    z.write(out/(name+'.html'),'report.html')
