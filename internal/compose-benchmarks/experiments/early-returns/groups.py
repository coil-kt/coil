from pathlib import Path
import re,sys
for v in sys.argv[1:]:
 print(v)
 for fn in ('coil3.compose.internal.UtilsKt','coil3.compose.SubcomposeAsyncImageKt'):
  file=Path('reports')/v/(fn+'.txt')
  if not file.exists():continue
  for method in file.read_text().split('\n\n'):
    if 'runtime/Composer' not in method or 'Code:' not in method:continue
    print(method.split('(')[0].split()[-1],len(method.splitlines()),' '.join(re.findall(r'Composer\.(startReplaceGroup|endReplaceGroup|startRestartGroup|endRestartGroup|updateRememberedValue|consume|rememberedValue):',method)).replace('startReplaceGroup','+').replace('endReplaceGroup','-').replace('rememberedValue','get').replace('updateRememberedValue','put'))
