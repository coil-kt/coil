from pathlib import Path
import os,json
from setup import verify,adb
from macro import run
verify()
for i,vs in enumerate([['main','combined'],['combined','main'],['main','combined'],['combined','main']],1):
    for v in vs:
        run(i,v,'grid',2)
