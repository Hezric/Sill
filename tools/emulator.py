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
NAME_PATTERN = r"[A-Za-z0-9][A-Za-z0-9_-]{0,63}"
SUFFIX_PATTERN = re.compile(r"(?i)(?:qa|ui|fold[\w-]*)$")
PROJECT_NAME_FILE = "qa/project-name"
POPEN = subprocess.Popen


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


def project_root(path=None):
    if path is None:
        root = Path.cwd().resolve()
    else:
        candidate = Path(path).resolve()
        if candidate.name == "emulator.json" and candidate.parent.name == "qa":
            return candidate.parents[1]
        root = candidate.parent if candidate.is_file() or (
            not candidate.exists() and candidate.suffix) else candidate
    markers = (".git", PROJECT_NAME_FILE, "qa/emulator.json")
    if any((root / marker).exists() for marker in markers):
        return root
    for parent in root.parents:
        if any((parent / marker).exists() for marker in markers):
            return parent
    return root


def read_project_declaration(root):
    path = Path(root) / PROJECT_NAME_FILE
    if not path.is_file():
        return None
    lines = path.read_text(encoding="utf8").splitlines()
    require(len(lines) == 1 and lines[0] == lines[0].strip() and matches(NAME_PATTERN, lines[0]),
            f"invalid {PROJECT_NAME_FILE}: expected one project name")
    return lines[0]


def git_origin_name(root):
    root = Path(root)
    if not (root / ".git").exists():
        return None
    try:
        result = subprocess.run(
            ["git", "-C", str(root), "config", "--get", "remote.origin.url"],
            capture_output=True, text=True, encoding="utf8", errors="replace", timeout=10)
    except (OSError, subprocess.SubprocessError):
        return None
    if result.returncode != 0 or not result.stdout.strip():
        return None
    urls = [line.strip() for line in result.stdout.splitlines() if line.strip()]
    require(len(urls) == 1, "ambiguous Git origin URL")
    leaf = re.split(r"[/\\:]", urls[0].rstrip("/\\"))[-1]
    require(leaf, "invalid Git origin URL")
    return leaf[:-4] if leaf.endswith(".git") else leaf


def validate_project_name(name):
    require(matches(NAME_PATTERN, name), f"invalid project name: {name!r}")
    require(not SUFFIX_PATTERN.search(name),
            f"project name {name!r} must not use a QA/UI/Fold suffix")


def canonical_project_name(path=None, explicit=None):
    if explicit is not None:
        validate_project_name(explicit)
        return explicit
    root = project_root(path)
    sources = {}
    declared = read_project_declaration(root)
    if declared is not None:
        sources["project declaration"] = declared
    origin = git_origin_name(root)
    if origin is not None:
        sources["Git origin"] = origin
    require(sources,
            f"cannot determine canonical project name for {root}; pass --expected-name, "
            f"add {PROJECT_NAME_FILE}, or configure remote.origin.url")
    names = set(sources.values())
    require(len(names) == 1,
            "project name sources disagree: "
            + ", ".join(f"{key}={value!r}" for key, value in sources.items()))
    name = names.pop()
    validate_project_name(name)
    return name


def expected_project_name(spec_path=None):
    return canonical_project_name(spec_path)


def validate_name(name, expected_name):
    validate_project_name(expected_name)
    require(name == expected_name,
            f"AVD name {name!r} must exactly match project name {expected_name!r}")


def validate(spec, design=None, expected_name=None):
    fields(spec, ("schema_version", "name", "system_image", "display", "resources"),
           ("gpu", "settings", "provisions"))
    version = spec["schema_version"]
    require(type(version) is int and version == 1, "expected schema_version 1")
    require(matches(NAME_PATTERN, spec["name"]), "invalid AVD name")
    validate_name(spec["name"],
                  expected_name if expected_name is not None else canonical_project_name())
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
            "AVD image differs; delete and recreate the AVD")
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
                    "conflicting resizable hinge profile; delete and recreate the AVD")
    require(values.get("hw.device.name") == "pixel_fold",
            "incompatible foldable profile; delete and recreate the AVD")


def fold_state_pairs(output):
    return re.findall(r"identifier=(\d+),\s*name='([^']+)'", output)


def check_fold_states(output):
    # A rewritten config.ini cannot replace the state map in existing guest data.
    pairs = fold_state_pairs(output)
    states = dict(pairs)
    require(len(pairs) == len(states),
            "ambiguous API 35 fold state map; delete and recreate the AVD")
    require(states.get("0") == "CLOSED" and states.get("2") == "OPENED"
            and list(states.values()).count("CLOSED") == 1
            and list(states.values()).count("OPENED") == 1,
            "incompatible API 35 fold states; delete and recreate the AVD")
    return states


def check_fold_state(output, states=None):
    text = output.strip()
    if re.fullmatch(r"\d+", text):
        states = {"0": "CLOSED", "2": "OPENED"} if states is None else states
        identifier = text
        name = states.get(identifier)
        require(name is not None, "unknown device posture identifier")
    else:
        pairs = fold_state_pairs(text)
        require(len(pairs) == 1, "missing or ambiguous device posture")
        identifier, name = pairs[0]
        if states is not None:
            require(states.get(identifier) == name, "device posture disagrees with state map")
    require((identifier, name) in (("0", "CLOSED"), ("2", "OPENED")),
            "incompatible device posture; expected CLOSED=0 or OPENED=2")
    return identifier, name


def display_records(dump):
    records = []
    marker = "DisplayDeviceInfo{"
    position = 0
    while True:
        start = dump.find(marker, position)
        if start < 0:
            return records
        cursor = start + len(marker)
        depth = 1
        while cursor < len(dump) and depth:
            if dump[cursor] == "{":
                depth += 1
            elif dump[cursor] == "}":
                depth -= 1
            cursor += 1
        require(depth == 0, "unterminated display device info")
        records.append(dump[start + len(marker):cursor - 1])
        position = cursor


def check_displays(dump):
    records = display_records(dump)
    require(records, "missing display device info")
    active = 0
    for record in records:
        state = re.search(r"\bstate(?:\s*=\s*|\s+)([A-Z][A-Z_]*)\b", record)
        kind = re.search(r"\btype(?:\s*=\s*|\s+)([A-Z][A-Z_]*)\b", record)
        require(state and kind, "incomplete display device info")
        if kind.group(1) != "VIRTUAL" and state.group(1) == "ON":
            active += 1
    require(active == 1, "expected exactly one active physical display")


def check_wm_size(output, display, state=None):
    require(not re.search(r"(?m)^\s*Override size:", output),
            "display size override is active")
    sizes = re.findall(r"(?m)^\s*Physical size:\s*(\d+)x(\d+)\s*$", output)
    require(len(sizes) == 1, "missing or ambiguous physical display size")
    size = tuple(map(int, sizes[0]))
    folded = (display["fold_width"], display["fold_height"])
    opened = (display["width"], display["height"])
    if state is None:
        require(size in (folded, opened), "physical display size does not match spec")
    elif state[0] == "0":
        require(size == folded, "folded display size does not match spec")
    else:
        require(size == opened, "unfolded display size does not match spec")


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


def adb_devices(adb):
    states = {}
    for line in adb("devices").splitlines():
        match = re.match(r"^(emulator-\d+)\s+(\S+)\s*$", line.strip())
        if match:
            states[match.group(1)] = match.group(2)
    return states


def find_online(adb, name):
    states = adb_devices(adb)
    found = [serial for serial, state in states.items()
             if state == "device" and named(adb, serial, name)]
    require(len(found) <= 1, f"multiple instances of {name}")
    return found[0] if found else None


def find(adb, name):
    states = adb_devices(adb)
    found = [serial for serial, state in states.items()
             if state == "device" and named(adb, serial, name)]
    require(len(found) <= 1, f"multiple instances of {name}")
    if found:
        return found[0]
    unsettled = [f"{serial} {state}" for serial, state in states.items() if state != "device"]
    require(not unsettled,
            f"cannot confirm AVD {name}: emulator device state is " + ", ".join(unsettled))
    return None


def process_alive(pid):
    if pid is None:
        return False
    pid = int(pid)
    if os.name == "nt":
        import ctypes
        PROCESS_QUERY_LIMITED_INFORMATION = 0x1000
        STILL_ACTIVE = 259
        kernel32 = ctypes.windll.kernel32
        handle = kernel32.OpenProcess(PROCESS_QUERY_LIMITED_INFORMATION, False, pid)
        if not handle:
            return kernel32.GetLastError() == 5
        try:
            exit_code = ctypes.c_ulong()
            return bool(kernel32.GetExitCodeProcess(handle, ctypes.byref(exit_code))
                        and exit_code.value == STILL_ACTIVE)
        finally:
            kernel32.CloseHandle(handle)
    try:
        os.kill(pid, 0)
    except ProcessLookupError:
        return False
    except PermissionError:
        return True
    return True


def terminate_process(process, timeout=10):
    if process is None or process.poll() is not None:
        return
    if os.name == "nt" and isinstance(process, POPEN):
        subprocess.run(["taskkill", "/PID", str(process.pid), "/T", "/F"],
                       capture_output=True, timeout=timeout)
        try:
            process.wait(timeout=timeout)
        except subprocess.TimeoutExpired:
            process.kill()
            process.wait(timeout=timeout)
        return
    process.terminate()
    try:
        process.wait(timeout=timeout)
    except subprocess.TimeoutExpired:
        process.kill()
        process.wait(timeout=timeout)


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
                result["pid"] = process.pid
            deadline = time.monotonic() + 240
            while time.monotonic() < deadline:
                if process and process.poll() is not None:
                    raise RuntimeError("emulator exited during boot")
                if not serial:
                    candidate = find_online(adb, name)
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
            check_displays(shell("dumpsys", "display"))
            state = None
            if spec["system_image"].split(";")[1] == "android-35":
                states = check_fold_states(shell("cmd", "device_state", "print-states"))
                state = check_fold_state(shell("cmd", "device_state", "print-state"), states)
            check_wm_size(shell("wm", "size"), spec["display"], state)
            provision(spec, device, shell, args)
        result["shizuku_running"] = running(shell)
        return result
    except BaseException:
        if process is not None:
            try:
                if not serial:
                    try:
                        serial = find_online(adb, name)
                    except Exception:
                        serial = None
                if serial and named(adb, serial, name):
                    adb("-s", serial, "emu", "kill")
                    if process.poll() is None:
                        try:
                            process.wait(timeout=10)
                        except subprocess.TimeoutExpired:
                            pass
            finally:
                terminate_process(process)
        raise


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    commands = parser.add_subparsers(dest="command", required=True)
    for name in ("validate", "up", "status", "down"):
        sub = commands.add_parser(name)
        sub.add_argument("spec", type=Path)
        sub.add_argument("--expected-name")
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
        expected_name = canonical_project_name(args.spec, args.expected_name)
        validate(spec, getattr(args, "design_md", None), expected_name)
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
