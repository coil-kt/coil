set -eu
export LC_ALL=C
for v in before after; do
  "$ANDROID_HOME/build-tools/37.0.0/dexdump" -d "$v.apk" | awk '/^Class #[0-9]+/{inside=0} /Class descriptor  .*Lwu;/{inside=1} inside&&/    #[0-9]+ .*\(in Lwu;\)/{show=0} inside&&/name +: .D./{show=1} inside&&show{print}' > "reports/$v/optimized.txt"
done
