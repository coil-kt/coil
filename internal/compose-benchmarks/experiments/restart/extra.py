from pathlib import Path
p=Path('src/scrolltest/src/main/kotlin/scroll/bench/MainActivity.kt')
s=Path('MainActivity.kt').read_text()
s=s.replace('        val onSuccess:', '''        val fixedSlot: @Composable SubcomposeAsyncImageScope.(AsyncImagePainter.State.Success) -> Unit = {
            slots++
            SubcomposeAsyncImageContent()
        }
        val onSuccess:''')
s=s.replace('                        val start = System.nanoTime()', '''                        val model = if (mode == "rebuilt") models[i].newBuilder().build() else models[i]
                        val start = System.nanoTime()''').replace('model = models[i]', 'model = model').replace('"sub", "subplain" ->', '"sub", "subplain", "stable" ->').replace('success = { slots++; SubcomposeAsyncImageContent() },','success = fixedSlot,')
p.write_text(s)
Path('ExtraActivity.kt').write_text(s)
