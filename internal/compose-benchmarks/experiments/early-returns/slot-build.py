from pathlib import Path
import shutil
name='SubcomposeAsyncImage.kt'
module=Path('src/coil-compose-core/src/commonMain/kotlin/coil3/compose')
original=Path(name).read_text()
s=(module/name).read_text()
assert 'return@content' in s
func=s[s.index('@Stable\nprivate fun contentOf'):s.index('@Poko\nprivate class Real')].replace('fun contentOf(', 'fun guardedContentOf(')
(module/name).write_text(original+'\n'+func+Path('SlotProbe.txt').read_text())
shutil.copy('SlotActivity.kt','src/scrolltest/src/main/kotlin/scroll/bench/PreviewActivity.kt')
