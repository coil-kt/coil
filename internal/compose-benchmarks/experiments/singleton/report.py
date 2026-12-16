from pathlib import Path
from statistics import median
import csv,zipfile,sys
out=Path(sys.argv[1])
def rows(f):
    with open(f) as fp:return list(csv.DictReader(fp))
runs=rows('runs.csv')
batches=rows('batches.csv')
original=rows('replay/runs.csv')
assert len(runs)==48 and len(batches)==12 and len(original)==8
def group(mode):
    return [r for r in runs if r['mode']==mode]
def compare(data,key):
    pairs={}
    for r in data:
        pairs.setdefault((r.get('mode','batch'),int(r['rep'])),{})[r['variant']]=float(r[key])
    samples=[(r['before'],r['after']) for r in pairs.values()]
    assert len(samples)*2==len(data)
    a,b=map(median,zip(*samples))
    return a,b,sum(x>y for x,y in samples),len(samples)
measures=[
 ('Initial call in a fresh process',runs,'first_us'),
 ('Initialized · same factory',group('ready'),'setter_us'),
 ('Initialized · alternating factories',group('change'),'setter_us'),
 ('Uninitialized · same factory',group('lazy'),'setter_us'),
 ('Original harness · uninitialized',original,'factory_us')
]
labels={'plain':'Ordinary scroll','ready':'Initialized · same factory','change':'Initialized · alternating factories','lazy':'Uninitialized · same factory'}
html=['''<!doctype html><html lang="en"><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">
<title>Coil · Factory setter benchmark</title>
<style>body{max-width:980px;margin:auto;padding:28px 16px 60px;font:16px/1.55 system-ui;color:#1b3042}h1{font-size:clamp(25px,4vw,38px);line-height:1.22;margin:12px 0}small{color:#166759;font-weight:650;letter-spacing:.07em}h2{font-size:21px;margin:26px 0 8px}aside{background:#e7f4f1;padding:15px 18px;border-radius:10px;border-left:4px solid #007267}div{overflow:auto}table{width:100%;font-size:14px;border-collapse:collapse;font-variant-numeric:tabular-nums}td,th{text-align:right;padding:10px 9px;border-bottom:1px solid #e3e8ed;white-space:nowrap}td:first-child,th:first-child{text-align:left}th{background:#f1f5f8}summary{cursor:pointer;color:#165f80;font-weight:500}details{padding:8px 0}td b{color:#007267}code{font-size:.92em;overflow-wrap:anywhere}p{max-width:90ch}</style>
<small>COIL · ANDROID API 37 · R8 RELEASE</small>
<h1>Singleton image loader factory</h1>
<p>Only <code>@NonRestartableComposable</code> changed on <code>setSingletonImageLoaderFactory</code>. Both builds kept <code>@ReadOnlyComposable</code>. Six paired trials per workload alternated the starting build. The original activity ran separately for four pairs.</p>''']
a,b,w,n=compare(group('ready'),'setter_us')
html.append(f'<aside>With an initialized singleton and a stable factory, adding the annotation saved <b>{a-b:.3f} µs</b> per forced root recomposition. Ordinary scrolling made <b>zero</b> setter calls after setup. Each app using the singleton created its loader once.</aside>')
def table(headers,lines):
    html.append('<div><table><tr>'+''.join('<th>'+x+'</th>' for x in headers)+'</tr>')
    for line in lines: html.append('<tr>'+''.join('<td>'+str(x)+'</td>' for x in line)+'</tr>')
    html.append('</table></div>')
def timing(items,units):
    lines=[]
    for label,data,key in items:
        a,b,w,n=compare(data,key)
        print(label,f'{a:.4f} to {b:.4f}, {a/b:.2f}x, {w}/{n}')
        lines.append([label,f'{a:.3f}',f'{b:.3f}',f'<b>{a/b:.2f}×</b>',f'{w} / {n}'])
    table(['Workload','Without ('+units+')','With ('+units+')','Ratio','Faster pairs'],lines)
html.append('<h2>Time per setter call</h2><p>The initial call is timed once per fresh app process. Subsequent calls are the median of per-run averages over 120 root recompositions. The last row reuses the earlier activity unchanged. Faster pairs count trials where the annotated build took less time.</p>')
timing(measures,'µs')
html.append('<p>Setter timing includes clock overhead. The initialized workload uses singleton AsyncImage. The uninitialized workload supplies an explicit loader to the list, leaving the factory pending.</p>')
html.append('<h2>LazyColumn scrolling</h2>')
lines=[]
for mode,title in labels.items():
    data=group(mode)
    ui=compare(data,'ui_ms')
    total=compare(data,'total_ms')
    late=[sum(int(r['late']) for r in data if r['variant']==v) for v in ('before','after')]
    lines.append([title,str(data[0]['setups']),f'{ui[0]:.3f} → {ui[1]:.3f}',f'{total[0]:.3f} → {total[1]:.3f}',f'{late[0]} → {late[1]}'])
table(['Without → with','Calls / run','UI P50 ms','Total P50 ms','Late frames'],lines)
matched=sum(int(r['matched']) for r in runs)
html.append(f'<p>Pixel 10 emulator · 60 Hz · {matched:,} of 5,760 frames matched in the expanded scroll test. UI includes input, animation, layout and draw. Total is Android FrameMetrics total duration. Late frames count missed deadlines across six runs per build. Only the first row leaves the app root independent of the scroll offset.</p>')
html.append('<h2>Repeated calls in a tight loop</h2><p>Each block makes 1,000 calls to the actual setter per frame after singleton initialization. Timings are per call, with one timer pair per block. This measures throughput under deliberate repetition.</p>')
timing([('Same factory',batches,'stable_ns'),('Alternating factories',batches,'changing_ns')],'ns')
html.append('<h2>Individual trials</h2>')
for mode,title in list(labels.items())+[('replay','Original activity')]:
    html.append('<details><summary>'+title+'</summary>')
    data=original if mode=='replay' else group(mode)
    def fmt(r,key):
        return f'{float(r[key]):.3f}' if key in r else '—'
    table(['Trial','Annotation','First µs','Mean µs','P50 µs','Clock ns','UI ms','Total ms','Late'],[[r['rep'],'With' if r['variant']=='after' else 'Without',fmt(r,'first_us'),fmt(r,'factory_us' if mode=='replay' else 'setter_us') if mode!='plain' else '—',fmt(r,'setter_p50_us') if mode!='plain' else '—',fmt(r,'clock_ns') if mode!='plain' else '—',fmt(r,'ui_ms'),fmt(r,'total_ms'),r['late']] for r in sorted(data,key=lambda r:(r['rep'],r['variant']=='after'))])
    html.append('</details>')
html.append('<details><summary>Batch results</summary>')
table(['Trial','Annotation','Stable ns','Alternating ns'],[[r['rep'],'With' if r['variant']=='after' else 'Without',fmt(r,'stable_ns'),fmt(r,'changing_ns')] for r in sorted(batches,key=lambda r:(r['rep'],r['variant']=='after'))])
html.append('</details><p>Measurements use cached thumbnails, a fixed scroll distance and precompiled release apps. Results are specific to this emulator. The data archive includes the activity sources, compiler output, sampling scripts and raw timings.</p></html>')
base='Singleton-factory-benchmark'
(out/(base+'.html')).write_text(''.join(html))
with zipfile.ZipFile(out/(base+'.zip'),'w',compression=zipfile.ZIP_DEFLATED) as z:
    for p in ['README.md','annotated.patch','inspect.sh','report.py','batches.csv','replay/repeat.sh']:z.write(p)
    for sub in [Path('.'),Path('replay')]:
        for f in ['variants.py','build.sh','collect.py','setter.kt','analyze.py','run.py','runs.csv','summary.csv','hashes.json']:z.write(sub/f)
        for name in ['scrolltest','results','reports']:
            for p in (sub/name).rglob('*'):
                if p.is_file():z.write(p)
    z.write(out/(base+'.html'),'report.html')
