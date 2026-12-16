from pathlib import Path
import sys,subprocess,difflib
root=Path(__file__).resolve().parent
v=sys.argv[1]
assert v in 'current helpers values all core inner slots slotplain factory content before after outer clean'.split()
out=root/'reports'/v
out.mkdir(exist_ok=True,parents=True)
patch=[]
for m,mod in [('core','coil-compose-core'),('singleton','coil-compose')]:
    for p in (root/m).rglob('*.kt'):
        path=Path(mod)/'src/commonMain'/p.relative_to(root/m)
        dest=root/'src'/path
        s=old=p.read_text()
        def drop(s): return s.replace('@NonRestartableComposable\n','\n')
        if v=='helpers' and p.name=='utils.kt':
            s=s.replace('@NonRestartableComposable\ninternal fun transformOf','\ninternal fun transformOf').replace('@NonRestartableComposable\ninternal fun onStateOf','\ninternal fun onStateOf')
        if v in ('all','outer') or v=='values' and (p.name=='utils.kt' or p.name.endswith('AsyncImagePainter.kt')) or v=='core' and p.name in ['AsyncImage.kt','SubcomposeAsyncImage.kt']:
            s=drop(s)
        if v=='values':
            for name in ['rememberSizeResolver','rememberAsyncImagePainter','rememberConstraintsSizeResolver','rememberDrawScopeSizeResolver']:
                for prefix in (['private fun '] if name.startswith(('rememberSize','rememberAsync')) else ['fun ']):
                    s=s.replace('@Composable\n'+prefix+name+'(', '@Composable\n@NonRestartableComposable\n'+prefix+name+'(')
        if v=='inner' and p.name in ('AsyncImage.kt','SubcomposeAsyncImage.kt'):
            s=s.replace('@Composable\nprivate fun ','@Composable\n@NonRestartableComposable\nprivate fun ')
        if v=='content' and p.name=='SubcomposeAsyncImage.kt':
            s=s.replace('@Composable\nfun SubcomposeAsyncImageScope.', '@Composable\n@NonRestartableComposable\nfun SubcomposeAsyncImageScope.')
        if v in ('slots','slotplain') and p.name=='SubcomposeAsyncImage.kt':
            s=s.replace('@Stable\nprivate fun contentOf', ('@Composable\n@NonRestartableComposable' if v=='slots' else '@Composable')+'\nprivate fun contentOf')
        if v=='factory' and p.name=='singletonImageLoaders.kt':
            s=s.replace('@ReadOnlyComposable','@NonRestartableComposable\n@ReadOnlyComposable')
        if '@NonRestartableComposable' in s and 'import androidx.compose.runtime.NonRestartableComposable' not in s:
            s=s.replace('import androidx.compose.runtime.Composable\n','import androidx.compose.runtime.Composable\nimport androidx.compose.runtime.NonRestartableComposable\n')
        if v in ('clean','after') and (p.name=='utils.kt' or p.name.endswith('AsyncImagePainter.kt')):
            s=s.replace('import androidx.compose.runtime.NonRestartableComposable\n','').replace('@NonRestartableComposable\n','')
        if v=='after' and p.name=='SubcomposeAsyncImage.kt':
            s=s.replace('import androidx.compose.runtime.Stable\n','').replace('@Stable\nprivate fun contentOf','// Let Compose remember the content lambda when the slots haven\'t changed.\n@Composable\nprivate fun contentOf')
        if old!=s:
            patch.extend(difflib.unified_diff(old.splitlines(True),s.splitlines(True),'a/'+str(path),'b/'+str(path)))
        if dest.read_text()!=s: dest.write_text(s)
(out/'variant.patch').write_text(''.join(patch))
