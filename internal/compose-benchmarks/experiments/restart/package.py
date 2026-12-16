from pathlib import Path
import csv, json, zipfile, statistics, hashlib, sys, shutil
base=Path(__file__).resolve().parent
out=Path(sys.argv[1])
runs=list(csv.DictReader(open(base/'runs.csv')))
summary=list(csv.DictReader(open(base/'summary.csv')))
assert len(runs)==112 and all(int(q['n'])==4 for q in summary)
names={'plain':'Ordinary AsyncImage','offset':'AsyncImage · offset read','single':'Singleton AsyncImage · offset read','subplain':'Ordinary SubcomposeAsyncImage','sub':'SubcomposeAsyncImage · inline success slot','painter':'rememberAsyncImagePainter · offset read','factory':'Factory setup · root recomposed every step','stable':'SubcomposeAsyncImage · fixed success slot','rebuilt':'AsyncImage · equivalent new request each time'}
changes={'current':'Current fix','helpers':'Remove on two new helpers','core':'Remove on core public wrappers','all':'Remove all 17','inner':'Add on private implementations','slotplain':'Make contentOf composable','content':'Add on SubcomposeAsyncImageContent','factory':'Add on factory setter','before':'Current fix','after':'Remove on nine value functions + composable contentOf','outer':'Remove all 17'}
matched=sum(int(r['matched']) for r in runs)
parts=['''<!doctype html><html lang="en"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width, initial-scale=1"><title>Coil · Compose annotation benchmark</title>
<style>
*{box-sizing:border-box}body{background:#f3f6f9;color:#182639;margin:auto;max-width:1140px;padding:32px 24px 60px;font:16px/1.55 system-ui;font-variant-numeric:tabular-nums}
h1{font-size:clamp(24px,4vw,38px);letter-spacing:-.045em;margin:4px 0 10px;line-height:1.25}
h2{font-size:19px;font-weight:650;letter-spacing:-.015em;margin:0 0 12px}small,footer{color:#4e6377}
section{background:white;padding:20px;margin:16px 0;border:1px solid #e1e6ee;border-radius:14px}p{margin:8px 0 14px}
table{border-collapse:collapse;width:100%;font-size:14px;text-align:right;white-space:nowrap}td,th{padding:9px 8px;border-top:1px solid #e9ecf2}
th:first-child,td:first-child{text-align:left;min-width:224px;white-space:normal;max-width:280px}
th{font-weight:600;color:#546179;font-size:13px}tr.base{background:#eff5ff;color:#1c4382;font-weight:600}
div{overflow-x:auto}summary{cursor:pointer;margin:14px 0 4px;color:#263d75;font-weight:600;font-size:14px}
header small{letter-spacing:.08em;font-weight:600}aside{padding:14px 20px;border-left:4px solid #12756e;background:#e2f3ee;border-radius:6px}
@media(max-width:700px){body{padding:20px 10px}section{padding:13px}td,th{padding:6px}}
</style></head><body><header><small>COIL / ANDROID / API 37</small><h1>Compose restart and skip checks</h1>''']
parts.append(f'<p>Pixel 10 emulator · 60 Hz · R8 release · Four runs per comparison · {matched:,} matched frames across {len(runs)} scrolls</p></header>')
parts.append('''<aside><b>Check the control first.</b> The current fix and the build with the two helper annotations removed have identical optimized Android code. Their timing differences reflect measurement noise. Compare each change with the blue baseline in the same table.</aside>
<p>All timing units are milliseconds except for the call column, which is in microseconds. Lower is faster. Each run moves 18 rows down and back over 120 scroll steps. Ordinary rows display a thumbnail and label. Other rows read the scroll position to fade the label.</p>''')
for mode,title in names.items():
 s=[r for r in summary if r['mode']==mode]
 assert s
 parts.append(f'<section><h2>{title}</h2>')
 def table(block,individual=False):
    timer='factory_us' if mode=='factory' else 'call_us'
    label='Setter' if mode=='factory' else 'Image call'
    parts.append(f'<div><table><tr><th>Annotation change</th><th>UI P50</th><th>UI P95</th><th>Total P50</th><th>{label} (µs)</th><th>Draws</th><th>Slots</th><th>Late</th></tr>')
    for q in block:
        v=q['variant']
        prefix=(q['rep']+' · ') if individual else ''
        color='base' if v in ('current','before') else ''
        vals=[q[k] for k in ['ui_ms','ui_p95_ms','total_ms',timer]]
        cells=''.join(f'<td>{float(x):.3f}</td>' for x in vals)
        cells+=''.join(f'<td>{float(q[k]):,g}</td>' for k in ['draws','slots','late'])
        parts.append(f'<tr class="{color}"><td>{prefix}{changes[v]}</td>{cells}</tr>')
    parts.append('</table></div>')
 table(s)
 parts.append('<details><summary>See individual runs</summary>')
 table([r for r in runs if r['mode']==mode],True)
 parts.append('</details></section>')
parts.append('''<footer><p><b>Changes kept.</b> We removed nine redundant annotations from functions returning values and added one to the factory setter. We tested these independently. The nine removals left optimized instructions unchanged. We retained all eight public image wrapper annotations and left contentOf unchanged.</p><p><b>Reading the results.</b> Times are medians of four run-level statistics. The call column measures the synchronous composable call including clock overhead, excluding any deferred layout or draw. UI time includes input, animation callbacks, layout and recording draw commands. Android total frame latency includes GPU and scheduling time. Overlapping frames can have different time budgets. Late is the total number that missed their assigned deadlines.</p>
<p>Draws are executions of the thumbnail draw modifier. Slots are executions of the success content. The benchmark uses warm memory cache hits, programmatic scrolling and separate application IDs. It excludes touch, network and decode work. The last two tables use a follow-up harness. Full methods and compiler reports are in the accompanying archive.</p></footer></body></html>''')
(out/'Compose-annotation-benchmark.html').write_text(''.join(parts))
shutil.copyfile(base/'runs.csv',out/'Compose-annotation-runs.csv')
with zipfile.ZipFile(out/'Compose-annotation-benchmark.zip','w',compression=zipfile.ZIP_DEFLATED) as z:
    for f in ('README.md','fix.patch','variants.py','collect.py','run.py','additional.py','extra.py','build.sh','analyze.py','package.py','runs.csv','summary.csv','hashes.json','additional-hashes.json','dex.json','kept.patch','compare.py','AsyncImageRecompositionTest.kt','factorytest/FactoryProbeTest.kt'):
        z.write(base/f,f)
    for name in ('reports','results'):
        for p in (base/name).rglob('*'):
            if p.is_file():z.write(p,p.relative_to(base))
    z.write(base/'src/scrolltest/build.gradle.kts','scrolltest/build.gradle.kts')
    z.write(base/'src/scrolltest/src/main/AndroidManifest.xml','scrolltest/src/main/AndroidManifest.xml')
    z.write(base/'MainActivity.kt','scrolltest/src/main/kotlin/scroll/bench/MainActivity.kt')
    z.write(base/'MainActivity.kt','MainActivity.kt')
    z.write(out/'Compose-annotation-benchmark.html','report.html')
