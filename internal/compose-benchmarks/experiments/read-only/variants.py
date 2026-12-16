from pathlib import Path
import sys,difflib
root=Path(__file__).resolve().parent
v=sys.argv[1]
assert v in ['current','removed','helpers','preview','state','setter','control','early']
out=root/'reports'/v
out.mkdir(exist_ok=True,parents=True)
patch=''
for module,name in [('coil-compose-core','internal/utils.kt'),('coil-compose','singletonImageLoaders.kt')]:
    rel=Path(module)/'src/commonMain/kotlin/coil3/compose'/name
    src=root/'src'/rel
    old=(root/src.name).read_text()
    s=old
    if v in ('removed','setter') and module=='coil-compose':
        s=s.replace('@ReadOnlyComposable\n','')
    if v in ('removed','state'):
        s=s.replace('@ReadOnlyComposable\ninternal inline fun AsyncImageState','internal inline fun AsyncImageState')
    if v in ('removed','preview'):
        s=s.replace('@ReadOnlyComposable\n@Composable\ninternal fun previewHandler','@Composable\ninternal fun previewHandler')
    if v=='early' and module=='coil-compose-core':
        a=s.index('    return if (LocalInspectionMode.current)')
        b=s.index('\n}',a)
        s=s[:a]+"""    if (!LocalInspectionMode.current) return null
    return LocalAsyncImagePreviewHandler.current"""+s[b:]
    if v=='helpers':
        for f in ('transformOf','onStateOf'):
            s=s.replace('internal fun '+f+'(', '@ReadOnlyComposable\ninternal fun '+f+'(')
    if '@ReadOnlyComposable' not in s:
        s=s.replace('import androidx.compose.runtime.ReadOnlyComposable\n','')
    src.write_text(s)
    patch+=''.join(difflib.unified_diff(old.splitlines(True),s.splitlines(True),'a/'+str(rel),'b/'+str(rel)))
(out/'variant.patch').write_text(patch)
