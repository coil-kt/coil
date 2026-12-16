from pathlib import Path
import subprocess,sys
src=Path('src')
base=src/'coil-compose-core/src/commonMain/kotlin/coil3/compose'
util=base/'internal/utils.kt'
api=base/'AsyncImage.kt'
orig=util.read_text()
outer=api.read_text()
assert '@Composable\ninternal fun transformOf(' in orig and outer.count('@NonRestartableComposable')==2
def early(s):
    for args,result in [('placeholder error fallback','DefaultTransform'),('onLoading onSuccess onError','null')]:
        cond=' || '.join(x+' != null' for x in args.split())
        inv=' && '.join(x+' == null' for x in args.split())
        a=s.index('    return if ('+cond+') {')
        b=s.index('    } else {\n        '+result+'\n    }\n}',a)
        part=s[s.index('\n',a)+1:b].splitlines()
        body='\n'.join(line[4:] for line in part)
        s=s[:a]+f'    if ({inv}) return {result}\n\n    return '+body[4:]+s[s.index('\n}',b):]
    return s
def ungroup(s):
    return s.replace('@Composable\ninternal fun transformOf(', '@Stable\ninternal fun transformOf(').replace('@Composable\ninternal fun onStateOf(', '@Stable\ninternal fun onStateOf(')
def restart(s):
    return s.replace('@NonRestartableComposable\nfun AsyncImage(', 'fun AsyncImage(',1)
def build(v):
    print('Building',v,flush=True)
    dest=Path(v)
    dest.mkdir(exist_ok=True)
    with open(v+'-build.log','w') as log:
        subprocess.run(['./gradlew','--offline','--max-workers=4','--no-configuration-cache',':desktopbench:gather'],cwd=src,stdout=log,stderr=subprocess.STDOUT,check=True)
    subprocess.run(['python3','-B','stage.py',v],check=True)
    for cls,part in [('internal.UtilsKt','utils'),('AsyncImageKt','async')]:
        with open(v+'-'+part+'.txt','w') as fp:subprocess.run(['javap','-p','-c','-classpath',v+'/*','coil3.compose.'+cls],stdout=fp,check=True)
try:
    for v in sys.argv[1:]:
        util.write_text(dict(early=early(orig),stable=ungroup(orig),restart=orig)[v])
        api.write_text(restart(outer) if v=='restart' else outer)
        build(v)
finally:
    util.write_text(orig)
    api.write_text(outer)
