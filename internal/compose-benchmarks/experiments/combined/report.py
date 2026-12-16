from pathlib import Path
import sys,csv,json,statistics as st,zipfile,shutil
from html import escape
from statistics import median
out=Path(sys.argv[1])
demo='--preview' in sys.argv
def read(n):
    with open(n+'.csv') as f:return [{k:(v if k in ('scenario','version','first') else (float(v) if v else None)) for k,v in row.items()} for row in csv.DictReader(f)]
runs=read('runs')
summary=read('summary')
pairs=read('paired')
modes={'plain':'AsyncImage · ordinary','offset':'AsyncImage · offset reads','painter':'rememberAsyncImagePainter','sub':'SubcomposeAsyncImage'}
def get(mode,v):return next(r for r in summary if r['scenario']==mode and r['version']==v)
def samples(mode):return [p for p in pairs if p['scenario']==mode]
def comp(mode):return get(mode,'main'),get(mode,'combined')
def change(a,b):return 100*(b-a)/a
def wins(mode,k):return sum(r['combined_'+k]<r['main_'+k] for r in samples(mode))
def number(n):return f'{int(n):,}' if n==int(n) else f'{n:,.1f}'
def pct(x):return f'{x:+.1f}%' if abs(x)>=.05 else '0.0%'
if not demo:
    assert len(runs)==40 and len(pairs)==20
    assert all(len(samples(m))==(6 if m in ('plain','offset') else 4) for m in modes)
    assert all(r['factories']==1 and r['misses']==0 for r in runs)
modes={m:t for m,t in modes.items() if samples(m)}
matched=sum(r['match'] for r in runs)
steps=len(runs)*300
parts=['''<!doctype html><html lang="en"><head><meta charset="UTF-8"><meta name="viewport" content="width=device-width,initial-scale=1">
<title>Coil · LazyColumn scrolling against main</title><style>''',Path('style.css').read_text(),'''</style></head><body><main>
<header><small>COIL &nbsp; / &nbsp; ANDROID 37 &nbsp; / &nbsp; R8 RELEASE</small><h1>LazyColumn scrolling against main</h1>
<p>All five Compose source changes together, compared with <code>main</code> at <code>40c817f98</code>. Each pair ran the same list in both apps. We alternated the starting build.</p></header>''']
def table(headers, rows):
    parts.append('<div class="overflow"><table><thead><tr>'+''.join('<th>'+x+'</th>' for x in headers)+'</tr></thead><tbody>')
    for r in rows:parts.append('<tr>'+''.join('<td>'+str(v)+'</td>' for v in r)+'</tr>')
    parts.append('</tbody></table></div>')
def pair(a,b,k,digits=3):
    f=lambda x:number(x) if digits==0 else f'{x:.{digits}f}'
    return f'{f(a[k])} → <b class="new">{f(b[k])}</b>'
if 'offset' in modes:
    x,y=comp('offset')
    parts.append(f"""<div class="callout"><b>When rows read the scroll offset</b><br>Median thumbnail draws fell from {number(x['draws'])} to {number(y['draws'])} per run. Median UI time per frame changed from {x['ui_p50_ms']:.3f} to {y['ui_p50_ms']:.3f} ms. Ordinary rows recorded a median of {number(comp('plain')[0]['draws'])} draws on main and {number(comp('plain')[1]['draws'])} with the changes.</div>""")
parts.append('''<section><h2>Compare per-frame work</h2><p>Choose a metric. Each card shows the median across runs for the selected measurement. Image draws count thumbnail draws over a full run. Lower is better. Bar lengths use one scale across all four workloads.</p><nav id="buttons" aria-label="Choose a metric"></nav><div class="grid" id="cards"></div>
<noscript>See the tables below for the measurements.</noscript></section>
<section><h2>UI thread and end-to-end timing</h2>
<p>Values show main → combined, in milliseconds. UI time adds input, animation, layout and draw. Total measures end-to-end frame duration. Several frames can be in flight at once.</p>''')
metricKeys=['ui_p50_ms','ui_p95_ms','ui_mean_ms','total_p50_ms','total_p95_ms','draw_p50_ms','draws']
metrics=['UI median','UI P95','UI mean','Total median','Total P95','Draw median','Image draws']
cards=[]
rows=[]
for m,t in modes.items():
    a,b=comp(m)
    rows.append([t,pair(a,b,'ui_p50_ms'),pct(change(a['ui_p50_ms'],b['ui_p50_ms'])),pair(a,b,'ui_p95_ms'),pair(a,b,'total_p50_ms'),pair(a,b,'total_p95_ms')])
    cards.append(dict(title=t,count=len(samples(m)),metrics=[dict(a=a[k],b=b[k],delta=pct(change(a[k],b[k])),wins=wins(m,k)) for k in metricKeys]))
table(['Workload','UI median','UI change','UI P95','Total median','Total P95'],rows)
parts.append('''<h2>Work and missed frames</h2><p>Row executions, draws and memory cache hits are medians per run. Late frames and long intervals are summed across all runs. A long interval is more than 25 ms between consecutive scroll steps on the 60 Hz emulator.</p>''')
rows=[]
for m,t in modes.items():
    a,b=comp(m)
    rows.append([t]+[pair(a,b,k,0) for k in ['rows','draws','hits','missed_deadlines','intervals_over_25ms']])
table(['Workload','Rows','Image draws','Cache hits','Late frames','Long intervals'],rows)
parts.append(f"""<p>{number(matched)} of {number(steps)} motion steps matched an Android frame by exact timestamp. A late frame reached or exceeded its Android deadline. Excluding the first step of each run, main missed {number(sum(r['misses_after_first_step'] for r in runs if r['version']=='main'))} deadlines and the combined build missed {number(sum(r['misses_after_first_step'] for r in runs if r['version']=='combined'))}. Draw counts come from a thumbnail draw modifier, independent of image requests.</p></section>""")
parts.append('''<section><h2>How consistent are the results?</h2><p>One pair is one run per build. The UI change for each pair uses that pair’s main run as its baseline. The summary above compares medians across runs. Small differences on this emulator can reflect timing noise.</p>''')
for m,t in modes.items():
    s=samples(m)
    parts.append(f'<details><summary>{t} · {wins(m,"ui_p50_ms")} of {len(s)} pairs had lower median UI time</summary>')
    rows=[]
    for i,p in enumerate(s,1):
        r=[p['main_ui_p50_ms'],p['combined_ui_p50_ms']]
        rows.append([i,p['first'],f'{r[0]:.3f}',f'{r[1]:.3f}',pct(change(*r)),f"{p['main_total_p50_ms']:.3f} → {p['combined_total_p50_ms']:.3f}",number(p['main_draws'])+' → '+number(p['combined_draws'])])
    table(['Pair','First build','Main UI ms','Combined UI ms','UI change','Total ms','Draws'],rows)
    parts.append('</details>')
parts.append("""<h2>Check with equal row counts</h2><p>These additional results keep pairs where both runs matched all 300 Android frames and executed the same number of row bodies. The main comparison above includes all accepted runs. Changes compare the medians across the retained runs.</p>""")
rows=[]
for m,t in modes.items():
    kept=[p for p in samples(m) if p['main_rows']==p['combined_rows'] and all(r['match']==300 for r in runs if r['scenario']==m and r['pair']==p['pair'])]
    if not kept:continue
    def compare_metric(key):
        return pct(change(*(median(p[v+'_'+key] for p in kept) for v in ('main','combined'))))
    rows.append([t,str(len(kept))+' of '+str(len(samples(m)))]+[compare_metric(k) for k in ['ui_p50_ms','draw_p50_ms','total_p50_ms','draws']])
table(['Workload','Pairs','UI median','Draw median','Total median','Image draws'], rows)
parts.append('''</section><section><h2>What the app did</h2>
<p>Each launch displayed 128 keyed rows with a 64 dp thumbnail, an 80 dp row height and a text label. After warming up for 100 steps, the app scrolled 45 rows down and back at 24 dp per display tick. Each measured run had 300 steps. Scroll speed was fixed so less work per frame would leave more time for other UI work.</p><br>
<p>Ordinary AsyncImage rows did not read the scroll position. All other workloads faded the text near the top by reading the offset during row composition. Image inputs stayed stable. AsyncImage and the painter used a placeholder and callbacks. SubcomposeAsyncImage had an inline success slot. Each workload used the singleton loader and images from a warm memory cache.</p><br>
<p>Pixel 10 AOSP emulator, 60 Hz, API 37, ARM64, 420 dpi. Both release builds used R8 and full on-device compilation. The test excludes touch handling, flings, network and decode. Both builds used the cached Roborazzi 1.81.0 screenshot test plugin. Runtime dependency versions matched main. Timings apply to this workload on an emulator.</p></section>''')
parts.append('<script>const cards='+json.dumps(cards)+',metrics='+json.dumps(metrics)+';')
parts.append("""
const buttons=document.querySelector('#buttons'),target=document.querySelector('#cards');
metrics.forEach((name,index)=>{const b=document.createElement('button');b.textContent=name;b.onclick=()=>show(index);buttons.append(b)});
function show(index){
 Array.from(buttons.children).forEach((b,i)=>b.setAttribute('aria-pressed',i===index));
 const limit=Math.max(...cards.flatMap(c=>[c.metrics[index].a,c.metrics[index].b]));
 const format=v=>index===6?v.toLocaleString('en-US'):v.toFixed(3)+' ms';
 target.innerHTML=cards.map(c=>{
   const r=c.metrics[index];
   const row=(title,v,kind)=>'<div class="row"><span>'+title+'</span><div class="track"><div class="bar '+kind+'" style="width:'+100*v/limit+'%"></div></div><b>'+format(v)+'</b></div>';
   return '<div class="card"><h3>'+c.title+'</h3><div class="caption">'+metrics[index]+' · '+c.count+' pairs</div>'+row('Main',r.a,'')+row('Combined',r.b,'combined')+'<div class="cardsub"><b>'+r.delta+'</b> · Combined lower in '+r.wins+' of '+c.count+' pairs</div></div>';
 }).join('');
}
show(0);
</script></main></body></html>""")
name='LazyColumn-main-vs-combined'
(out/(name+'.html')).write_text(''.join(parts))
if not demo:
    shutil.copyfile('runs.csv',out/(name+'-runs.csv'))
    with zipfile.ZipFile(out/(name+'.zip'),'w',compression=zipfile.ZIP_DEFLATED) as z:
        for f in ['README.md','build.sh','setup.py','combined.patch','run.py','analyze.py','report.py','style.css','hashes.json','summary.csv','paired.csv','runs.csv','run.log']:
            z.write(f)
        for dirname in ['scrolltest','results']:
            for f in Path(dirname).rglob('*'):
                if f.is_file():z.write(f)
        z.write(out/(name+'.html'),'report.html')
