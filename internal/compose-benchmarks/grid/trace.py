from setup import adb,verify
from pathlib import Path
import re,sys,subprocess
def query(f,s):
    Path('query.sql').write_text(s)
    for file,dest in [(f,'in.trace'),('query.sql','query.sql')]:
        subprocess.run(['adb','-s','emulator-5572','push',str(file),'/data/local/tmp/'+dest],check=True,capture_output=True)
    return adb('shell','cd /data/local/tmp && ./tproc -q query.sql in.trace 2>/dev/null')
if __name__=='__main__':
    verify()
    adb('push','tproc','/data/local/tmp/tproc')
    adb('shell','chmod 755 /data/local/tmp/tproc')
    for f in sorted(Path('traces').glob('*grid*')):
        print(f)
        print(query(f,"""select t.name,substr(s.name,1,30) as section,count(*) n,round(sum(s.dur)/120000.,1) us from slice s join thread_track tt on s.track_id=tt.id join thread t using(utid) join process p using(upid) where p.name like '%scrollbench%' group by 1,2 order by 4 desc limit 27;"""))
