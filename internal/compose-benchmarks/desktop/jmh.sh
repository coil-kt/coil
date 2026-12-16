set -eu
v=$1
shift
CP=classes
for f in jmh/*.jar "$v"/*.jar; do CP="$CP:$f"; done
if [ "$v" = compile ]; then
    mkdir -p classes
    javac -processor org.openjdk.jmh.generators.BenchmarkProcessor -cp "$CP:main/*" -d classes Frames.java
else
    exec java -Djava.awt.headless=true -Xms1536m -Xmx1536m -XX:+UseG1GC -cp "$CP" org.openjdk.jmh.Main bench.Frames.frame -t 1 -foe true -prof gc -tu us "$@"
fi
