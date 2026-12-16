from perfstats import *
from html import escape
out=Path(sys.argv[1])
out.mkdir(exist_ok=True)
rows=load('per-run.csv')
effects=load('effects.csv')
old=load('original.csv') if Path('original.csv').exists() else []
def table(h,body):
    return '<div class="scroll"><table><thead><tr>'+''.join('<th>'+a+'</th>' for a in h)+'</tr></thead><tbody>'+''.join('<tr>'+''.join('<td>'+str(a)+'</td>' for a in line)+'</tr>' for line in body)+'</tbody></table></div>'
def pct(v):return f'{v:+.1f}%'.replace('-','−')
def ms(x):return f'{float(x)/1000:.3f}'
def values(seq,k):return med(float(t[k]) for t in seq)
def select(stage,v,m):
    return sorted([r for r in rows if (int(r['pair'])<10)==(stage==1) and r['mode']==m and r['build']==v],key=lambda r:int(r['pair']))
def metric(a,b,k):
    if not a or not b:return ['—']*3
    x=values(a,k);y=values(b,k)
    return [ms(x),ms(y),pct(100*(y/x-1)) if x else '—']
labels={'grid':'Stable grid','bare':'No placeholder or callback','one':'Redraw one image','force':'Redraw all images','fresh':'New callback every frame','flat':'No image layer','modulate':'Modulate bar alpha','image':'Compose Image','redraw':'Compose Image · redraw all','pace':'250 µs of added UI work','direct':'Bar color alpha','defer':'Bar alpha read in draw'}
assert len(rows)==161 and len(set((r['pair'],r['build'],r['mode']) for r in rows))==161
a,b=[select(1,v,'grid') for v in ('main','combined')]
oa,ob=[[r for r in old if r['build']==v] for v in ('main','combined')]
page=['''<!doctype html><html lang="en"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1"><title>Coil · Animated grid investigation</title>
<style>
*{box-sizing:border-box}body{font:15px/1.52 -apple-system,BlinkMacSystemFont,Arial,sans-serif;color:#18314a;background:#f4f7fa;margin:0;font-variant-numeric:tabular-nums}main{max-width:1110px;padding:32px 22px 64px;margin:auto}h1,h2,p{margin:0 0 12px}p{color:#4a637a;max-width:98ch;font-size:14px}h1{font-size:clamp(28px,4vw,40px);letter-spacing:-.04em;line-height:1.13}h2{font-size:21px}section{background:white;border-radius:14px;border:1px solid #d6dfe6;margin-top:20px;padding:22px 24px}.tag{color:#077464;font-size:12px;letter-spacing:.09em;font-weight:680;margin-bottom:10px}.scroll{overflow:auto}table{border-collapse:collapse;white-space:nowrap;width:100%;font-size:14px}th,td{text-align:right;padding:9px;border-bottom:1px solid #edf0f2}th{font-size:12px;color:#48637c}th:first-child,td:first-child{text-align:left;padding-left:0}tr:last-child td{border:0}details{padding:12px 0 0}summary{cursor:pointer;font-weight:600}nav{display:flex;gap:6px;flex-wrap:wrap;margin:14px 0}button{background:white;border-radius:8px;border:1px solid #c9d4dd;color:#18314a;font:inherit;font-size:13px;padding:6px 10px;cursor:pointer}button[aria-pressed=true]{background:#18314a;color:white}
#graph{min-width:635px}.row{display:grid;grid-template-columns:155px 1fr 90px 90px 80px;gap:7px;align-items:center;text-align:right;font-size:14px;min-height:34px}.row>span:first-child{text-align:left}.row:first-child{font-size:12px;font-weight:600}.track{height:19px;position:relative;background:#f3f6f8}.track b,.track i{display:block;position:absolute;height:7px;left:0}.track b{top:1px;background:#7992a9}.track i{top:11px;background:#007763}.key{color:#007763}a{color:inherit} @media(max-width:680px){section{padding:16px 14px}main{padding:22px 12px}}
</style></head><body><main><div class="tag">ANDROID 37 &nbsp; / &nbsp; COIL &nbsp; / &nbsp; PERFETTO</div><h1>Where did the grid frame time go?</h1>
<p>60 loaded thumbnails and 60 fading progress bars. Both builds ran on the same Pixel 10 emulator with R8 and full compilation. Main is 40c817f98. The changes are the five production files from bc6878ede.</p>
<section><h2>Original result and repeat test</h2>
<p>Median of run medians, in milliseconds. Percentages in this table compare those medians, matching the original 12.9% calculation. The repeat uses the original standalone grid. The compiled application DEX hashes match both original builds. Prior values require data from the earlier Android suite. The repeat combines two batches of eight launches per build, with opposite starting orders. Mixed uses the grid section of the seven-workload test. Timing components overlap. Their medians cannot be added.</p>''']
standalone=load('standalone.csv')
sa,sb=[[r for r in standalone if r['build']==v] for v in ('main','combined')]
body=[]
for k,label in [('cpu','CPU frame time'),('active','UI phases'),('draw','Window draw'),('sync','Sync'),('command','Command issue'),('gpu','GPU'),('total','Window total')]:
    body.append([label,*metric(oa,ob,k),*metric(sa,sb,k),*metric(a,b,k)])
page+=[table(['Metric','Prior main','Prior changes','Prior Δ','Repeat main','Repeat changes','Repeat Δ','Mixed main','Mixed changes','Mixed Δ'],body),'</section>']
page+=['''<section><h2>Does the difference recur?</h2><p>The starting build varied across eight pairs of the mixed workload. Each pair used the same sequence of workloads in the two apps. Choose a metric to compare its per-run median in milliseconds. A positive change means more elapsed time.</p>
<nav id="buttons"></nav><div class="scroll"><div id="graph"></div></div></section>''']
def panel(stage,v,items):
    data=[]
    for mode in items:
        r=select(stage,v,mode)
        assert len(r)==(8 if stage==1 else 7)
        data.append([labels[mode],f"{values(r,'draws'):,.0f}",f"{values(r,'saveLayerN'):.0f}"]+[ms(values(r,k)) for k in ['cpu','pre','rt','active','command','total']])
    return table(['Workload','Draws','Alpha layers','CPU frame','Before RT','RT','UI phases','Issue','Total'],data)
page+=['''<section><h2>Which controls moved the time?</h2><p>Every workload runs 90 updates after 30 warmup frames. Draws count thumbnail draw calls per run. Alpha layers count the median number of saveLayer operations for the fading bars per frame. RT is RenderThread. All timings are in milliseconds.</p><h3>Changes applied</h3>''']
items=['grid','bare','one','force','fresh','flat','modulate']
page+=[panel(1,'combined',items),'<details><summary>Same controls on main</summary>',panel(1,'main',items),'</details></section>']
if Path('findings.html').exists():page.append(Path('findings.html').read_text())
page+=['''<section><h2>Controls in a separate release build</h2><p>Each of seven runs contained all seven cases in rotated order, using the changed Coil code. Compose Image renders the same bitmaps without Coil image requests. The pace control adds deliberate work to the UI thread. The last two cases avoid per-bar layer alpha by tinting a single rectangle. The final case also moves the animation state read into drawing.</p>''',panel(2,'combined',['grid','force','image','redraw','pace','direct','defer']),'</section>']
batches=[]
for title,l,h in [('First batch',1,4),('Reverse order',5,8),('All repeats',1,8)]:
    x,y=[[r for r in seq if l<=int(r['block'])<=h] for seq in [sa,sb]]
    batches.append([title,*metric(x,y,'cpu'),*metric(x,y,'command'),*metric(x,y,'active')])
page+=['<section><h2>Standalone repeat by batch</h2><p>All launches are included. The repeat in reverse order checks how much the comparison varies over time.</p>',table(['Batch','CPU main','CPU changes','Δ','Issue main','Issue changes','Δ','UI main','UI changes','Δ'],batches),'</section>']
page+=['<section><h2>Standalone repeat by block</h2><p>Each row combines two launches per build. CPU frame time spans the time before RenderThread begins and RenderThread itself. All timings are medians in milliseconds, main → changes.</p>']
tr=[]
for j in range(1,9):
    x,y=[[r for r in l if int(r['block'])==j] for l in [sa,sb]]
    tr.append([j,('main' if j in [1,3,6,8] else 'changes')]+[' → '.join(metric(x,y,k)[:2]) for k in ['cpu','pre','rt','command','swap','total']])
page+=[table(['Block','First','CPU','Before RT','RT','Command issue','Buffer swap','Window total'],tr),'</section>']
page+=['''<section><h2>How to read the traces</h2>
<p>For each timed section, the analyzer matches Choreographer and RenderThread slices by frame ID, then checks the duration against the individual AndroidX FrameTimingMetric samples. Frames outside each section, including transitions between variants, are excluded. The main comparison uses eight launches per build and the control build uses seven. Each paired launch is a repeat. Frames within one launch are correlated.</p>
<p>CPU frame time runs from the beginning of Choreographer#doFrame through DrawFrames completion, including scheduling and waits. Before RT ends when DrawFrames begins. UI phases sum input, animation, layout and draw from Window.FrameMetrics. These measurements cover different parts of the frame. Rendering and GPU work can overlap. Command issue is elapsed time, not a command count.</p>
<p>Emulator results can vary with host scheduling, graphics translation and clock speeds. This experiment tests steady-state animation with cached images, excluding startup, scrolling, network and decoding. The older standalone results and the new interleaved experiment used different launch lengths and ordering.</p></section>''']
keys={'CPU frame':'cpu','Before RT':'pre','RenderThread':'rt','Recomposition':'recompose','Record view':'record','Post and wait':'wait','Flush':'flush','Swap buffers':'swap','Command issue':'command','GPU':'gpu','Window total':'total'}
chart={name:[[float(r[k])/1000,float(t[k])/1000] for r,t in zip(a,b)] for name,k in keys.items()}
page+=['<script>const data='+json.dumps(chart)+''';
const nav=document.querySelector('#buttons'),panel=document.querySelector('#graph');
function show(k){
 Array.from(nav.children).forEach(b=>b.setAttribute('aria-pressed',b.textContent===k));
 const rows=data[k],max=Math.max(...rows.flat(),.0001);
 panel.innerHTML='<div class="row"><span>Pair · first build</span><span></span><span>Main</span><span class="key">Changes</span><span>Delta</span></div>'+rows.map(([a,b],i)=>{
 const pct=a>0?((b-a)*100/a).toFixed(1)+'%':'—';
 return '<div class="row"><span>'+(i+1)+' · '+([0,3].includes(i%4)?'main':'changes')+' first</span><div class="track"><b style="width:'+100*a/max+'%"></b><i style="width:'+100*b/max+'%"></i></div><span>'+a.toFixed(3)+'</span><span class="key">'+b.toFixed(3)+'</span><span>'+pct+'</span></div>'
 }).join('')
}
Object.keys(data).forEach(k=>{let b=document.createElement('button');b.textContent=k;b.onclick=()=>show(k);nav.append(b)});show('CPU frame');
</script></main></body></html>''']
(out/'Coil-grid-investigation.html').write_text(''.join(page))
