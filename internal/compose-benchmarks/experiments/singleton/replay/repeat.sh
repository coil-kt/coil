set -eu
bash build.sh before after
caffeinate -i python3 -B run.py
python3 analyze.py
