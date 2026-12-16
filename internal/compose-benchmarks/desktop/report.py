import csv,json,statistics as st
from pathlib import Path
from html import escape
from statistics import median as med
def load(path):
    with open(path) as f:
        return list(csv.DictReader(f))
def plain(x):
    try:return float(x)
    except ValueError:return x
def data(path):
    return [{k:plain(v) for k,v in r.items() if k!='pixels'} for r in load(path)]
def pct(x):return f'{x:+.1f}%'.replace('-','−')
def us(x):return f'{x:,.1f}'
def cell(x):return f'<td>{x}</td>'
def table(head,rows):
    return '<div class="scroll"><table><thead><tr>'+''.join(f'<th>{t}</th>' for t in head)+'</tr></thead><tbody>'+''.join('<tr>'+''.join(cell(v) for v in r)+'</tr>' for r in rows)+'</tbody></table></div>'
summary=data('summary.csv')
pairs=data('pairs.csv')
iters=data('iterations.csv')
runs=data('runs.csv')
labels=dict(grid='Animated grid',plain='Ordinary scroll',offset='Fade · both inputs',placeholder='Fade · placeholder',callback='Fade · callback',bare='Fade · neither',painter='Fade · painter',sub='Fade · subcomposition',defer='Grid · drawBehind')
assert [r['scenario'] for r in summary]==list(labels)
frames=int(sum(r['frames'] for r in runs))
def title(r):return labels[r['scenario']]
def mark(x):
    return '<b class="'+('pos' if x>0 else 'neg')+'">'+pct(x)+'</b>'
page=['''<!doctype html><html lang="en"><meta charset="utf-8">
<meta name="viewport" content="width=device-width,initial-scale=1"><title>Coil | Compose Desktop benchmark</title>
<style>
*{box-sizing:border-box}body{margin:0;color:#142f40;background:#f0f5f6;font:15px/1.55 system-ui,sans-serif;font-variant-numeric:tabular-nums}main{max-width:1150px;margin:auto;padding:36px 22px 64px}header,section{margin:18px 0;padding:24px;background:white;border:1px solid #d7e3e7;border-radius:15px}h1{font-size:clamp(28px,4vw,44px);letter-spacing:-.04em;line-height:1.12;margin:10px 0 18px}h2{font-size:21px;letter-spacing:-.02em;margin:0 0 10px}h3{font-size:15px;margin:16px 0 6px}p{max-width:99ch;margin:8px 0 14px;color:#4a6270;font-size:14px}
header{background:#123348;color:#fff;padding:30px}header p{color:#d7e8ed;margin-bottom:0}.cap{letter-spacing:.11em;font-size:12px;font-weight:700;color:#6bded3}small{font-size:12px;color:#526c79}table{border-collapse:collapse;white-space:nowrap;min-width:100%;font-size:14px}.scroll{overflow:auto}td,th{text-align:right;padding:9px 10px;border-bottom:1px solid #e7eef0}th{font-size:12px;color:#536c79}td:first-child,th:first-child{text-align:left;padding-left:1px}td:last-child,th:last-child{padding-right:1px}tr:last-child td{border:0}tbody tr:hover{background:#f6fafb}.neg{color:#027568}.pos{color:#ab500b}nav{display:flex;gap:7px;flex-wrap:wrap;margin:14px 0}button{cursor:pointer;background:#fff;color:#214457;border:1px solid #c5d6db;border-radius:8px;padding:6px 10px;font:inherit;font-size:13px}button[aria-pressed=true]{background:#123348;color:#fff;border-color:#123348}.track{display:flex;align-items:center;position:relative;width:100%;height:18px;background:#f6f9fa;min-width:200px}.track:before{content:"";width:1px;position:absolute;left:50%;height:21px;background:#899ca7}.track i{position:absolute;height:11px}.key{display:flex;justify-content:space-between;gap:16px;font-size:12px}.note{background:#eef7f5;border-radius:8px;padding:12px 15px;margin-top:14px;font-size:14px}details summary{cursor:pointer;font-weight:600}code{font-size:.94em} @media(max-width:650px){main{padding:10px}header,section{padding:16px 14px}td,th{padding:8px 7px}}
</style><body><main><header><div class="cap">COIL &nbsp; / &nbsp; DESKTOP JVM &nbsp; / &nbsp; JMH 1.37</div>
<h1>Compose rendering on Apple silicon</h1>''',
f'<p>Apple M3 Max · OpenJDK 21 · Compose Desktop 1.13.0 · Skia CPU raster<br>144 fresh JVM forks · 1,152 measurement iterations · {frames:,} measured frames</p></header>']
if Path('conclusions.html').exists():page.append(Path('conclusions.html').read_text())
page+=['''<section><h2>Frame cost by workload</h2>
<p>Times are the median JMH averages across eight forks of each build. Paired change compares the versions within each run before taking the median. Negative values mean less time or less allocation. Wins count pairs with lower frame time. The last row tests an alternative progress bar on both builds.</p>''',
table(['Workload','Main µs','Changes µs','Paired Δ','Wins','Main B/frame','Changes B/frame','Heap Δ'],[[title(r),us(r['mainUs']),us(r['changedUs']),mark(r['pairedMedianPct']),f"{int(r['faster'])}/8",f"{r['mainBytes']:,.0f}",f"{r['changedBytes']:,.0f}",mark(r['bytesPct'])] for r in summary]),
'''<p>Ordinary scroll uses AsyncImage with a placeholder and success callback. The fade variants read scroll position in composition to change the label opacity. Both inputs means a placeholder and success callback. Each list scrolls down and back. Each grid animates the bars of 60 stationary thumbnails.</p></section>
<section><h2>Inspect the eight pairs</h2>
<p>Each pair used adjacent, separate JVMs. Choose a workload and a metric. Bars extend from zero. The scale adjusts to the selected metric.</p><nav id="cases"></nav><nav id="metrics"></nav>
<div class="scroll" id="detail"></div><div id="info" class="note" aria-live="polite"></div></section>''']
page+=['''<section><h2>Does the gain depend on order or warmup?</h2>
<p>The first two columns split the median paired effect by starting build. The next two use only the first or last four timed iterations per fork. The final columns use geometric means and approximate 95% t intervals on paired log ratios. Those intervals are descriptive, assume independent pairs and have no correction for testing several workloads.</p>''',
table(['Workload','Main first','Changes first','First 4','Last 4','Geo. mean','95% interval'],[[title(r),*[pct(r[k]) for k in ['mainFirstPct','changedFirstPct','firstHalfPct','lastHalfPct','pairedGeoPct']],pct(r['low95'])+' to '+pct(r['high95'])] for r in summary]),'</section>']
cross=data('cross-summary.csv')
assert len(cross)==9
page+=['''<section><h2>Check with faster switching between builds</h2>
<p>Several adjacent JMH forks slowed sharply in rounds 3 and 4. All remain in the main results. A separate harness switched JVMs every 80 frames and measured both elapsed and rendering-thread CPU time. A second JVM waited while the first rendered. Negative values favor the changes.</p>
<p>Each change is the median of four round medians from 24 paired cycles each. The range covers all four round medians. This secondary test uses JVM clocks directly, independent of JMH. The CPU column excludes off-thread work and time the worker spent descheduled.</p>''',table(['Workload','Elapsed Δ','CPU Δ','CPU range','CPU wins','Thread heap Δ'],[[title(r),mark(r['wall_pct']),mark(r['cpu_pct']),pct(r['cpu_low'])+' to '+pct(r['cpu_high']),str(int(r['cpu_wins']))+'/4',pct(r['bytes_pct'])] for r in cross]),'</section>']
page+=['''<section><h2>What work did Compose skip?</h2><p>Median counter values per 80 rendered frames, main → changes. Draws count executions of the thumbnail drawing modifier. Skia can still rasterize a cached display list. The recorded pixels matched for all four sampled frames in each pair. No measured image load missed the cache.</p>''']
def counters(r,k):
    p=[q for q in pairs if q['scenario']==r['scenario']]
    a,b=[med(t[v+'_'+k+'Per80'] for t in p) for v in ['main','changed']]
    return f'{a:,.0f} → {b:,.0f}'
page+=[table(['Workload','Thumbnail draws','Row or cell calls','Cache hits','Success slots'],[[title(r),*[counters(r,k) for k in ('draws','rows','cacheHits','slots')]] for r in summary]),'</section>']
page+=['''<section><h2>Scope and controls</h2>
<p>Coil main <code>40c817f98</code> vs the five production files from <code>bc6878ede</code>. The application and dependencies were byte-identical. Only the coil-compose and coil-compose-core JARs changed. JMH used one worker per fork, a fixed 1536 MiB heap, G1, six 500 ms warmups and eight 400 ms measurements. Each invocation rendered 80 frames. Heap allocation comes from JMH’s GC profiler and excludes native Skia memory.</p>
<p>ImageComposeScene renders into a 412 × 924 offscreen surface at density 1. The timed work includes state updates, composition, layout, drawing, rasterization, frame snapshots and position checks. The frame clock advances by a simulated 16.67 ms per update with no sleep. Display presentation, GPU performance, network loads and decoding are outside this test. Timing differences cannot be converted into screen FPS. Host load and compilation can affect results. All forks were retained.</p></section></main>''']
page+=['<script>const labels='+json.dumps(labels)+',pairs='+json.dumps(pairs)+';','''
const metrics={us:'Time · µs/frame',bytes:'Heap · B/frame',last4:'Last 4 · µs/frame',medianUs:'Median iteration · µs/frame'};
let scenario='grid',metric='us';
const get=id=>document.getElementById(id);
function buttons(id,options,select){
 for(const [k,t] of Object.entries(options)){
 const b=document.createElement('button'); b.textContent=t; b.value=k;
 b.onclick=()=>{select(k);view()};get(id).append(b)
 }}
buttons('cases',labels,k=>scenario=k);buttons('metrics',metrics,k=>metric=k);
function view(){
 for(const [id,x] of [['cases',scenario],['metrics',metric]])for(const b of get(id).children)b.setAttribute('aria-pressed',x===b.value);
 const rows=pairs.filter(p=>p.scenario===scenario),pct=p=>p['delta_'+metric],max=Math.max(1,...rows.map(p=>Math.abs(pct(p))));
 const num=x=>x.toLocaleString('en-US',{minimumFractionDigits:1,maximumFractionDigits:1}),f=x=>(x>0?'+':'')+x.toFixed(1)+'%';
 get('detail').innerHTML='<table><thead><tr><th>Pair</th><th>First build</th><th>Main</th><th>Changes</th><th><div class="key"><span>Lower</span><span>0</span><span>Higher</span></div></th><th>Change</th></tr></thead><tbody>'+rows.map(p=>{
 const d=pct(p),w=Math.abs(d)*50/max;
 return '<tr><td>'+p.pair+'</td><td>'+p.first+'</td><td>'+num(p['main_'+metric])+'</td><td>'+num(p['changed_'+metric])+'</td><td><div class="track"><i style="left:'+(d<0?50-w:50)+'%;width:'+w+'%;background:'+(d<0?'#078173':'#cb6e29')+'"></i></div></td><td>'+f(d)+'</td></tr>'
 }).join('')+'</tbody></table>';
 const v=rows.map(pct).sort((a,b)=>a-b);
 get('info').textContent=labels[scenario]+' · '+metrics[metric]+' · '+v.filter(x=>x<0).length+' of 8 lower · Median '+f((v[3]+v[4])/2)+' · Range '+f(v[0])+' to '+f(v[7])
}
view();
</script></body></html>''']
Path('report.html').write_text(''.join(page))
