set -eu
python3 -B omitted.py || { tail -25 omit-build.log; exit 1; }
caffeinate -i python3 -B matrix.py omitted main,changed,restart,control omit,bare,offset,plain 6 48 40 > omitted.log 2>&1 || { tail -10 omitted.log; exit 1; }
caffeinate -i python3 -B focus.py > focus.log 2>&1 || { tail -12 focus.log; exit 1; }
tail -5 focus.log
