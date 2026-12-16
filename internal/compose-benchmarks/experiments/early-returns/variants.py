from pathlib import Path
import sys,difflib,textwrap
d=Path(__file__).resolve().parent
v=sys.argv[1]
out=d/'reports'/v
out.mkdir(exist_ok=True,parents=True)
path=Path('coil-compose-core/src/commonMain/kotlin/coil3/compose')
patch=''
u=(d/'utils.kt').read_text()
s=(d/'SubcomposeAsyncImage.kt').read_text()
request="""    if (model is ImageRequest) return model

    val context = LocalPlatformContext.current
    return remember(context, model) {
        ImageRequest.Builder(context)
            .data(model)
            .build()
    }"""
sized="""    if (model is ImageRequest) {
        if (model.defined.sizeResolver != null) return model

        val sizeResolver = rememberSizeResolver(contentScale)
        return remember(model, sizeResolver) {
            model.newBuilder()
                .size(sizeResolver)
                .build()
        }
    }

    val context = LocalPlatformContext.current
    val sizeResolver = rememberSizeResolver(contentScale)
    return remember(context, model, sizeResolver) {
        ImageRequest.Builder(context)
            .data(model)
            .size(sizeResolver)
            .build()
    }"""
shared="""    if (model is ImageRequest && model.defined.sizeResolver != null) return model

    val sizeResolver = rememberSizeResolver(contentScale)
    if (model is ImageRequest) {
        return remember(model, sizeResolver) {
            model.newBuilder()
                .size(sizeResolver)
                .build()
        }
    }

    val context = LocalPlatformContext.current
    return remember(context, model, sizeResolver) {
        ImageRequest.Builder(context)
            .data(model)
            .size(sizeResolver)
            .build()
    }"""
resolver="""    if (contentScale == ContentScale.None) return SizeResolver.ORIGINAL
    return remember { ConstraintsSizeResolver() }"""
def body(u,name,code):
    a=u.index('{\n',u.index('fun '+name+'('))+2
    b=u.index('\n}',a)
    return u[:a]+code+u[b:]
def callbacks(u):
    for name,cond,result in [('transformOf','placeholder == null && error == null && fallback == null','DefaultTransform'),('onStateOf','onLoading == null && onSuccess == null && onError == null','null')]:
        a=u.index('        { state ->',u.index('fun '+name+'('))
        b=u.index('\n    } else {',a)
        block=textwrap.indent(textwrap.dedent(u[a:b]),'    ').strip()
        u=body(u,name,'    if ('+cond+') return '+result+'\n\n    return '+block)
    return u
def boxes(s):
    a=s.index('    } else {\n        // Slow path')
    b=s.index('\n    }\n}',a)
    return s[:a]+'        return\n    }\n\n'+textwrap.indent(textwrap.dedent(s[s.index('        // Slow path',a):b]),'    ')+s[b+6:]
def slots(s):
    a=s.index('        {\n            var draw = true')
    b=s.index('\n    } else {',a)
    return s[:a]+"""        content@{
            when (val state = painter.state.collectAsState().value) {
                is State.Loading -> if (loading != null) return@content loading(state)
                is State.Success -> if (success != null) return@content success(state)
                is State.Error -> if (error != null) return@content error(state)
                is State.Empty -> {} // Skipped if rendering on the main thread.
            }
            SubcomposeAsyncImageContent()
        }"""+s[b:]
flat = sized.replace("    if (model is ImageRequest) {\n        if (model.defined.sizeResolver != null) return model\n", "    if (model is ImageRequest && model.defined.sizeResolver != null) return model\n\n    if (model is ImageRequest) {")
if v in ['flat','requests','both','slots']:
    if v != 'slots':
        u=body(u,'requestOf',request)
        u=body(u,'requestOfWithSizeResolver',flat)
    if v in ('both','slots'):
        s=slots(s)
    if v=='flat':
        s=slots(s)
        i=s.index('            when (val state = painter.state.collectAsState()')
        j=s.index('            SubcomposeAsyncImageContent()',i)
        s=s[:i]+"""            val state = painter.state.collectAsState().value
            if (state is State.Loading && loading != null) return@content loading(state)
            if (state is State.Success && success != null) return@content success(state)
            if (state is State.Error && error != null) return@content error(state)
"""+s[j:]
if v in ['guards','shared']:
    u=body(u,'requestOf',request)
    u=body(u,'requestOfWithSizeResolver',shared if v=='shared' else sized)
    u=callbacks(u)
    if v=='shared':u=body(u,'rememberSizeResolver',resolver)
    s=boxes(s) if v=='guards' else slots(s)
for f,t in [('internal/utils.kt',u),('SubcomposeAsyncImage.kt',s)]:
    src=path/f
    old=(d/src.name).read_text()
    (d/'src'/src).write_text(t)
    patch+=''.join(difflib.unified_diff(old.splitlines(True),t.splitlines(True),'a/'+str(src),'b/'+str(src)))
(out/'variant.patch').write_text(patch)
