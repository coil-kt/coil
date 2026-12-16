from pathlib import Path
import os, re, subprocess
for v in ('baseline','requests'):
    out=Path('reports')/v
    lines=Path(v+'.mapping').read_text().splitlines()
    cl=next(line for line in lines if line.startswith('coil3.compose.internal.UtilsKt -> '))
    tag=cl.split(' -> ')[1][:-1]
    lines=lines[lines.index(cl)+1:]
    lines=lines[:next(i for i,line in enumerate(lines) if line and not line.startswith("#") and not line[0].isspace())]
    for func in ('requestOf','requestOfWithSizeResolver'):
        name=next(line.split(' -> ')[1] for line in lines if ' '+func+'(' in line)
        (out/(func+'-mapping.txt')).write_text(cl+'\n'+'\n'.join(l for l in lines if l.endswith(' -> '+name))+'\n')
        dexdump=Path(os.environ['ANDROID_HOME'])/'build-tools/37.0.0/dexdump'
        proc=subprocess.Popen([str(dexdump),'-d',v+'.apk'],stdout=subprocess.PIPE)
        body=[]
        references=[]
        needle='L'+tag+';.'+name+':'
        active=False
        last=''
        for raw in proc.stdout:
            if b'|[' in raw:
                last=raw.decode('utf-8','replace').split('] ',1)[-1].strip()
                active=last.startswith(tag+'.'+name+':')
            if active and b'|' in raw:
                body.append(raw.decode('utf-8','replace').split('|',1)[1])
            if needle.encode() in raw and b'invoke-' in raw:
                references.append(last+'\n'+raw.decode('utf-8','replace').split('|',1)[1])
        assert proc.wait()==0
        assert body and references
        (out/(func+'-dex.txt')).write_text(''.join(body))
        (out/(func+'-calls.txt')).write_text(''.join(references))
        print(v,func,len(body)-1,'instructions',len(references),'callsites')
