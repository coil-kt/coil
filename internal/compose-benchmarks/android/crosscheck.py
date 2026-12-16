from analyze import *
base=Path('macro')
results=[]
for file in sorted(base.glob('0[1234]-*.json')):
    group,v,mode=file.stem.split('-')
    block=int(group)
    order=['plain','offset','grid'].index(mode)
    first='main' if (block+order)%2 else 'combined'
    record=json.loads(file.read_text())['benchmarks'][-1]
    values=record['sampledMetrics']
    frames,over=[[d for k,d in values.items() if k.endswith(metric)][0]['runs'] for metric in ['frameDurationCpuMs','frameOverrunMs']]
    assert len(frames)==len(over)==2
    for j,(a,b) in enumerate(zip(frames,over),1):
        assert len(a)==len(b) and len(a)>0
        raw=read(base/f'{file.stem}-{j}-frames.csv')
        counts=read(base/f'{file.stem}-{j}-counts.csv')[0]
        assert len(raw)==120 and counts['misses']=='0' and counts['factories']=='1'
        assert counts['mode']==mode and all(r['mode']==mode and int(r['pos'])==(51+i if mode=='grid' else 63*min(i+1,119-i)) for i,r in enumerate(raw))
        results.append(dict(mode=mode,build=v,first=first,block=block,iteration=j,count=len(a),cpuMs=med(a),cpu95Ms=p95(a),overrunMs=med(b),overrun95Ms=p95(b),late=sum(x>0 for x in b),draws=int(counts['draws']),hits=int(counts['hits'])))
assert len(results)==48
write('macro-results.csv',results)
html="""<section><h2>AndroidX Macrobenchmark cross-check</h2><p>Separate Perfetto recordings of 120 steps per iteration. Each app ran twice in each of four blocks with varied workload order and alternating builds for each workload. AndroidX measures elapsed time from UI frame start to the end of RenderThread work. It includes more of the pipeline than the UI time above. Negative overrun means a frame finished early.</p><div class="scroll"><table><thead><tr><th>Workload</th><th>Frames</th><th>CPU median · ms</th><th>CPU P95 · ms</th><th>Overrun P95 · ms</th><th>Late frames</th></tr></thead><tbody>"""
for m,title in [('plain','Ordinary list'),('offset','Offset · both'),('grid','Animated grid')]:
    cells=[]
    for k in ['count','cpuMs','cpu95Ms','overrun95Ms','late']:
        def aggregate(v):
            x=[r[k] for r in results if r['mode']==m and r['build']==v]
            assert len(x)==8
            return str(sum(x)) if k in ('count','late') else f'{med(x):.3f}'
        cells.append(' → '.join(map(aggregate,versions)))
    print(title,*cells)
    html+='<tr><td>'+title+'</td>'+''.join('<td>'+u+'</td>' for u in cells)+'</tr>'
    for b in (1,2,3,4):
        print('block',b,[(v, round(med(r['cpuMs'] for r in results if r['mode']==m and r['block']==b and r['build']==v),3)) for v in versions])
html+='</tbody></table></div><p>Each timing is the median of eight iteration statistics. Frame and late counts are totals from FrameTimingMetric and use its own trace boundaries. These counts are separate from the window samples.</p></section>'
Path('macro-table.html').write_text(html)
table="""<details><summary>Order and timing in each AndroidX block</summary><p>Each timing is the median of two iterations. The UI timing uses the same window measurement as the primary test, this time with tracing active. CPU frame time comes from AndroidX. All times are in milliseconds.</p><div class="scroll"><table><thead><tr><th>Workload</th><th>Block</th><th>First</th><th>Window UI</th><th>CPU frame time</th><th>CPU change</th><th>Draws</th></tr></thead><tbody>"""
for m,title in [('plain','Ordinary list'),('offset','Offset · both'),('grid','Animated grid')]:
    paired=[]
    for b in range(1,5):
        group=[r for r in results if r['mode']==m and r['block']==b]
        cpu=[];ui=[];draw=[]
        for v in versions:
            cpu.append(med(r['cpuMs'] for r in group if r['build']==v))
            draw.append(med(r['draws'] for r in group if r['build']==v))
            times=[]
            for i in [1,2]:
                raw=read(base/f'{b:02d}-{v}-{m}-{i}-frames.csv')
                data={r['stamp']:sum(float(r[k]) for k in ('input','anim','layout','draw'))/1e6 for r in raw if r['vsync'] and r['vsync']==r['stamp']}
                times.append(med(data.values()))
            ui.append(med(times))
        paired.append(100*(cpu[1]/cpu[0]-1))
        table+=f"""<tr><td>{title}</td><td>{b}</td><td>{group[0]['first']}</td><td>{ui[0]:.3f} → {ui[1]:.3f}</td><td>{cpu[0]:.3f} → {cpu[1]:.3f}</td><td>{paired[-1]:+.1f}%</td><td>{draw[0]:,.0f} → {draw[1]:,.0f}</td></tr>"""
        print(m,b, 'cpu',cpu, 'ui',ui,'draw',draw)
    print(m,'CPU paired change', [round(z,1) for z in paired], 'med',round(med(paired),1))
table+='</tbody></table></div></details>'
Path('macro-table.html').write_text(html.replace('</section>',table+'</section>'))
def phase(root,v,name):
    pattern='0[1234]-*-grid-*-frames.csv' if root=='macro' else '*-frames.csv'
    return med(med(float(row[name])/1e6 for row in read(f) if row['vsync'] and row['mode']=='grid') for f in Path(root).glob(pattern) if v in f.name)
extra='<h3>Grid timing beyond the UI thread</h3><p>The grid reused previously drawn thumbnails, but the AndroidX CPU frame time rose in all four blocks. Android reported more time issuing drawing commands. The figures below are medians across runs in milliseconds. The two suites use different capture conditions and should be compared within each row. The traces do not establish the cause of the additional time.</p><div class="scroll"><table><thead><tr><th>Suite</th><th>Draw</th><th>Sync</th><th>Command issue</th><th>Window total</th></tr></thead><tbody>'
for root,title in [('data','Window measurements'),('macro','During Perfetto')]:
    extra+='<tr><td>'+title+'</td>'+''.join('<td>'+' → '.join(f'{phase(root,v,k):.3f}' for v in versions)+'</td>' for k in ['draw','sync','command','total'])+'</tr>'
extra+='</tbody></table></div>'
Path('macro-table.html').write_text(html.replace('</section>',table+extra+'</section>'))
