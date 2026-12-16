set -eu
javac -proc:none -cp 'classes:main/*' -d classes Matched.java
caffeinate -i python3 -B matched.py > matched.log 2>&1 || { tail -25 matched.log; for t in matched/*.log; do tail -4 "$t"; done; exit 1; }
tail -10 matched.log
