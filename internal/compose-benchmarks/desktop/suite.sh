set -eu
for spec in 'repeat main,changed,stable,early,restart,control bare 8 66 60' 'stress main,changed,stable,early,restart,control bare,direct,both 6 72 72'; do
    caffeinate -i python3 -B matrix.py $spec
done
