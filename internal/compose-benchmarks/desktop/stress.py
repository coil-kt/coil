from pathlib import Path
import subprocess
f=Path('desktopbench/src/jvmMain/kotlin/bench/Workload.kt')
s=f.read_text().replace('private val grid = mode == "grid" || mode == "defer"', 'private val grid = true')
s=s.replace('Modifier.size(60.dp).graphicsLayer()', 'Modifier.size(1.dp).graphicsLayer()')
s=s.replace('ImageComposeScene(412, 924','ImageComposeScene(8, 8')
start=s.index('        if (grid) {')
end=s.index('    private var time =')
s=s[:start]+'''        val phase = tick.intValue
        Box {
            repeat(96) { i ->
                rows++
                if (mode == "direct") {
                    AsyncImage(model = models[i], contentDescription = null, modifier = tile,
                        transform = AsyncImagePainter.DefaultTransform, onState = null)
                } else {
                    AsyncImage(model = models[i], contentDescription = null, modifier = tile,
                        placeholder = if (mode == "both") placeholder else null,
                        onSuccess = if (mode == "both") callback else null)
                }
            }
            Spacer(Modifier.size(2.dp).background(Color.Blue.copy(alpha = .3f + .01f * (phase % 70))))
        }
    }
''' + s[end:]
s=s.replace('4800L','7680L').replace('(if (grid) 60 else 12)','96')
target=Path('src')/f
target.write_text(s)
Path('StressWorkload.kt').write_text(s)
try:
    with open('stress-build.log','w') as log:
        subprocess.run(['./gradlew','--offline','--max-workers=4','--no-configuration-cache',':desktopbench:gather'],cwd='src',stdout=log,stderr=subprocess.STDOUT,check=True)
    Path('stress.jar').write_bytes(Path(Path('src/desktopbench/build/paths.txt').read_text().split(':')[0]).read_bytes())
finally:target.write_text(f.read_text())
