#!/usr/bin/env python3
import argparse
import os
import platform
import shutil
import stat
import subprocess
import sys
import urllib.request
import zipfile
from pathlib import Path

ROOT = Path(__file__).resolve().parent
GRADLE_VERSION = "8.7"
GRADLE_URL = f"https://services.gradle.org/distributions/gradle-{GRADLE_VERSION}-bin.zip"

CMDLINE_TOOLS_URLS = {
    "Windows": "https://dl.google.com/android/repository/commandlinetools-win-11076708_latest.zip",
    "Linux": "https://dl.google.com/android/repository/commandlinetools-linux-11076708_latest.zip",
    "Darwin": "https://dl.google.com/android/repository/commandlinetools-mac-11076708_latest.zip",
}


def run(cmd, env=None, input_text=None, check=True):
    print(f"> {' '.join(str(c) for c in cmd)}")
    res = subprocess.run(
        cmd,
        cwd=str(ROOT),
        env=env,
        input=input_text.encode("utf-8") if input_text else None,
        check=check,
    )
    return res.returncode


def check_java():
    if shutil.which("java") is None:
        print("[ERROR] Java (JDK 17+) ne naydena v PATH.")
        sys.exit(1)


def find_android_sdk(custom_sdk=None):
    candidates = []
    if custom_sdk:
        candidates.append(Path(custom_sdk))
    for env_var in ("ANDROID_HOME", "ANDROID_SDK_ROOT"):
        val = os.environ.get(env_var)
        if val:
            candidates.append(Path(val))

    home = Path.home()
    prefix = os.environ.get("PREFIX", "")
    candidates.extend([
        ROOT / ".android-sdk",
        home / "Android" / "Sdk",
        home / "android-sdk",
        Path(os.environ.get("LOCALAPPDATA", "")) / "Android" / "Sdk",
        Path("C:/Android/Sdk"),
        Path("/opt/android-sdk"),
        Path("/usr/lib/android-sdk"),
    ])
    if prefix:
        candidates.append(Path(prefix) / "share" / "android-sdk")

    for path in candidates:
        if path and path.exists() and ((path / "platforms").exists() or (path / "cmdline-tools").exists() or (path / "platform-tools").exists()):
            return path.resolve()
    return None


def install_android_sdk():
    system = platform.system()
    url = CMDLINE_TOOLS_URLS.get(system)
    if not url:
        print(f"[ERROR] Avtoustanovka SDK ne podderzhivaetsya dlya OS: {system}")
        sys.exit(1)

    sdk_dir = ROOT / ".android-sdk"
    cmdline_latest = sdk_dir / "cmdline-tools" / "latest"
    if not cmdline_latest.exists():
        print(f"[INFO] Skachivayu Android Command-Line Tools dlya {system}...")
        sdk_dir.mkdir(parents=True, exist_ok=True)
        zip_path = sdk_dir / "cmdline-tools.zip"
        urllib.request.urlretrieve(url, zip_path)
        tmp_dir = sdk_dir / "_tmp_extract"
        if tmp_dir.exists():
            shutil.rmtree(tmp_dir)
        with zipfile.ZipFile(zip_path, "r") as zf:
            zf.extractall(tmp_dir)
        zip_path.unlink()

        extracted_root = tmp_dir / "cmdline-tools"
        cmdline_latest.parent.mkdir(parents=True, exist_ok=True)
        shutil.move(str(extracted_root), str(cmdline_latest))
        shutil.rmtree(tmp_dir)

        if system != "Windows":
            for bin_file in (cmdline_latest / "bin").glob("*"):
                bin_file.chmod(bin_file.stat().st_mode | stat.S_IEXEC)

    sdkmanager = cmdline_latest / "bin" / ("sdkmanager.bat" if system == "Windows" else "sdkmanager")
    env = os.environ.copy()
    env["ANDROID_HOME"] = str(sdk_dir)
    env["ANDROID_SDK_ROOT"] = str(sdk_dir)

    print("[INFO] Prinimayu licenzii Android SDK...")
    run([str(sdkmanager), f"--sdk_root={sdk_dir}", "--licenses"], env=env, input_text="y\n" * 15, check=False)

    print("[INFO] Ustanavlivayu platforms;android-34 i build-tools;34.0.0...")
    run([
        str(sdkmanager),
        f"--sdk_root={sdk_dir}",
        "platform-tools",
        "platforms;android-34",
        "build-tools;34.0.0",
    ], env=env)
    return sdk_dir.resolve()


def ensure_gradle():
    existing = shutil.which("gradle")
    if existing:
        return existing

    dist_dir = ROOT / ".gradle-dist"
    gradle_home = dist_dir / f"gradle-{GRADLE_VERSION}"
    gradle_bin = gradle_home / "bin" / ("gradle.bat" if platform.system() == "Windows" else "gradle")

    if not gradle_bin.exists():
        print(f"[INFO] Skachivayu Gradle {GRADLE_VERSION}...")
        dist_dir.mkdir(parents=True, exist_ok=True)
        zip_path = dist_dir / "gradle.zip"
        urllib.request.urlretrieve(GRADLE_URL, zip_path)
        with zipfile.ZipFile(zip_path, "r") as zf:
            zf.extractall(dist_dir)
        zip_path.unlink()
        if platform.system() != "Windows":
            gradle_bin.chmod(gradle_bin.stat().st_mode | stat.S_IEXEC)

    return str(gradle_bin)


def configure_local_files(sdk_dir: Path):
    escaped_sdk = str(sdk_dir).replace("\\", "\\\\")
    (ROOT / "local.properties").write_text(f"sdk.dir={escaped_sdk}\n", encoding="utf-8")

    arch = platform.machine().lower()
    if arch in ("aarch64", "arm64"):
        aapt2 = shutil.which("aapt2")
        if aapt2:
            props_path = ROOT / "gradle.properties"
            props = props_path.read_text(encoding="utf-8") if props_path.exists() else ""
            if "android.aapt2FromMavenOverride" not in props:
                props += f"\nandroid.aapt2FromMavenOverride={aapt2}\n"
                props_path.write_text(props, encoding="utf-8")


def main():
    parser = argparse.ArgumentParser(description="Avtosborka WatchShorts APK")
    parser.add_argument("--sdk", help="Put k Android SDK")
    parser.add_argument("--install-sdk", action="store_true", help="Avtomaticheski skachat Android SDK")
    parser.add_argument("--debug", action="store_true", help="Sobrat debug APK vmesto release")
    parser.add_argument("--install", action="store_true", help="Ustanovit APK na chasy cherez adb")
    args = parser.parse_args()

    check_java()

    sdk_dir = find_android_sdk(args.sdk)
    if sdk_dir is None:
        if args.install_sdk:
            sdk_dir = install_android_sdk()
        else:
            print("[ERROR] Android SDK ne nayden. Zapusti: python build.py --install-sdk")
            sys.exit(1)

    print(f"[INFO] Android SDK: {sdk_dir}")
    configure_local_files(sdk_dir)
    gradle_bin = ensure_gradle()

    env = os.environ.copy()
    env["ANDROID_HOME"] = str(sdk_dir)
    env["ANDROID_SDK_ROOT"] = str(sdk_dir)

    task = "assembleDebug" if args.debug else "assembleRelease"
    print(f"[INFO] Zapuskayu sborku ({task})...")
    run([gradle_bin, task], env=env)

    if args.debug:
        built_apk = ROOT / "app" / "build" / "outputs" / "apk" / "debug" / "app-debug.apk"
        out_apk = ROOT / "WatchShorts-debug.apk"
    else:
        built_apk = ROOT / "app" / "build" / "outputs" / "apk" / "release" / "app-release.apk"
        out_apk = ROOT / "WatchShorts-release.apk"

    if not built_apk.exists():
        print(f"[ERROR] APK ne nayden posle sborki: {built_apk}")
        sys.exit(1)

    shutil.copy2(built_apk, out_apk)
    print(f"\n[OK] Gotovo! APK sohranen: {out_apk}")

    if args.install:
        adb = shutil.which("adb") or str(sdk_dir / "platform-tools" / ("adb.exe" if platform.system() == "Windows" else "adb"))
        print("[INFO] Ustanavlivayu APK cherez ADB...")
        run([adb, "install", "-r", str(out_apk)], env=env)


if __name__ == "__main__":
    main()
