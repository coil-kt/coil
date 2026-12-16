set -eu
mkdir -p jmh
for item in org/openjdk/jmh/jmh-core/1.37/jmh-core-1.37 org/openjdk/jmh/jmh-generator-annprocess/1.37/jmh-generator-annprocess-1.37 net/sf/jopt-simple/jopt-simple/5.0.4/jopt-simple-5.0.4 org/apache/commons/commons-math3/3.6.1/commons-math3-3.6.1; do
    url=https://repo.maven.apache.org/maven2/$item.jar
    path=jmh/${item##*/}.jar
    curl --proto '=https' -fsS --retry 2 --max-time 25 "$url" -o "$path"
    sum=$(curl --proto '=https' -fsS --max-time 15 "$url.sha1")
    echo "$sum  $path" | shasum -c -
done
shasum -a256 jmh/*.jar
