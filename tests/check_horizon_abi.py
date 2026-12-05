#!/usr/bin/env python3
"""Guard the Horizon engine's ABI availability contract.

libhorizon_android.so is bundled for arm64-v8a only (it is a 60 MB Rust engine binary
taken from the Hyper_Launcher_v3 port), while the release APK is universal. On
armeabi-v7a / x86 / x86_64 devices the library is therefore simply absent, and a
`System.loadLibrary("horizon_android")` on an `object` init block would throw
UnsatisfiedLinkError and take the whole launcher process down the moment a Horizon
version is launched. These checks keep the graceful-degradation path in place:

  * the installer reports support/availability instead of loading eagerly;
  * the launch path bail-outs run before anything native is touched;
  * the runtime spinner only offers Horizon on arm64 (or when already selected).
"""
import re
from pathlib import Path

repo = Path(__file__).resolve().parents[1]
main = repo / "app/src/main"
java = main / "java"

installer = (java / "dev/horizon/android/HorizonInstaller.kt").read_text()
utils = (java / "com/app/crutlelauncher/launch/horizon/HorizonUtils.kt").read_text()
config = (java / "com/app/crutlelauncher/ui/fragment/VersionConfigFragment.kt").read_text()

# --- the library really is arm64-only -------------------------------------------
horizon_libs = sorted(p.parent.name for p in (main / "jniLibs").glob("*/libhorizon_android.so"))
assert horizon_libs == ["arm64-v8a"], (
    f"libhorizon_android.so is bundled for {horizon_libs}; if it now ships for every ABI "
    "the arm64-only guards below (and their comments) need updating"
)

# --- installer: lazy, guarded load ---------------------------------------------
assert "System.loadLibrary" in installer, "installer no longer loads the engine at all"
# The load must live in a private helper, not in the init block that runs on first touch.
init_block = re.search(r"\binit\s*\{(.*?)\}", installer, flags=re.S)
assert init_block, "installer has no init block"
assert not re.search(r"System\.loadLibrary", init_block.group(1)), (
    "System.loadLibrary must not be called from init{} - a missing/unloadable library "
    "would throw on the caller's (UI) thread"
)
assert re.search(r"private\s+fun\s+loadLibrary\s*\(", installer), "missing guarded loadLibrary() helper"
assert "isSupportedDevice" in installer and "unavailableReason" in installer, (
    "installer must expose isSupportedDevice()/unavailableReason() for callers to report"
)
assert "ARCH_ARM64" in installer, "the support check must key off Architecture.ARCH_ARM64"
assert "isReady(home: String?)" in installer and "if (!loadLibrary()) return false" in installer, (
    "isReady() must check the load result instead of relying on init{}"
)
assert "if (!loadLibrary()) return unavailableReason()" in installer, (
    "install() must return an error string instead of crashing when the engine is missing"
)

# --- launch path: bail out before touching native code --------------------------
assert "fun isHorizonSupported(" in utils, "HorizonUtils must expose isHorizonSupported()"
launch = utils[utils.index("fun launchHorizon("):]
first_native = min(
    (pos for pos in (
        launch.find("HorizonInstaller.isReady("),
        launch.find("HorizonInstaller.install("),
        launch.find("copyEngineData("),
    ) if pos != -1),
    default=len(launch),
)
support_check = launch.find("isSupportedDevice()")
assert support_check != -1 and support_check < first_native, (
    "launchHorizon() must check isSupportedDevice() before any native install call"
)
worker = utils[utils.index("Thread {"):utils.index("Thread {") + 1500]
assert "unavailableReason()" in worker, (
    "the install worker must re-check availability so a load failure becomes a toast"
)

# --- runtime picker: do not offer an engine the device cannot run ---------------
spinner_start = config.index("val horizonRuntimeIndex")
spinner = config[spinner_start:spinner_start + 2200]
assert "HorizonUtils.isHorizonSupported()" in spinner, (
    "the Runtime spinner must only list Horizon on supported (arm64) devices"
)
assert "horizonSelected" in spinner and "|| horizonSelected" in spinner, (
    "an instance already pointing at Horizon must keep showing that choice"
)
assert "horizonRuntimeIndex >= 0 && i1 == horizonRuntimeIndex" in spinner, (
    "the spinner listener must range-check horizonRuntimeIndex: it is -1 when the entry was "
    "not added, and a plain equality match would make index -1 re-select Horizon on devices "
    "that cannot run it"
)
assert "i1 in runtimes.indices" in spinner, (
    "the spinner listener must not index runtimes with the extra trailing entries"
)

print("Horizon ABI guard passed: arm64-only library, lazy load, launch bail-out and picker gating")
