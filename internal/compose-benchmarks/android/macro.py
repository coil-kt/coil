from setup import adb,verify
from pathlib import Path
import sys,time,subprocess,json
base=Path('macro')
base.mkdir(exist_ok=True)
def run(i,v,mode,n=2):
    key=f'{i:02d}-{v}-{mode}'
    file=base/(key+'.json')
    if file.exists():return
    trial=int(time.time()*100)%1000000000
    arg=['adb','-s','emulator-5564','shell','am','instrument','-w','-r']
    for k,val in [('class','coil3.timing.RealFrames#measure'),('version',v),('scenario',mode),('trial',str(trial)),('loops',str(n)),('androidx.benchmark.suppressErrors','EMULATOR'),('androidx.benchmark.profiling.mode','None'),('androidx.benchmark.output.enable','true')]:
        arg+=['-e',k,val]
    arg+=['coil3.timing/androidx.test.runner.AndroidJUnitRunner']
    start=time.time()
    print(time.strftime('%H:%M:%S'),key,flush=True)
    result=subprocess.run(arg,stdout=subprocess.PIPE,stderr=subprocess.STDOUT,text=True,timeout=145).stdout
    (base/(key+'.log')).write_text(result)
    if 'OK (1 test)' not in result:raise ValueError(result[-2500:])
    listing=adb('shell','find /sdcard/Android/media/coil3.timing /sdcard/Android/data/coil3.timing/files -type f 2>/dev/null || true')
    js=[p for p in listing.splitlines() if p.endswith('benchmarkData.json')]
    if not js:raise ValueError(listing[-800:])
    content=json.loads(adb('exec-out','cat',js[0]))
    record=content['benchmarks'][-1]
    values=record['sampledMetrics']
    print(round(time.time()-start,1),[(k,x.get('P50')) for k,x in values.items()],flush=True)
    for j in range(1,n+1):
        for thing in ['counts','frames']:
            path=f'/sdcard/Android/data/coil3.scrollbench.{v}/files/{thing}-{trial+j}.csv'
            (base/(key+'-'+str(j)+'-'+thing+'.csv')).write_text(adb('exec-out','cat',path)+'\n')
    file.write_text(json.dumps(content,indent=2))
    if i>0:
        folder=Path('traces')
        folder.mkdir(exist_ok=True)
        captures=sorted(p for p in listing.splitlines() if p.endswith('.perfetto-trace'))
        for j,trace in enumerate(captures,1):
            adb('pull',trace,str(folder/(key+'-'+str(j)+'.perfetto-trace')))
    if i==1:
        traces=[p for p in listing.splitlines() if p.endswith('.perfetto-trace')]
        if traces:
            trace=max(traces)
            adb('pull',trace,str(base/(key+'.perfetto-trace')))
if __name__=='__main__':
    verify()
    if 'pilot' in sys.argv:
        run(0,'main','offset',1)
    else:
        for i,seq in enumerate([['plain','offset','grid'],['grid','offset','plain'],['offset','plain','grid'],['grid','plain','offset']],1):
            for j,mode in enumerate(seq):
                for v in (['main','combined'] if (i+['plain','offset','grid'].index(mode))%2 else ['combined','main']):
                    run(i,v,mode)
