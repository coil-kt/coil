"""Run only on a disposable API 34 emulator. Reinstalls the private benchmark package."""
import hashlib
import json
import os
import subprocess
import zipfile
from pathlib import Path

PACKAGE = "coil3.benchmark.app"
RESULT = f"/sdcard/Android/data/{PACKAGE}/files/result.json"
OUT = Path("build/benchmarks")


def adb(*args, timeout=60):
    return subprocess.check_output(["adb", *args], text=True, timeout=timeout).strip()


def install(apk):
    if adb("shell", "pm", "list", "packages", PACKAGE) == f"package:{PACKAGE}":
        adb("uninstall", PACKAGE)
    print("Installing", apk.name, flush=True)
    adb("install", str(apk))
    receiver = "androidx.profileinstaller.ProfileInstallReceiver"
    status = adb("shell", "am", "broadcast", "-a", "androidx.profileinstaller.action.INSTALL_PROFILE",
                 "-n", f"{PACKAGE}/{receiver}")
    if not status.endswith("result=1"):
        raise RuntimeError(status)
    adb("shell", "am", "force-stop", PACKAGE)
    status = adb("shell", "cmd", "package", "compile", "-f", "-m", "speed-profile", PACKAGE)
    if "Success" not in status or "speed-profile" not in adb("shell", "dumpsys", "package", PACKAGE):
        raise RuntimeError(f"Profile compilation failed: {status}")


def launch(ui):
    adb("shell", "am", "force-stop", PACKAGE)
    adb("shell", "rm", "-f", RESULT)
    adb("shell", "am", "start", "-W", "-n", f"{PACKAGE}/.MainActivity",
        "--ez", "compose", str(ui == "compose").lower())
    raw = adb("shell", f"until test -s {RESULT}; do sleep 0.25; done; cat {RESULT}")
    sample = json.loads(raw)
    frames = sample["frames"]
    if (sample["steps"] != 120 or len(frames) < 60 or sample["loaded"] < 40
            or len(sample["uiNs"]) != len(frames) or min(sample["uiNs"]) < 0
            or min(sample[k] for k in ("creationNs", "creationCpuNs", "initialPssKb", "finalPssKb", "peakRssKb")) <= 0
            or any(min(frame) <= 0 for frame in frames)):
        raise ValueError(sample)
    return sample


def verify(side):
    hashes = {}
    for mode in ("on", "off"):
        apk = OUT / f"{side}-{mode}.apk"
        with zipfile.ZipFile(apk) as z:
            hashes[mode] = {n: hashlib.sha256(z.read(n)).hexdigest() for n in z.namelist()
                            if n.endswith(".dex") or n == "assets/dexopt/baseline.prof"}
    on, off = (hashes[mode].copy() for mode in ("on", "off"))
    if on.pop("assets/dexopt/baseline.prof") == off.pop("assets/dexopt/baseline.prof"):
        raise RuntimeError("Removing Coil rules did not change the packaged baseline profile")
    if not on or on != off:
        raise RuntimeError("The profile control must have identical DEX")
    return hashes


def schedule(order):
    # Keep A and B adjacent for each profile. Mirror the entire block to balance drift.
    sides = ["base", "candidate"]
    profiles = ["on", "off"]
    if order % 2:
        sides.reverse()
    if order % 4 >= 2:
        profiles.reverse()
    block = [(s, p) for p in profiles for s in sides]
    for index, (side, profile) in enumerate(block + block[::-1]):
        first = 0 if index < len(block) else 3
        yield side, profile, range(first, first + 3)


def main():
    if adb("shell", "getprop", "ro.kernel.qemu") != "1":
        raise RuntimeError("A disposable emulator is required")
    sides = ["base", "candidate"]
    identity = {s: {"sha": (OUT / f"{s}.sha").read_text().strip(), "hashes": verify(s)} for s in sides}
    if identity["base"]["sha"] == identity["candidate"]["sha"] and identity["base"] != identity["candidate"]:
        raise RuntimeError("Same-commit builds differ")
    identity["device"] = adb("shell", "getprop", "ro.build.fingerprint")
    (OUT / "identity.json").write_text(json.dumps(identity, indent=2))
    print(identity, flush=True)
    runner = int(os.environ.get("RUNNER_INDEX", 0))
    with (OUT / "samples.jsonl").open("w") as output:
        for pair in range(int(os.environ.get("PAIRS", 4))):
            order = pair + runner
            for side, mode, trials in schedule(order):
                install(OUT / f"{side}-{mode}.apk")
                for trial in trials:
                    uis = ("views", "compose")
                    for ui in (reversed(uis) if (trial + order) % 2 else uis):
                        sample = launch(ui)
                        sample.update(runner=runner, pair=pair, side=side, profile=mode, ui=ui, trial=trial)
                        print(json.dumps(sample), file=output, flush=True)
                        print(pair, side, mode, ui, trial, len(sample["frames"]), sample["creationNs"],
                              sample["finalPssKb"], flush=True)


if __name__ == "__main__":
    try:
        main()
    except Exception:
        print(adb("logcat", "-d", "-t", "100", "AndroidRuntime:E", "*:S"))
        raise
