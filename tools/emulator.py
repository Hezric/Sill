# /// script
# requires-python = ">=3.11"
# dependencies = []
# ///
"""Manage a named foldable Android Virtual Device with the official SDK tools."""
import argparse
import hashlib
import json
import os
from pathlib import Path
import re
import shutil
import subprocess
import sys
import tempfile
import time
import urllib.request

PACKAGE = "moe.shizuku.privileged.api"
SCALES = {"window_animation_scale", "transition_animation_scale", "animator_duration_scale"}


def require(ok, message):
    if not ok:
        raise ValueError(message)


def unique(pairs):
    obj = dict(pairs)
    require(len(obj) == len(pairs), "duplicate JSON field")
    return obj


def fields(obj, required, optional=()):
    require(isinstance(obj, dict) and set(required) <= obj.keys() <= set(required) | set(optional),
            f"expected fields {required}, optional {optional}")


def matches(pattern, value):
    return isinstance(value, str) and re.fullmatch(pattern, value)


def validate(spec, design=None):
    fields(spec, ("schema_version", "name", "system_image", "display", "resources"),
           ("gpu", "settings", "provisions"))
    version = spec["schema_version"]
    require(type(version) is int and version == 1, "expected schema_version 1")
    require(matches(r"[A-Za-z0-9][A-Za-z0-9_-]{0,63}", spec["name"]), "invalid AVD name")
    require(matches(r"system-images;android-[1-9][0-9]*;[a-z0-9_]+;(x86_64|arm64-v8a)",
                    spec["system_image"]), "invalid system_image")
    require(spec.get("gpu", "hardware-required") == "hardware-required", "invalid gpu policy")
    d, r = spec["display"], spec["resources"]
    fields(d, ("width", "height", "density", "fold_width", "fold_height"))
    fields(r, ("min_cores", "max_cores", "min_ram_mb", "max_ram_mb", "disk_gb"))
    for key, value in (d | r).items():
        require(type(value) is int and 0 < value <= 65536, f"invalid {key}")
    require(d["fold_width"] < d["width"] and d["fold_height"] <= d["height"],
            "folded area must fit the display")
    require(r["min_cores"] <= r["max_cores"] <= 64 and
            512 <= r["min_ram_mb"] <= r["max_ram_mb"] and r["disk_gb"] <= 1024,
            "invalid resource bounds")
    if design:
        widths = re.findall(r"^QA widths: (\d+)dp / (\d+)dp$", design.read_text(encoding="utf8"), re.M)
        require(len(widths) == 1 and all(d[key] * 160 == int(dp) * d["density"]
                for key, dp in zip(("fold_width", "width"), widths[0])),
                "display must match QA widths in design document")
    items = spec.get("provisions", [])
    require(isinstance(items, list) and len(items) <= 1, "expected at most one Shizuku provision")
    for item in items:
        fields(item, ("package", "url", "sha256"))
        require(item["package"] == PACKAGE and matches(r"[0-9a-f]{64}", item["sha256"]) and
                matches(r"https://github\.com/RikkaApps/Shizuku/releases/download/"
                        r"v[0-9.]+/shizuku-[\w.-]+\.apk", item["url"]), "invalid Shizuku release")
    settings = spec.get("settings", {})
    fields(settings, (), SCALES | {"night", "font_scale"})
    for key, value in settings.items():
        if key == "night":
            require(value in ("yes", "no", "auto"), "invalid night mode")
        else:
            require(type(value) in (int, float) and
                    (0.5 <= value <= 2 if key == "font_scale" else 0 <= value <= 10),
                    f"invalid {key}")


def run(*args, stdin="", timeout=60):
    result = subprocess.run(args, input=stdin.replace("\n", os.linesep).encode("utf8"),
                            capture_output=True, timeout=timeout)
    stdout = result.stdout.replace(b"\r\r\n", b"\r\n").decode("utf8", errors="replace")
    if result.returncode:
        error = (result.stderr or result.stdout).decode("utf8", errors="replace")
        raise RuntimeError(f"{args[0]} failed: {error}")
    return stdout.replace("\r\n", "\n").replace("\r", "\n").strip()


def tool(root, folder, name):
    path = shutil.which(str(root / folder / name))
    require(path, f"missing SDK tool: {root / folder / name}")
    return path


def avd_dir(name):
    home = Path(os.getenv("ANDROID_USER_HOME", Path.home() / ".android"))
    default = Path(os.getenv("ANDROID_EMULATOR_HOME", home)) / "avd"
    base = Path(os.getenv("ANDROID_AVD_HOME", default))
    index = base / (name + ".ini")
    if index.exists():
        path = read_ini(index).get("path")
        require(path and Path(path).is_absolute(), "invalid AVD index path")
        return Path(path)
    return base / (name + ".avd")


def read_ini(path):
    return {k.strip(): v.strip() for line in path.read_text(encoding="utf8").splitlines()
            if "=" in line for k, v in [line.split("=", 1)]}


def image_config(config, image):
    relative = Path(*image.split(";"))
    values = read_ini(config)
    require(values.get("image.sysdir.1", "").replace("\\", "/").rstrip("/") == relative.as_posix(),
            "AVD image differs; choose a new name")
    return values


def geometry(spec):
    d = spec["display"]
    return {
        # The generic hinge reports CLOSED without switching physical displays on API 35.
        "hw.device.name": "pixel_fold",
        "hw.lcd.width": d["width"], "hw.lcd.height": d["height"], "hw.lcd.density": d["density"],
        "skin.name": f"{d['width']}x{d['height']}", "skin.path": "_no_skin",
        "hw.displayRegion.0.1.width": d["fold_width"], "hw.displayRegion.0.1.height": d["fold_height"],
        "hw.displayRegion.0.1.xOffset": 0, "hw.displayRegion.0.1.yOffset": 0,
        "hw.sensor.hinge": "yes", "hw.sensor.hinge.count": 1, "hw.sensor.hinge.type": 1,
        "hw.sensor.hinge.sub_type": 0, "hw.sensor.hinge.ranges": "0-180",
        "hw.sensor.hinge.defaults": 180, "hw.sensor.hinge.areas": "50-0",
        "hw.sensor.posture_list": "1,2,3",
        "hw.sensor.hinge_angles_posture_definitions": "0-30,30-150,150-180",
        "hw.sensor.hinge.fold_to_displayRegion.0.1_at_posture": 1,
    }


def check_fold_profile(values):
    # The SDK also writes resizable.config=1 on a fresh, fixed-size foldable.
    for key, value in values.items():
        if key.startswith("hw.sensor.hinge.resizable."):
            require(key == "hw.sensor.hinge.resizable.config" and value == "1",
                    "conflicting resizable hinge profile; choose a new name")
    if "hw.device.name" in values or values.get("hw.sensor.hinge") in ("yes", "true"):
        require(values.get("hw.device.name") == "pixel_fold",
                "incompatible foldable profile; choose a new name")


def check_fold_states(output):
    # A rewritten config.ini cannot replace the state map in existing guest data.
    states = dict(re.findall(r"identifier=(\d+),\s*name='([^']+)'", output))
    require(states.get("0") == "CLOSED" and states.get("2") == "OPENED",
            "incompatible API 35 fold states; choose a new name")


def configure(root, spec, directory, cores, memory, gpu):
    image = spec["system_image"]
    relative = Path(*image.split(";"))
    config = directory / "config.ini"
    bins = root / "cmdline-tools/latest/bin"
    if not bins.is_dir():
        versions = [p for p in bins.parent.iterdir() if re.fullmatch(r"\d+(\.\d+)*", p.name)]
        require(versions, "install Android SDK command-line tools")
        bins = max(versions, key=lambda p: tuple(map(int, p.name.split(".")))) / "bin"
    if not (root / relative / "package.xml").exists():
        run(tool(bins, "", "sdkmanager"), f"--sdk_root={root}", image, timeout=1200)
    existing = config.exists()
    if not existing:
        directory.parent.mkdir(parents=True, exist_ok=True)
        run(tool(bins, "", "avdmanager"), "create", "avd", "-n", spec["name"],
            "-k", image, "-p", directory, stdin="no\n")
    values = image_config(config, image)
    if existing:
        check_fold_profile(values)
    values.update(geometry(spec))
    values.update({
        "hw.cpu.ncore": cores, "hw.ramSize": memory,
        "disk.dataPartition.size": f"{spec['resources']['disk_gb']}G",
        "hw.gpu.enabled": "yes", "hw.gpu.mode": gpu,
    })
    atomic_write(config, "".join(f"{k}={v}\n" for k, v in values.items()).encode())


def atomic_write(path, data):
    with tempfile.NamedTemporaryFile(dir=path.parent, delete=False) as tmp:
        temp = Path(tmp.name)
        try:
            tmp.write(data)
            tmp.close()
            temp.replace(path)
        finally:
            temp.unlink(missing_ok=True)


def named(adb, serial, name):
    return adb("-s", serial, "emu", "avd", "name").splitlines() in ([name], [name, "OK"])


def find(adb, name):
    devices = re.findall(r"^(emulator-\d+)\s+device\b", adb("devices"), re.M)
    found = [s for s in devices if named(adb, s, name)]
    require(len(found) <= 1, f"multiple instances of {name}")
    return found[0] if found else None


def down(adb, name):
    serial = find(adb, name)
    if serial:
        require(named(adb, serial, name), "AVD changed before shutdown")
        adb("-s", serial, "emu", "kill")


def renderer(dump, hardware=None):
    lines = re.findall(r"^[ \t]*GLES:[ \t]*(.+)$", dump, re.M)
    require(len(lines) == 1, "missing or ambiguous SurfaceFlinger GLES renderer")
    parts = lines[0].split(",", 2)
    require(len(parts) >= 2 and parts[1].strip().lower() not in ("", "unknown", "null", "none"),
            "unknown GLES renderer")
    if hardware:
        gpu = read_ini(hardware)
        require(gpu.get("hw.gpu.enabled") == "true" and gpu.get("hw.gpu.mode") == "host",
                "hardware GPU required: expected enabled=true and mode=host in hardware-qemu.ini")
        require(not re.search("lavapipe|swiftshader|llvmpipe|softpipe|software|basic render", lines[0], re.I),
                f"software GPU rejected: {lines[0]}")
    return parts[1].strip()


class ReleaseRedirect(urllib.request.HTTPRedirectHandler):
    def redirect_request(self, req, fp, code, msg, headers, newurl):
        require(newurl.startswith("https://release-assets.githubusercontent.com/"),
                "unexpected release redirect")
        return super().redirect_request(req, fp, code, msg, headers, newurl)


def download(url):
    with urllib.request.build_opener(ReleaseRedirect).open(url, timeout=90) as response:
        return response.read(64 * 1024 * 1024)


def fetch(item, cache):
    cache.mkdir(parents=True, exist_ok=True)
    path = cache / (item["sha256"] + ".apk")
    if path.is_file() and hashlib.sha256(path.read_bytes()).hexdigest() == item["sha256"]:
        return path
    data = download(item["url"])
    require(hashlib.sha256(data).hexdigest() == item["sha256"], "Shizuku SHA-256 mismatch")
    atomic_write(path, data)
    return path


def starter(paths, image):
    base = re.search(r"(?m)^package:(/data/app/(?:[~\w+=-]+/)?"
                     + re.escape(PACKAGE) + r"-[\w+=-]+)/base\.apk$", paths)
    require(base, "cannot locate Shizuku base APK")
    abi = "arm64" if image.endswith(";arm64-v8a") else "x86_64"
    return f"{base[1]}/lib/{abi}/libshizuku.so"


def running(shell):
    return bool(re.fullmatch(r"\d+(?: \d+)*", shell("pidof shizuku_server || true")))


def provision(spec, device, shell, args):
    for key, value in spec.get("settings", {}).items():
        if key == "night":
            shell("cmd", "uimode", "night", value)
        else:
            shell("settings", "put", "global" if key in SCALES else "system", key, str(value))
    for item in spec.get("provisions", []):
        device("install", "-r", fetch(item, args.cache_dir))
        if not running(shell):
            shell(starter(shell("pm", "path", PACKAGE), spec["system_image"]))
            for _ in range(30):
                if running(shell):
                    break
                time.sleep(1)
            else:
                raise RuntimeError("Shizuku did not start")
    if args.apk:
        device("install", "-r", args.apk.resolve(strict=True))


def operate(spec, args, root, adb):
    name = spec["name"]
    if args.command == "down":
        return down(adb, name)
    directory = avd_dir(name)
    up = args.command == "up"
    serial = find(adb, name)
    reused = bool(serial)
    result = dict(avd=name, serial=serial, gpu_renderer=None, shizuku_running=False)
    if not up and not serial:
        return result
    process = None
    try:
        if up:
            r = spec["resources"]
            cores = args.cores if args.cores is not None else r["min_cores"]
            memory = args.memory if args.memory is not None else r["min_ram_mb"]
            require(r["min_cores"] <= cores <= r["max_cores"], "cores outside spec")
            require(r["min_ram_mb"] <= memory <= r["max_ram_mb"], "memory outside spec")
            require(args.port is None or (5554 <= args.port <= 5682 and args.port % 2 == 0),
                    "expected even console port 5554..5682")
            if serial:
                require(not args.port or serial == f"emulator-{args.port}", "unexpected emulator port")
                config = image_config(directory / "config.ini", spec["system_image"])
                check_fold_profile(config)
                require(all(config.get(key) == str(value) for key, value in geometry(spec).items()),
                        "running AVD display differs; stop it before syncing")
            else:
                exe = tool(root, "emulator", "emulator")
                gpu = "software" if args.allow_software_gpu else "host"
                configure(root, spec, directory, cores, memory, gpu)
                cmd = [exe, "-avd", name, "-gpu", gpu, "-cores", str(cores), "-memory", str(memory),
                       "-no-audio", "-no-snapshot-load", "-no-snapshot-save"]
                if not args.window:
                    cmd.append("-no-window")
                if args.port:
                    cmd.extend(["-port", str(args.port)])
                process = subprocess.Popen(cmd, stdin=subprocess.DEVNULL, stdout=subprocess.DEVNULL,
                                           stderr=subprocess.DEVNULL)
            deadline = time.monotonic() + 240
            while time.monotonic() < deadline:
                if process and process.poll() is not None:
                    raise RuntimeError("emulator exited during boot")
                if not serial:
                    candidate = find(adb, name)
                    if candidate and args.port:
                        require(candidate == f"emulator-{args.port}", "unexpected emulator port")
                    serial = candidate
                if serial and adb("-s", serial, "shell", "getprop", "sys.boot_completed") == "1":
                    require(named(adb, serial, name), "AVD changed during boot")
                    break
                time.sleep(2)
            else:
                raise RuntimeError(f"{name} boot timed out")
            result.update(serial=serial, reused=reused)

        def device(*parts):
            return adb("-s", serial, *parts)

        def shell(*parts):
            return device("shell", *parts)

        hardware = directory / "hardware-qemu.ini" if up and not args.allow_software_gpu else None
        result["gpu_renderer"] = renderer(shell("dumpsys", "SurfaceFlinger"), hardware)
        if up:
            if spec["system_image"].split(";")[1] == "android-35":
                check_fold_states(shell("cmd", "device_state", "print-states"))
            provision(spec, device, shell, args)
        result["shizuku_running"] = running(shell)
        return result
    except BaseException:
        if process and process.poll() is None:
            try:
                if serial and named(adb, serial, name):
                    adb("-s", serial, "emu", "kill")
                    try:
                        process.wait(timeout=10)
                    except subprocess.TimeoutExpired:
                        pass
            finally:
                if process.poll() is None:
                    process.terminate()
                    process.wait(timeout=10)
        raise


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    commands = parser.add_subparsers(dest="command", required=True)
    for name in ("validate", "up", "status", "down"):
        sub = commands.add_parser(name)
        sub.add_argument("spec", type=Path)
        if name == "validate":
            sub.add_argument("--design-md", type=Path)
            continue
        sub.add_argument("--sdk", default=os.getenv("ANDROID_SDK_ROOT") or os.getenv("ANDROID_HOME"))
        if name != "down":
            sub.add_argument("--json", action="store_true")
        if name == "up":
            for option in ("cores", "memory", "port"):
                sub.add_argument("--" + option, type=int)
            sub.add_argument("--window", action=argparse.BooleanOptionalAction, default=False)
            sub.add_argument("--allow-software-gpu", action="store_true")
            sub.add_argument("--apk", type=Path)
            sub.add_argument("--cache-dir", type=Path, default=Path.home() / ".cache/sill")
    args = parser.parse_args()
    try:
        spec = json.loads(args.spec.read_text(encoding="utf8"), object_pairs_hook=unique)
        validate(spec, getattr(args, "design_md", None))
        if args.command == "validate":
            print("Valid:", spec["name"])
            return
        require(args.sdk, "set --sdk, ANDROID_SDK_ROOT or ANDROID_HOME")
        root = Path(args.sdk).resolve(strict=True)
        os.environ.update(ANDROID_HOME=str(root), ANDROID_SDK_ROOT=str(root))
        adb = tool(root, "platform-tools", "adb")
        result = operate(spec, args, root, lambda *parts: run(adb, *parts))
        if result:
            print(json.dumps(result) if args.json else " ".join(f"{k}={v}" for k, v in result.items()))
    except (OSError, ValueError, RuntimeError, subprocess.SubprocessError) as exc:
        parser.error(str(exc))


if __name__ == "__main__":
    main()
