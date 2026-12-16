from stats import load,med
from pathlib import Path
from html import escape
import json
summary=load('null-summary.csv')
rounds=load('rounds.csv')
def pct(x):return f'{float(x):+.2f}%'.replace('-','−')
def us(x):return f'{float(x):.2f}'
def table(h,rows):
    return '<div class="scroll"><table><thead><tr>'+''.join(f'<th>{v}</th>' for v in h)+'</tr></thead><tbody>'+''.join('<tr>'+''.join(f'<td>{v}</td>' for v in r)+'</tr>' for r in rows)+'</tbody></table></div>'
def select(rs,key):return [r for r in rs if tuple(r[k] for k in ('suite','mode','base','other'))==key]
def pick(key):
    r,=select(summary,key)
    return r
def data(case,h):
    vals=[]
    for title,*k in case:
        r=pick(tuple(k))
        vals.append([title,us(r['cpuBase']),us(r['cpuOther']),pct(r['cpuPct']),pct(r['wallPct']),f"{r['faster']}/{r['rounds']}",pct(r['bytesPct'])])
    return table(['Case',h+' µs','Comparison µs','CPU Δ','Wall Δ','Wins','Heap Δ'],vals)
standard=[
 ('Original · explicit null','matched','bare','main','changed'),
 ('Repeat · explicit null','repeat','bare','main','changed'),
 ('Repeat · identical builds','repeat','bare','changed','control'),
 ('New caller · explicit null','omitted','bare','main','changed'),
 ('New caller · both omitted','omitted','omit','main','changed'),
 ('New caller · both supplied','omitted','offset','main','changed'),
 ('Ordinary scroll · both supplied','omitted','plain','main','changed')]
diagnostic=[
 ('Null · branch vs reverted helpers','stress','bare','stable','changed'),
 ('Direct · branch vs reverted helpers','stress','direct','stable','changed'),
 ('Both · branch vs reverted helpers','stress','both','stable','changed'),
 ('Null · branch vs main','stress','bare','main','changed'),
 ('Null · identical builds','stress','bare','changed','control')]
variants=[
 ('Null scroll · revert helpers','repeat','bare','changed','stable'),
 ('Null scroll · early returns','repeat','bare','changed','early'),
 ('Null scroll · skippable wrapper','repeat','bare','changed','restart'),
 ('Null scroll · skippable wrapper, new caller','omitted','bare','changed','restart'),
 ('Both supplied · skippable wrapper','omitted','offset','changed','restart'),
 ('Ordinary scroll · skippable wrapper','omitted','plain','changed','restart'),
 ('Focused null · early returns','stress','bare','changed','early'),
 ('Focused null · skippable wrapper','stress','bare','changed','restart'),
 ('Focused both · skippable wrapper','stress','both','changed','restart')]
r=pick(('stress','bare','stable','changed'))
ns=1000*float(r['cpuDiff'])/96
page=['''<!doctype html><html lang="en"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1"><title>Coil · Desktop AsyncImage investigation</title>
<style>
*{box-sizing:border-box}body{margin:0;background:#f4f7fa;color:#192e43;font:15px/1.55 system-ui,sans-serif;font-variant-numeric:tabular-nums}main{max-width:1090px;padding:34px 18px 64px;margin:auto}header,section{padding:24px;border:1px solid #d7e0e9;border-radius:16px;margin-bottom:18px;background:white}header{background:#12324a;color:white;padding:28px}h1,h2,p{margin:0 0 12px}h1{font-size:clamp(26px,4vw,38px);letter-spacing:-.04em;line-height:1.16}h2{font-size:20px}p{max-width:99ch;color:#465f77;font-size:14px}header p{color:#dbeaf4;margin-bottom:0}.tag{font-size:12px;font-weight:700;letter-spacing:.09em;color:#78e4cf;margin-bottom:10px}code,pre{font-size:13px}pre{background:#f0f5f7;padding:12px 16px;overflow:auto;border-radius:9px}
.scroll{overflow:auto}table{white-space:nowrap;border-collapse:collapse;min-width:100%;margin-bottom:12px;font-size:14px}td,th{padding:9px 10px;text-align:right;border-bottom:1px solid #e6edf2}th{color:#496279;font-size:12px}td:first-child,th:first-child{text-align:left;padding-left:1px}tbody tr:hover{background:#f7fafc}
select{max-width:100%;padding:8px 12px;margin-bottom:12px;border-radius:6px;background:#fff;font:inherit;color:inherit;border:1px solid #a8c0d2}.track{position:relative;background:#f3f6f9;height:18px;min-width:215px}.track:before{position:absolute;top:0;bottom:0;left:50%;width:1px;background:#8ba0b3;content:""}.track i{position:absolute;top:3px;height:12px}#label{font-weight:600}small{color:#51728c}@media(max-width:600px){main{padding:10px}section,header{padding:16px}td,th{padding:7px}}
</style></head><body><main><header><div class="tag">COIL &nbsp; / &nbsp; COMPOSE DESKTOP &nbsp; / &nbsp; JVM 21</div><h1>Where did the 1.4% slowdown come from?</h1><p>The original result measured explicit nulls. Omitting the arguments takes a different path. Tests compare 40c817f98 with the five production Kotlin edits in bc6878ede.</p></header>
<section><h2>Two calls with the same output</h2><pre>AsyncImage(model, null, placeholder = null, onSuccess = null)
AsyncImage(model, null)</pre><p>The examples omit the shared modifier and content scale for clarity. In the compiled benchmark the first call selects the painter and callback overload. It runs transformOf and onStateOf. The second selects the transform and onState overload, which bypasses both helpers. The compiled calls are at offsets 1099 and 718 in call-sites.txt. Both paths produced the same sampled pixels, 23 cache hits, 1,051 row calls and 24 thumbnail draws per 80-frame scroll.</p></section>
<section><h2>Reproducing the LazyColumn result</h2><p>Each pair compares the branch with main except the identical-build control, which compares two JVMs running the branch. The fading label makes rows recompose during scrolling. Ordinary scrolling omits the fade.</p>''',
data(standard,'Baseline'),
'''</section>
<section><h2>Isolating the helper cost</h2><p>The null paths in both helpers now open and close empty replace groups, with extra compiler-generated argument and trace checks. The reverted variant changes only their annotations back to @Stable. A direct call bypasses both helpers. This focused test amplifies the effect by recomposing 96 stable images per frame on an 8 × 8 raster surface.</p>''',
data(diagnostic,'Baseline'),
f'''<p>Across six rounds, the two helpers together added approximately {ns:.1f} ns per image call with null inputs. At 1,051 calls per 80-frame cycle this implies about {ns*1051/80000:.2f} µs/frame if the cost transfers linearly. The directly measured matched difference in scrolling was {us(pick(('repeat','bare','stable','changed'))['cpuDiff'])} µs/frame. This is far smaller than the earlier +4.20 µs/frame. With both inputs supplied, reverting the helpers restored all 7,680 draw executions instead of zero in the focused case.</p></section>''',
'''<section><h2>Candidate changes relative to the branch</h2><p>Early returns still generate one group per helper. Removing @NonRestartableComposable from the first core AsyncImage overload lets Compose skip the wrapper when its inputs are unchanged. The effect is largest with many stable calls per frame. These are experimental builds only.</p>''',
data(variants,'Branch'),'</section>']
jmh=load('jmh-scores.csv')
labels={'main':'Main','changed':'Branch','stable':'Reverted helpers','restart':'Skippable wrapper'}
jrows=[]
for k,name in labels.items():
    s=[r for r in jmh if r['version']==k]
    assert len(s)==4
    jrows.append([name,*[us(r['us']) for r in s],us(med(float(r['us']) for r in s)),f"{sum(int(r['frames']) for r in s):,}"])
page+=['<section><h2>Separate JMH check</h2><p>Elapsed µs/frame in the focused explicit-null test, with 96 calls per frame. Each column is a fresh fork per build, with the run order balanced across all four positions.</p>',table(['Build','Round 1','Round 2','Round 3','Round 4','Median','Frames'],jrows),'</section>']
chart={}
for title,*key in standard+diagnostic+variants:
    chart[title]=[[int(r['round']),float(r['cpuBase']),float(r['cpuOther']),float(r['cpuPct'])] for r in select(rounds,tuple(key))]
page+=['''<section><h2>Inspect individual rounds</h2><select id="target" aria-label="Benchmark case"></select><div class="scroll" id="chart"></div><small>Bars extend from zero. The scale adjusts to the selected comparison. Negative values mean the comparison uses less rendering-thread CPU.</small></section>
<section><h2>How to read the numbers</h2><p>Times are in µs per frame on an Apple M3 Max with Compose Desktop 1.13.0, Skiko 0.156.1 and OpenJDK 21. Each fresh JVM runs one version and takes turns rendering 80 frames at a time. In the new tests, each process runs equally often in every position. CPU time and heap bytes cover the worker thread. Wall time includes waits. All rounds are included. Wins count rounds with less CPU time. The first two times are medians of round medians. Percentage changes come from matched blocks, summarized by medians within and then across rounds.</p><p>Rendering targets offscreen Skia CPU surfaces. There is no screen presentation or decoding. The test measures steady-state execution on a shared host. Small differences should be read alongside the identical-build controls. NOTES.md includes the full protocol.</p></section></main><script>const data='''+json.dumps(chart)+''';
const select=document.getElementById('target'),chart=document.getElementById('chart');
for(const name of Object.keys(data)){const o=document.createElement('option');o.value=o.textContent=name;select.append(o)}
function draw(){const rows=data[select.value];const limit=Math.max(.05,...rows.map(r=>Math.abs(r[3])));
chart.innerHTML='<table><thead><tr><th>Round</th><th>Baseline µs</th><th>Comparison µs</th><th>Change about zero</th><th>Paired Δ</th></tr></thead><tbody>'+rows.map(([r,a,b,d])=>{
const w=50*Math.abs(d)/limit;
return '<tr><td>'+r+'</td><td>'+a.toFixed(2)+'</td><td>'+b.toFixed(2)+'</td><td><div class="track"><i style="background:'+(d>0?'#b85a24':'#057967')+';left:'+(d>0?50:50-w)+'%;width:'+w+'%"></i></div></td><td>'+(d>0?'+':'')+d.toFixed(2)+'%</td></tr>'
}).join('')+'</tbody></table>'}
select.onchange=draw;draw();
</script></body></html>''']
Path('null-report.html').write_text(''.join(page))
