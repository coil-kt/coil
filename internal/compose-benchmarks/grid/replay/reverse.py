from setup import verify
from macro import run
verify()
for i,vs in enumerate([['combined','main'],['main','combined'],['combined','main'],['main','combined']],5):
    for v in vs:
        run(i,v,'grid',2)
