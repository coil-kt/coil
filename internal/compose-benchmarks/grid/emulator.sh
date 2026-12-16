set -eu
cd "$(dirname "$0")"
export ANDROID_AVD_HOME="$PWD/avds"
mkdir -p avds/Grid37.avd
printf 'avd.ini.encoding=UTF-8\npath=%s/Grid37.avd\ntarget=android-37\n' "$ANDROID_AVD_HOME" > avds/Grid37.ini
cat > avds/Grid37.avd/config.ini <<'END'
AvdId=Grid37
avd.ini.displayname=Grid37
abi.type=arm64-v8a
hw.cpu.arch=arm64
hw.cpu.ncore=4
hw.device.name=pixel_10
hw.device.manufacturer=Google
hw.ramSize=3072
hw.lcd.density=420
hw.lcd.width=1080
hw.lcd.height=2424
hw.lcd.vsync=60
hw.gpu.enabled=yes
hw.gpu.mode=host
hw.keyboard=yes
hw.mainKeys=no
hw.camera.back=none
hw.camera.front=none
disk.dataPartition.size=6G
image.sysdir.1=system-images/android-37.0/default/arm64-v8a/
tag.id=default
tag.display=Default
skin.path=_no_skin
vm.heapSize=384
END
exec "$ANDROID_HOME/emulator/emulator" -avd Grid37 -port 5572 -no-window -no-audio -no-boot-anim -no-snapshot -no-metrics -gpu host -cores 4 -memory 3072 > emulator.log 2>&1
