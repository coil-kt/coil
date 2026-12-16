from analyze import *
import zipfile,shutil
from html import escape
out=Path(sys.argv[1])
preview='--preview' in sys.argv
out.mkdir(exist_ok=True)
runs=collect()
pairs,summary=analyze(runs)
q=len(runs)//16
if not preview:
    assert q==12 and len(pairs)==96 and len(runs)==192
    assert all(sum(t['version']==v and t['first']==v for t in runs)==48 for v in versions)
    assert all(r['match']>0 for r in runs)
names={'plain':'Ordinary list','bare':'Offset · no extras','placeholder':'Offset · placeholder','callback':'Offset · callback','offset':'Offset · both','grid':'Animated grid','painter':'Offset · painter','sub':'Offset · subcompose'}
def pop(m,k):
    return next(t for t in summary if t['mode']==m and t['metric']==k)
def total(v,k):return sum(r[k] for r in runs if r['version']==v)
def n(x):
    if x==None:return '—'
    return f'{x:,.0f}' if x==int(x) else f'{x:,.1f}'
def pc(x):
    if x is None:return '—'
    return f'{x:+.1f}%'.replace('-','−') if abs(x)>=.05 else '0.0%'
def value(m,k,div=1,d=1):
    u=pop(m,k)
    return f"{u['main']/div:,.{d}f} → {u['combined']/div:,.{d}f}"
def count(m,k):return value(m,k,1,0)
def table(h,r):
    head=''.join(f'<th>{t}</th>' for t in h)
    rows=''.join('<tr>'+''.join(f'<td>{v}</td>' for v in row)+'</tr>' for row in r)
    return f'<div class="scroll"><table><thead><tr>{head}</tr></thead><tbody>{rows}</tbody></table></div>'
def tabular(k):
    rows=[]
    for m,t in names.items():
        a=pop(m,k)
        b=pop(m,'aligned')
        if k=='ui':
            rows.append([t,pc(a['mainFirst']),pc(a['combinedFirst']),pc(b['delta']),pc(a['full']),a['fullN']])
        else:
            rows.append([t,count(m,'rows'),count(m,'hits') if m!='grid' else '0 → 0',count(m,'draws'),value(m,'draw'),pc(pop(m,'draw')['delta'])])
    return table(['Workload','Main first','Changes first','Aligned steps','Strict subset','Pairs kept'] if k=='ui' else ['Workload','Row calls','Cache hits','Draws','Draw phase · µs','Change'],rows)
def card(m,measure,label):
    r=pop(m,measure)
    return f"""<article><h3>{label}</h3><div class="big">{pc(r['delta'])}</div><div>{value(m,measure)} µs</div><small>Lower in {r['lower']} of {q} pairs</small></article>"""
cards=card('plain','ui','Ordinary list · UI')+card('offset','ui','Offset with both · UI')+card('grid','ui','Animated grid · UI')
matched=sum(t['match'] for t in runs)
s=['''<!doctype html><html lang="en"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width, initial-scale=1"><title>Coil | Compose on Android</title><style>
:root{--bg:#f5f7fa;--ink:#172e44;--muted:#52687c;--line:#dbe2e8;--accent:#00735d;--orange:#b25524}
*{box-sizing:border-box}body{margin:0;background:var(--bg);color:var(--ink);font:16px/1.55 -apple-system,BlinkMacSystemFont,Arial,sans-serif;font-variant-numeric:tabular-nums}main{max-width:1120px;margin:auto;padding:32px 20px 65px}h1{font-size:clamp(28px,4vw,42px);line-height:1.12;letter-spacing:-.04em;margin:10px 0}
p{font-size:14px;max-width:95ch;color:var(--muted);margin:9px 0 15px}h2{font-size:21px;line-height:1.24;margin:0 0 8px}h3{margin:0;font-size:15px}small{color:var(--muted);font-size:13px}.tag{font-weight:720;letter-spacing:.095em;font-size:12px;color:var(--accent)}
section,article{background:white;border:1px solid var(--line);padding:22px 24px;border-radius:16px;margin:18px 0}article{margin:0;padding:18px 21px}.big{font-weight:690;font-size:34px;letter-spacing:-.035em;margin:6px 0 0}
.tiles{display:grid;grid-template-columns:1fr 1fr 1fr;gap:12px}.scroll{overflow:auto}table{border-collapse:collapse;width:100%;font-size:14px;white-space:nowrap}td,th{text-align:right;padding:9px 10px;border-bottom:1px solid #e8edf1}th{color:var(--muted);font-size:12px;font-weight:620}tr:last-child td{border-bottom:0}th:first-child,td:first-child{text-align:left;padding-left:1px}summary{cursor:pointer;font-weight:550}details{padding:9px 0}
nav{display:flex;gap:6px;flex-wrap:wrap;margin:15px 0}button{cursor:pointer;border:1px solid var(--line);border-radius:8px;font:inherit;font-size:13px;background:white;color:var(--ink);padding:7px 10px}button[aria-pressed=true]{color:white;background:var(--ink)}button:focus-visible{outline:3px solid #289f8f}
.chart{min-width:805px}.line{display:grid;grid-template-columns:180px 1fr 80px 169px 65px;align-items:center;font-size:14px;gap:10px;border-bottom:1px solid #eef2f4;min-height:44px;text-align:right}.line>div:first-child{text-align:left;font-weight:540}.line:first-child{font-size:12px;color:var(--muted)}.plot{position:relative;height:26px;background:#f6f8fa;border-radius:4px}.plot i,.plot b,.plot em{position:absolute;display:block}.plot i{top:0;height:100%;background:#94a3b1;width:1px}.plot b{height:4px;top:11px;border-radius:2px}.plot em{top:7px;margin-left:-6px;width:12px;height:12px;border:1px solid white;border-radius:50%}.axis{display:flex;justify-content:space-between}
@media(max-width:720px){main{padding:20px 12px}section{padding:18px 15px}.tiles{grid-template-columns:1fr}article{display:grid;grid-template-columns:1fr auto;align-items:center;gap:3px}.big{font-size:25px;grid-row:1 / 3;grid-column:2}.tiles small{grid-column:1 / -1}}
</style></head><body><main><div class="tag">COIL &nbsp; / &nbsp; COMPOSE &nbsp; / &nbsp; ANDROID API 37</div>
<h1>How often does the image need to draw?</h1>
<p>Five production files from <code>bc6878ede</code> on top of <code>main</code> at <code>40c817f98</code>. The cards show paired changes in median UI time per frame. Every comparison reads main → changes.</p>''',f'<div class="tiles">{cards}</div>',
'''<section><h2>Frame timing across workloads</h2><p>Each dot marks the median percentage change across pairs. A line shows the middle range from the third to the tenth ordered change, a nominal 96% confidence interval for the median under independent sampling. Negative values mean less time. The last column counts pairs with lower times. Hover over the interval to see its endpoints.</p>
<nav id="buttons" aria-label="Timing metric"></nav><div class="scroll"><div id="panel" class="chart"></div></div>
<p>Times are medians across runs. The paired change can differ from the ratio of the two displayed times. The graph rescales with the metric. Tail timings use the 95th percentile within each run.</p></section>
<section><h2>Work performed in 80 updates</h2><p>Counts are per-run medians. The draw phase covers the whole window. A thumbnail draw counts a Compose draw modifier invocation. Each grid run starts with 60 images already visible, so zero further thumbnail draws means those image layers were reused.</p>''',tabular('draw'),'</section>']
if Path("insights.html").exists():s.insert(2,Path("insights.html").read_text())
s+=['''<section><h2>Does the result depend on order?</h2><p>UI time change split by starting build. Aligned steps retain only timestamps with an Android frame for the same motion step in both apps, excluding the first step. The strict subset retains pairs with all 79 subsequent frames and identical row and cache hit counts.</p>''',tabular('ui'),'</section>']
s+=['<section><h2>Frame delivery</h2>',table(['Build','Matched frames','Missed deadlines','After first step','Gaps over 25 ms','Dropped reports'],[[v,n(total(v,'match')),total(v,'deadline_miss'),total(v,'late_after_first'),total(v,'long_gap'),total(v,'dropped')] for v in versions]),f"""<p>{matched:,} of {len(runs)*80:,} scheduled updates matched the Android window by exact vsync timestamp. A late frame reached the deadline reported by Android. Window latency can span more than one refresh. A gap is a delay between adjacent Compose frame callbacks within a workload. Unmatched updates contribute to gap counts and draw counts only.</p></section>"""]
diagnostics=[]
for i in range(1,q+1):
    def both(k):
        return ' → '.join(n(sum(r[k] for r in runs if r['pair']==i and r['version']==v)) for v in versions)
    diagnostics.append([i,both('match'),both('long_gap'),both('deadline_miss'),both('repeated_stamp')])
s.append('<section><details><summary>Frame matching and host noise by pair</summary><p>Each build has 640 planned steps per launch. When two motion steps shared a timestamp we counted that frame once. The long gaps in pair 4 make pooled deadline counts particularly sensitive to this run.</p>'+table(['Pair','Matches','Gaps over 25 ms','Late frames','Repeated timestamps'],diagnostics)+'</details></section>')
if Path('macro-table.html').exists():s.append(Path('macro-table.html').read_text())
s.append('<section><h2>Paired runs</h2><p>UI medians in microseconds, total window duration in milliseconds. Position indicates where each workload appeared in the sequence of eight.</p>')
for m,title in names.items():
    rows=[[r['pair'],r['first'],r['order'],f"{r['uiA']:.1f} → {r['uiB']:.1f}",pc(r['uiChange']),f"{r['totalA']/1000:.2f} → {r['totalB']/1000:.2f}",f"{r['drawsA']} → {r['drawsB']}"] for r in pairs if r['mode']==m]
    s.append(f'<details><summary>{title}</summary>'+table(['Pair','First','Position','UI · µs','Change','Total · ms','Draws'],rows)+'</details>')
s.append('''</section><section><h2>What changed on screen</h2>
<p>The ordinary LazyColumn shows a thumbnail and text. Offset cases read the first visible index and scroll offset during item composition to fade the label. The image stays the same. The first five cases use AsyncImage. Both means one stable placeholder and one stable success callback. Painter uses rememberAsyncImagePainter with Image. Subcompose uses SubcomposeAsyncImage with a success slot. The grid updates 60 progress indicators with separate image layers. It deliberately stresses frequent recomposition.</p>
<p>Pixel 10 AOSP emulator on Apple M3 Max, 60 Hz, 4 virtual cores, 4 GiB RAM, host graphics. Both R8 releases were fully compiled. Each launch preloaded 112 bitmaps. Each workload warmed up for 40 steps. Scrolling moved 24 dp per tick for 40 steps down and 40 back. Grid steps changed the opacity of the progress indicators. Each pair used the same workload order. Each four-pair block started with main, changes, changes, then main. Timing noise on a shared host and adjacent trials can affect the nominal intervals. No interval is adjusted for multiple comparisons.</p>
<p>UI time sums Android input, animation, layout and draw. Total uses Android TOTAL_DURATION. Results exclude downloading, decoding and startup. These tests measure warm image reuse on an emulator. They do not establish a physical device frame rate.</p></section>''')
chartkeys=['ui','ui95','uimean','draw','total','total95']
s.append('<script>const data='+json.dumps([[dict(r,title=names[r['mode']]) for r in summary if r['metric']==k] for k in chartkeys])+''';
const controls=document.querySelector('#buttons'),target=document.querySelector('#panel');
const names=['UI median','UI P95','UI mean','Draw median','Total median','Total P95'];
const pct=x=>x===null?'pending':(x>0?'+':'')+x.toFixed(1)+'%';
function show(i){
 Array.from(controls.children).forEach((b,j)=>b.setAttribute('aria-pressed',i===j));
 const r=data[i],unit=i>3?'ms':'µs',fmt=x=>(i>3?(x/1000).toFixed(2):x.toFixed(1));
 const extent=Math.max(1,Math.ceil(Math.max(...r.flatMap(t=>[Math.abs(t.lo),Math.abs(t.delta),Math.abs(t.hi)]))));
 const pos=v=>50+v*48/extent;
 target.innerHTML='<div class="line"><div>Workload</div><div class="axis"><span>−'+extent+'%</span><span>0</span><span>+'+extent+'%</span></div><span>Change</span><span>Main → changes · '+unit+'</span><span>Lower</span></div>'+r.map(t=>{
 let color=t.hi<0?'#00735d':t.lo>0?'#b25524':'#637b93';
 return '<div class="line"><div>'+t.title+'</div><div class="plot" title="'+pct(t.lo)+' to '+pct(t.hi)+'"><i style="left:50%"></i><b style="left:'+pos(t.lo)+'%;width:'+(pos(t.hi)-pos(t.lo))+'%;background:'+color+'"></b><em style="left:'+pos(t.delta)+'%;background:'+color+'"></em></div><strong>'+pct(t.delta)+'</strong><div>'+fmt(t.main)+' → '+fmt(t.combined)+'</div><span>'+t.lower+'/'+t.pairs+'</span></div>';
 }).join('');
}
names.forEach((name,i)=>{let b=document.createElement('button');b.textContent=name;b.onclick=()=>show(i);controls.append(b)});
show(0);
</script></main></body></html>''')
(out/'Coil-Compose-paired.html').write_text(''.join(s))
