from pathlib import Path
import os, re, subprocess
for v in ('original','early'):
    out=Path('reports')/v
    dump=(out/'coil3.compose.internal.UtilsKt.txt').read_text()
    method=re.search('  public static final .*? previewHandler\\(.*?\\n\\n',dump[dump.index('  public static final coil3.compose.AsyncImagePreviewHandler previewHandler'):],re.S).group(0)
    (out/'lookup-javap.txt').write_text(method)
    assert method.count('Composer.startReplaceGroup') == (2 if v=='original' else 0)
    lines=Path(v+'.mapping').read_text().splitlines()
    cl=next(line for line in lines if line.startswith('coil3.compose.internal.UtilsKt -> '))
    tag=cl.split(' -> ')[1][:-1]
    lines=lines[lines.index(cl)+1:]
    lines=lines[:next(i for i,line in enumerate(lines) if line and not line.startswith("#") and not line[0].isspace())]
    name=next(line.split(' -> ')[1] for line in lines if ' previewHandler(' in line)
    (out/'lookup-mapping.txt').write_text(cl+'\n'+'\n'.join(l for l in lines if l.endswith(' -> '+name))+'\n')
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
    (out/'lookup-dex.txt').write_text(''.join(body))
    (out/'call-sites.txt').write_text(''.join(references))
    print(v,len(body)-1,'instructions',len(references),'callsites')
