# /// script
# requires-python = ">=3.11"
# dependencies = []
# ///
"""Run the four-form foldable UI geometry gate against an unsigned Android APK."""
import argparse
import base64
import hashlib
import json
import os
from pathlib import Path
import re
import secrets
import shutil
import struct
import subprocess
import sys
import tempfile
import time
import zipfile
import zlib

ROOT = Path(__file__).resolve().parents[1]
TOOLS = ROOT / "tools"
if str(TOOLS) not in sys.path:
    sys.path.insert(0, str(TOOLS))
import emulator as emu

EMULATOR = TOOLS / "emulator.py"
SIGNER = TOOLS / "UiGateSigner.java"
INSTRUMENTATION = ROOT / "instrumentation"
CELL_NAMES = ("cover-light", "cover-dark", "inner-light", "inner-dark")
CELL_SHAPES = (
    ("cover-light", "CLOSED", False),
    ("cover-dark", "CLOSED", True),
    ("inner-light", "OPENED", False),
    ("inner-dark", "OPENED", True),
)
PACKAGE_PATTERN = re.compile(r"^[A-Za-z_][A-Za-z0-9_]*(?:\.[A-Za-z_][A-Za-z0-9_]*)+$")
NAME_PATTERN = re.compile(r"^[A-Za-z0-9][A-Za-z0-9 _-]{0,63}$")
ANCHOR_ID_PATTERN = re.compile(r"^[a-z][a-z0-9_]*$")
PNG_SIGNATURE = b"\x89PNG\r\n\x1a\n"
STOP_TIMEOUT = 90


class GateError(Exception):
    def __init__(self, errors):
        if isinstance(errors, str):
            errors = [errors]
        self.errors = list(errors)
        super().__init__("; ".join(self.errors))


def require(ok, message):
    if not ok:
        raise ValueError(message)


def unique_pairs(pairs):
    obj = dict(pairs)
    require(len(obj) == len(pairs), "duplicate JSON field")
    return obj


def fields(obj, required, optional=()):
    require(isinstance(obj, dict), "expected JSON object")
    require(set(required) <= set(obj) <= set(required) | set(optional),
            f"expected fields {required}, optional {optional}")


def validate_scenario(data):
    fields(data, ("schema_version", "name", "target_package", "test_package",
                  "instrumentation", "activity", "anchors"), ("non_overlapping",))
    require(data["schema_version"] == 1 and type(data["schema_version"]) is int,
            "expected schema_version 1")
    require(isinstance(data["name"], str) and NAME_PATTERN.fullmatch(data["name"]),
            "invalid scenario name")
    for key in ("target_package", "test_package", "instrumentation", "activity"):
        require(isinstance(data[key], str) and PACKAGE_PATTERN.fullmatch(data[key]),
                f"invalid {key}")
    require(data["target_package"] != data["test_package"],
            "target_package and test_package must differ")
    anchors = data["anchors"]
    require(isinstance(anchors, list) and 1 <= len(anchors) <= 256,
            "anchors must be a nonempty list")
    ids = set()
    for anchor in anchors:
        fields(anchor, ("id", "kind"), ("text", "max_lines", "allow_ellipsis"))
        require(isinstance(anchor["id"], str) and ANCHOR_ID_PATTERN.fullmatch(anchor["id"]),
                "invalid anchor id")
        require(anchor["id"] not in ids, f"duplicate anchor id: {anchor['id']}")
        ids.add(anchor["id"])
        require(anchor["kind"] in ("text", "view"), "anchor kind must be text or view")
        if anchor["kind"] == "text":
            require("max_lines" in anchor and type(anchor["max_lines"]) is int
                    and 1 <= anchor["max_lines"] <= 100, "text anchor needs max_lines 1..100")
            if "text" in anchor:
                require(isinstance(anchor["text"], str) and len(anchor["text"]) <= 500,
                        "anchor text must be a bounded string")
            if "allow_ellipsis" in anchor:
                require(type(anchor["allow_ellipsis"]) is bool, "allow_ellipsis must be boolean")
        else:
            require("text" not in anchor and "max_lines" not in anchor
                    and "allow_ellipsis" not in anchor, "view anchor only accepts id and kind")
    pairs = data.get("non_overlapping", [])
    require(isinstance(pairs, list), "non_overlapping must be a list")
    seen = set()
    for pair in pairs:
        require(isinstance(pair, list) and len(pair) == 2
                and all(isinstance(value, str) for value in pair),
                "non_overlapping entries must be id pairs")
        require(pair[0] != pair[1], "non_overlapping pair must name two anchors")
        require(all(value in ids for value in pair), "non_overlapping references unknown anchor")
        key = tuple(sorted(pair))
        require(key not in seen, "duplicate non_overlapping pair")
        seen.add(key)
    return data


def load_scenario(path):
    data = json.loads(Path(path).read_text(encoding="utf8"), object_pairs_hook=unique_pairs)
    return validate_scenario(data)


def load_spec(path, expected_name=None):
    raw = json.loads(Path(path).read_text(encoding="utf8"), object_pairs_hook=unique_pairs)
    emu.validate(raw, expected_name=expected_name)
    return raw


def derived_spec(raw, expected_name=None):
    emu.validate(raw, expected_name=expected_name)
    spec = json.loads(json.dumps(raw))
    spec["provisions"] = []
    settings = dict(spec.get("settings", {}))
    settings.pop("night", None)
    if settings:
        spec["settings"] = settings
    else:
        spec.pop("settings", None)
    emu.validate(spec, expected_name=expected_name)
    return spec


def cell_specs(spec):
    display = spec["display"]
    density = display["density"]
    cells = []
    for name, posture, night in CELL_SHAPES:
        if posture == "CLOSED":
            width = display["fold_width"]
            height = display["fold_height"]
        else:
            width = display["width"]
            height = display["height"]
        width_dp = (width * 160 + density // 2) // density
        cells.append({
            "name": name,
            "posture": posture,
            "night": "yes" if night else "no",
            "night_bool": night,
            "width_px": width,
            "height_px": height,
            "width_dp": width_dp,
        })
    return cells


def find_tool(directory, name):
    found = shutil.which(name, path=str(directory))
    require(found, f"missing SDK tool: {Path(directory) / name}")
    return Path(found)


def java_tool(name):
    home = os.getenv("JAVA_HOME")
    if home:
        found = shutil.which(name, path=str(Path(home) / "bin"))
        if found:
            return Path(found)
    found = shutil.which(name)
    require(found, f"missing Java tool: {name}")
    return Path(found)


def discover_tools(args):
    sdk = args.sdk or os.getenv("ANDROID_SDK_ROOT") or os.getenv("ANDROID_HOME")
    require(sdk, "set --sdk, ANDROID_SDK_ROOT or ANDROID_HOME")
    root = Path(sdk).resolve(strict=True)
    build_tools = Path(os.getenv("ANDROID_BUILD_TOOLS", root / "build-tools/35.0.1"))
    require(build_tools.is_dir(), f"missing build-tools: {build_tools}")
    android_jar = Path(os.getenv("ANDROID_JAR", root / "platforms/android-35/android.jar"))
    require(android_jar.is_file(), f"missing android.jar: {android_jar}")
    d8_jar = build_tools / "lib" / "d8.jar"
    signer_jar = build_tools / "lib" / "apksigner.jar"
    require(d8_jar.is_file() and signer_jar.is_file(), "missing build-tools jars")
    return {
        "sdk": root,
        "adb": find_tool(root / "platform-tools", "adb"),
        "aapt2": find_tool(build_tools, "aapt2"),
        "zipalign": find_tool(build_tools, "zipalign"),
        "android_jar": android_jar,
        "d8_jar": d8_jar,
        "signer_jar": signer_jar,
        "java": java_tool("java"),
        "javac": java_tool("javac"),
        "keytool": java_tool("keytool"),
    }


def run_command(command, timeout=300):
    result = subprocess.run([str(part) for part in command], capture_output=True,
                            text=True, encoding="utf8", errors="replace", timeout=timeout)
    if result.returncode != 0:
        name = Path(str(command[0])).name
        detail = (result.stderr or result.stdout).strip()
        raise RuntimeError(f"{name} failed ({result.returncode}): {detail}")
    return result.stdout.strip()


def build_unsigned_apk(tools, manifest, java_sources, output, res_dir=None, min_api="31"):
    output = Path(output)
    output.parent.mkdir(parents=True, exist_ok=True)
    with tempfile.TemporaryDirectory(prefix="sill-apk-build-") as folder:
        work = Path(folder)
        gen = work / "gen"
        gen.mkdir()
        base = work / "base.apk"
        link = [tools["aapt2"], "link", "-I", tools["android_jar"],
                "--manifest", str(manifest), "--java", gen, "-o", base]
        if res_dir is not None:
            resources = work / "resources.zip"
            run_command([tools["aapt2"], "compile", "--dir", res_dir, "-o", resources])
            link.append(resources)
        run_command(link)
        sources = [Path(path) for path in java_sources] + sorted(gen.rglob("*.java"))
        if sources:
            classes = work / "classes"
            classes.mkdir()
            run_command([tools["javac"], "--release", "11", "-Xlint:all", "-Werror",
                         "-encoding", "UTF-8", "-cp", tools["android_jar"],
                         "-d", classes, *sources])
            dex = work / "dex"
            dex.mkdir()
            class_files = sorted(classes.rglob("*.class"))
            run_command([tools["java"], "-cp", tools["d8_jar"],
                         "com.android.tools.r8.D8", "--min-api", min_api,
                         "--lib", tools["android_jar"], "--output", dex, *class_files])
            packaged = work / "packaged.apk"
            shutil.copyfile(base, packaged)
            with zipfile.ZipFile(packaged, "a", zipfile.ZIP_DEFLATED) as archive:
                archive.write(dex / "classes.dex", "classes.dex")
            shutil.copyfile(packaged, output)
        else:
            shutil.copyfile(base, output)
    return output


def collect_test_sources(test_source):
    sources = sorted(INSTRUMENTATION.rglob("*.java"))
    if test_source is not None:
        source = Path(test_source)
        if source.is_dir():
            sources.extend(sorted(source.rglob("*.java")))
        elif source.is_file():
            sources.append(source)
        else:
            raise ValueError(f"test source does not exist: {source}")
    require(sources, "no test or instrumentation Java sources found")
    return sources


def build_test_apk(tools, scenario, test_source, output):
    with tempfile.TemporaryDirectory(prefix="sill-ui-test-manifest-") as folder:
        manifest = Path(folder) / "AndroidManifest.xml"
        manifest.write_text(
            "<manifest xmlns:android=\"http://schemas.android.com/apk/res/android\" "
            f"package=\"{scenario['test_package']}\">\n"
            "    <uses-sdk android:minSdkVersion=\"31\" android:targetSdkVersion=\"35\" />\n"
            "    <application android:label=\"UI gate test\" />\n"
            f"    <instrumentation android:name=\"{scenario['instrumentation']}\" "
            f"android:targetPackage=\"{scenario['target_package']}\" />\n"
            "</manifest>\n", encoding="utf8", newline="\n")
        return build_unsigned_apk(tools, manifest, collect_test_sources(test_source), output)


def create_debug_keystore(tools, path, passphrase, alias):
    run_command([tools["keytool"], "-genkeypair", "-noprompt",
                 "-keystore", path, "-storetype", "PKCS12",
                 "-storepass", passphrase, "-keypass", passphrase,
                 "-alias", alias, "-keyalg", "RSA", "-keysize", "2048",
                 "-validity", "10000",
                 "-dname", "CN=UI Gate, OU=QA, O=Example, L=Local, ST=Local, C=US"])


def sign_apk(tools, unsigned, output, key, alias, passphrase):
    aligned = Path(str(output) + "-aligned")
    run_command([tools["zipalign"], "-f", "-p", "4", str(unsigned), aligned])
    run_command([tools["java"], str(SIGNER), str(tools["java"]), str(tools["signer_jar"]),
                 str(key), alias, passphrase, str(aligned), str(output)])
    return output


def sha256_file(path):
    digest = hashlib.sha256()
    with Path(path).open("rb") as stream:
        for block in iter(lambda: stream.read(1024 * 1024), b""):
            digest.update(block)
    return digest.hexdigest()


class Image:
    def __init__(self, width, height, rgb):
        require(width > 0 and height > 0 and len(rgb) == width * height * 3,
                "invalid image buffer")
        self.width = width
        self.height = height
        self.rgb = bytearray(rgb)


def encode_png(image):
    stride = image.width * 3
    raw = bytearray((stride + 1) * image.height)
    for y in range(image.height):
        offset = y * (stride + 1)
        raw[offset] = 0
        raw[offset + 1:offset + 1 + stride] = image.rgb[y * stride:(y + 1) * stride]

    def chunk(kind, payload):
        return (struct.pack(">I", len(payload)) + kind + payload
                + struct.pack(">I", zlib.crc32(kind + payload) & 0xffffffff))

    header = struct.pack(">IIBBBBB", image.width, image.height, 8, 2, 0, 0, 0)
    return (PNG_SIGNATURE + chunk(b"IHDR", header)
            + chunk(b"IDAT", zlib.compress(bytes(raw), 6)) + chunk(b"IEND", b""))


def decode_png(data, max_size=4096):
    require(data.startswith(PNG_SIGNATURE), "invalid PNG signature")
    position = len(PNG_SIGNATURE)
    header = None
    compressed = []
    ended = False
    while position < len(data):
        require(position + 12 <= len(data), "truncated PNG chunk")
        length = struct.unpack(">I", data[position:position + 4])[0]
        kind = data[position + 4:position + 8]
        start = position + 8
        end = start + length
        require(end + 4 <= len(data), "truncated PNG payload")
        payload = data[start:end]
        expected = struct.unpack(">I", data[end:end + 4])[0]
        require((zlib.crc32(kind + payload) & 0xffffffff) == expected, "invalid PNG chunk CRC")
        position = end + 4
        if kind == b"IHDR":
            require(header is None and length == 13, "invalid PNG header")
            header = struct.unpack(">IIBBBBB", payload)
        elif kind == b"IDAT":
            compressed.append(payload)
        elif kind == b"IEND":
            ended = True
            break
        else:
            continue
    require(header is not None and compressed and ended, "incomplete PNG")
    width, height, depth, color_type, compression, filtering, interlace = header
    require(0 < width <= max_size and 0 < height <= max_size, "PNG dimensions out of range")
    require(depth == 8 and color_type in (2, 6) and compression == 0
            and filtering == 0 and interlace == 0, "unsupported PNG format")
    channels = 3 if color_type == 2 else 4
    bpp = channels
    stride = width * bpp
    raw = zlib.decompress(b"".join(compressed))
    require(len(raw) == height * (stride + 1), "invalid PNG data length")
    decoded = bytearray(height * stride)
    previous = bytearray(stride)
    cursor = 0
    for y in range(height):
        filter_type = raw[cursor]
        cursor += 1
        row = raw[cursor:cursor + stride]
        cursor += stride
        if filter_type == 0:
            recon = bytearray(row)
        elif filter_type == 1:
            recon = bytearray(row)
            for x in range(bpp, stride):
                recon[x] = (recon[x] + recon[x - bpp]) & 0xff
        elif filter_type == 2:
            recon = bytearray((value + previous[index]) & 0xff
                              for index, value in enumerate(row))
        elif filter_type == 3:
            recon = bytearray(row)
            for x in range(stride):
                left = recon[x - bpp] if x >= bpp else 0
                recon[x] = (recon[x] + ((left + previous[x]) >> 1)) & 0xff
        elif filter_type == 4:
            recon = bytearray(row)
            for x in range(stride):
                left = recon[x - bpp] if x >= bpp else 0
                up = previous[x]
                corner = previous[x - bpp] if x >= bpp else 0
                estimate = left + up - corner
                pa = abs(estimate - left)
                pb = abs(estimate - up)
                pc = abs(estimate - corner)
                if pa <= pb and pa <= pc:
                    predictor = left
                elif pb <= pc:
                    predictor = up
                else:
                    predictor = corner
                recon[x] = (recon[x] + predictor) & 0xff
        else:
            raise ValueError("unsupported PNG filter")
        decoded[y * stride:(y + 1) * stride] = recon
        previous = recon
    if channels == 4:
        rgb = bytearray(width * height * 3)
        rgb[0::3] = decoded[0::4]
        rgb[1::3] = decoded[1::4]
        rgb[2::3] = decoded[2::4]
        return Image(width, height, rgb)
    return Image(width, height, decoded)


def image_stats(image):
    step = max(1, min(image.width, image.height) // 128)
    stride = image.width * 3
    corner = tuple(image.rgb[0:3])
    colors = set()
    changed = 0
    total = 0
    for y in range(0, image.height, step):
        row = y * stride
        for x in range(0, image.width, step):
            index = row + x * 3
            pixel = (image.rgb[index], image.rgb[index + 1], image.rgb[index + 2])
            colors.add(pixel)
            if pixel != corner:
                changed += 1
            total += 1
    return {
        "non_blank": changed / total >= 0.002 and len(colors) >= 4,
        "sample_changed_ratio": round(changed / total, 6),
        "sample_distinct_colors": len(colors),
    }


def validate_screenshot(data, expected_width, expected_height, source):
    require(len(data) > 0, f"{source}: empty screenshot")
    try:
        image = decode_png(data)
    except Exception as error:
        raise ValueError(f"{source}: undecodable screenshot: {error}") from error
    require(image.width == expected_width and image.height == expected_height,
            f"{source}: screenshot is {image.width}x{image.height}, expected "
            f"{expected_width}x{expected_height}")
    stats = image_stats(image)
    require(stats["non_blank"], f"{source}: screenshot appears blank {stats}")
    return image, stats


FONT = {
    "A": ("01110", "10001", "10001", "11111", "10001", "10001", "10001"),
    "B": ("11110", "10001", "10001", "11110", "10001", "10001", "11110"),
    "C": ("01110", "10001", "10000", "10000", "10000", "10001", "01110"),
    "D": ("11110", "10001", "10001", "10001", "10001", "10001", "11110"),
    "E": ("11111", "10000", "10000", "11110", "10000", "10000", "11111"),
    "F": ("11111", "10000", "10000", "11110", "10000", "10000", "10000"),
    "G": ("01110", "10001", "10000", "10111", "10001", "10001", "01110"),
    "H": ("10001", "10001", "10001", "11111", "10001", "10001", "10001"),
    "I": ("01110", "00100", "00100", "00100", "00100", "00100", "01110"),
    "J": ("00111", "00010", "00010", "00010", "00010", "10010", "01100"),
    "K": ("10001", "10010", "10100", "11000", "10100", "10010", "10001"),
    "L": ("10000", "10000", "10000", "10000", "10000", "10000", "11111"),
    "M": ("10001", "11011", "10101", "10101", "10001", "10001", "10001"),
    "N": ("10001", "11001", "10101", "10011", "10001", "10001", "10001"),
    "O": ("01110", "10001", "10001", "10001", "10001", "10001", "01110"),
    "P": ("11110", "10001", "10001", "11110", "10000", "10000", "10000"),
    "Q": ("01110", "10001", "10001", "10001", "10101", "10010", "01101"),
    "R": ("11110", "10001", "10001", "11110", "10100", "10010", "10001"),
    "S": ("01111", "10000", "10000", "01110", "00001", "00001", "11110"),
    "T": ("11111", "00100", "00100", "00100", "00100", "00100", "00100"),
    "U": ("10001", "10001", "10001", "10001", "10001", "10001", "01110"),
    "V": ("10001", "10001", "10001", "10001", "10001", "01010", "00100"),
    "W": ("10001", "10001", "10001", "10101", "10101", "11011", "10001"),
    "X": ("10001", "10001", "01010", "00100", "01010", "10001", "10001"),
    "Y": ("10001", "10001", "01010", "00100", "00100", "00100", "00100"),
    "Z": ("11111", "00001", "00010", "00100", "01000", "10000", "11111"),
    "0": ("01110", "10001", "10011", "10101", "11001", "10001", "01110"),
    "1": ("00100", "01100", "00100", "00100", "00100", "00100", "01110"),
    "2": ("01110", "10001", "00001", "00010", "00100", "01000", "11111"),
    "3": ("11110", "00001", "00001", "01110", "00001", "00001", "11110"),
    "4": ("00010", "00110", "01010", "10010", "11111", "00010", "00010"),
    "5": ("11111", "10000", "11110", "00001", "00001", "10001", "01110"),
    "6": ("00110", "01000", "10000", "11110", "10001", "10001", "01110"),
    "7": ("11111", "00001", "00010", "00100", "01000", "01000", "01000"),
    "8": ("01110", "10001", "10001", "01110", "10001", "10001", "01110"),
    "9": ("01110", "10001", "10001", "01111", "00001", "00010", "01100"),
    "-": ("00000", "00000", "00000", "11111", "00000", "00000", "00000"),
    "=": ("00000", "00000", "11111", "00000", "11111", "00000", "00000"),
    " ": ("00000", "00000", "00000", "00000", "00000", "00000", "00000"),
    ".": ("00000", "00000", "00000", "00000", "00000", "00110", "00110"),
    ":": ("00000", "00110", "00110", "00000", "00110", "00110", "00000"),
}


def fill_rect(image, x, y, width, height, color):
    x0 = max(0, x)
    y0 = max(0, y)
    x1 = min(image.width, x + width)
    y1 = min(image.height, y + height)
    if x0 >= x1 or y0 >= y1:
        return
    line = bytes(color) * (x1 - x0)
    for row in range(y0, y1):
        start = (row * image.width + x0) * 3
        image.rgb[start:start + len(line)] = line


def draw_text(image, text, x, y, scale, color):
    cursor = x
    for character in text.upper():
        glyph = FONT.get(character, FONT[":"])
        for row, bits in enumerate(glyph):
            for column, bit in enumerate(bits):
                if bit == "1":
                    fill_rect(image, cursor + column * scale, y + row * scale,
                              scale, scale, color)
        cursor += 6 * scale
    return cursor - x


def fit_scale(text, max_width, cap):
    return max(1, min(cap, max_width // max(1, len(text) * 6)))


def compose_matrix(cells, images, destination):
    by_name = {}
    for cell in cells:
        by_name[cell["name"]] = cell
    require(set(by_name) == set(CELL_NAMES) and len(cells) == 4, "matrix needs all four cells")
    require(len(images) == 4, "matrix needs four cell images")
    pad = 32
    gap = 28
    header = 150
    title_band = 96
    fold = cells[0]["width_px"], cells[0]["height_px"]
    opened = cells[2]["width_px"], cells[2]["height_px"]
    row1_width = fold[0] * 2 + gap
    row2_width = opened[0] * 2 + gap
    width = pad * 2 + max(row1_width, row2_width)
    height = pad * 2 + title_band + (header + fold[1]) + gap + (header + opened[1])
    matrix = Image(width, height, bytearray(width * height * 3))
    background = (24, 28, 27)
    panel = (35, 44, 41)
    border = (110, 150, 135)
    ink = (240, 244, 242)
    fill_rect(matrix, 0, 0, width, height, background)
    draw_text(matrix, "APP UI MATRIX", pad, pad, 8, ink)
    row1_y = pad + title_band
    row2_y = row1_y + header + fold[1] + gap
    positions = {
        "cover-light": (pad + (width - 2 * pad - row1_width) // 2, row1_y),
        "cover-dark": (pad + (width - 2 * pad - row1_width) // 2 + fold[0] + gap, row1_y),
        "inner-light": (pad, row2_y),
        "inner-dark": (pad + opened[0] + gap, row2_y),
    }
    for index, name in enumerate(CELL_NAMES):
        cell = by_name[name]
        image = images[index]
        require(image.width == cell["width_px"] and image.height == cell["height_px"],
                f"matrix image mismatch for {name}")
        x, y = positions[name]
        fill_rect(matrix, x, y, image.width, header, panel)
        line1 = f"{name.upper()}  {cell['posture']}"
        line2 = (f"{image.width}X{image.height}  {cell['width_dp']}DP  "
                 f"NIGHT={cell['night'].upper()}  PASS")
        draw_text(matrix, line1, x + 16, y + 16, fit_scale(line1, image.width - 32, 8), ink)
        draw_text(matrix, line2, x + 16, y + 84, fit_scale(line2, image.width - 32, 6), ink)
        image_y = y + header
        fill_rect(matrix, x - 3, image_y - 3, image.width + 6, image.height + 6, border)
        stride = image.width * 3
        for row in range(image.height):
            source = row * stride
            target = ((image_y + row) * width + x) * 3
            matrix.rgb[target:target + stride] = image.rgb[source:source + stride]
    encoded = encode_png(matrix)
    destination = Path(destination)
    destination.parent.mkdir(parents=True, exist_ok=True)
    destination.write_bytes(encoded)
    return {
        "file": destination.name,
        "width": width,
        "height": height,
        "sha256": hashlib.sha256(encoded).hexdigest(),
    }


def run_emulator(command, spec_path, tools, args, timeout=360, env=None, expected_name=None):
    command_line = [sys.executable, str(EMULATOR), command, str(spec_path)]
    if command != "validate":
        command_line.extend(["--sdk", str(tools["sdk"])])
    if expected_name is not None:
        command_line.extend(["--expected-name", str(expected_name)])
    if command == "up":
        if args.allow_software_gpu:
            command_line.append("--allow-software-gpu")
        for option in ("cores", "memory", "port"):
            value = getattr(args, option, None)
            if value is not None:
                command_line.extend(["--" + option, str(value)])
        command_line.append("--json")
    elif command == "status":
        command_line.append("--json")
    result = subprocess.run([str(part) for part in command_line], capture_output=True,
                            text=True, encoding="utf8", errors="replace", timeout=timeout, env=env)
    if result.returncode != 0:
        detail = (result.stderr or result.stdout).strip()
        raise RuntimeError(f"emulator.py {command} failed: {detail}")
    if "--json" in command_line:
        return json.loads(result.stdout)
    return result.stdout.strip()


def adb(tools, serial, *parts, timeout=60, binary=False):
    command = [str(tools["adb"]), "-s", serial, *[str(part) for part in parts]]
    result = subprocess.run(command, capture_output=True, timeout=timeout)
    if result.returncode != 0:
        detail = (result.stderr or result.stdout).decode("utf8", errors="replace").strip()
        raise RuntimeError(f"adb {' '.join(str(part) for part in parts[:2])} failed: {detail}")
    if binary:
        return result.stdout
    return result.stdout.decode("utf8", errors="replace").replace("\r\n", "\n").strip()


def retry_while_pending(action, timeout=90):
    deadline = time.monotonic() + timeout
    while True:
        try:
            return action()
        except RuntimeError as error:
            if "emulator device state is" not in str(error) or time.monotonic() >= deadline:
                raise
            time.sleep(1)


def start_avd(tools, spec_path, args, env=None, expected_name=None):
    result = retry_while_pending(lambda: run_emulator(
        "up", spec_path, tools, args, timeout=420,
        env=env, expected_name=expected_name))
    if result.get("reused"):
        raise GateError("AVD became active during gate startup; refusing to reuse it")
    if not result.get("serial"):
        raise GateError("emulator did not report a serial")
    serial = result["serial"]
    port = result.get("port")
    if port is None:
        match = re.fullmatch(r"emulator-(\d+)", serial)
        port = int(match.group(1)) if match else None
    return {"serial": serial, "pid": result.get("pid"), "port": port}


def stop_avd(tools, spec_path, args, env=None, expected_name=None, identity=None):
    identity = identity or {}
    serial = identity.get("serial")
    pid = identity.get("pid")
    port = identity.get("port")
    if port is None and serial:
        match = re.fullmatch(r"emulator-(\d+)", serial)
        port = int(match.group(1)) if match else None
    down_error = None
    try:
        run_emulator("down", spec_path, tools, args, timeout=60,
                     env=env, expected_name=expected_name)
    except Exception as error:
        down_error = str(error)
    deadline = time.monotonic() + STOP_TIMEOUT
    stopped = False
    last_error = None
    while time.monotonic() < deadline:
        try:
            if pid is not None and emu.process_alive(pid):
                raise RuntimeError(f"emulator process {pid} is still running")
            status = run_emulator("status", spec_path, tools, args, timeout=30,
                                  env=env, expected_name=expected_name)
            if not status.get("serial"):
                stopped = True
                break
        except Exception as error:
            last_error = str(error)
        time.sleep(1)
    if not stopped:
        details = []
        if serial:
            details.append(f"serial={serial}")
        if port is not None:
            details.append(f"port={port}")
        if pid is not None:
            details.append(f"pid={pid}")
        suffix = f" ({', '.join(details)})" if details else ""
        errors = [message for message in (down_error, last_error) if message]
        errors.append(f"emulator did not stop within {STOP_TIMEOUT} seconds{suffix}")
        raise RuntimeError("; ".join(dict.fromkeys(errors)))


def read_posture(tools, serial):
    output = adb(tools, serial, "shell", "cmd", "device_state", "print-state")
    _, name = emu.check_fold_state(output)
    return name


def read_device_state(tools, serial, display):
    state_output = adb(tools, serial, "shell", "cmd", "device_state", "print-state")
    identifier, name = emu.check_fold_state(state_output)
    wm_output = adb(tools, serial, "shell", "wm", "size")
    emu.check_wm_size(wm_output, display, (identifier, name))
    sizes = re.findall(r"(?m)^\s*Physical size:\s*(\d+)x(\d+)\s*$", wm_output)
    require(len(sizes) == 1, "missing physical size")
    return name, [int(sizes[0][0]), int(sizes[0][1])]


def wait_for_posture(tools, serial, display, desired, timeout=45):
    deadline = time.monotonic() + timeout
    last_error = "posture switch timed out"
    while time.monotonic() < deadline:
        try:
            name, _ = read_device_state(tools, serial, display)
            if name == desired:
                return
            last_error = f"posture is {name}, expected {desired}"
        except Exception as error:
            last_error = str(error)
        time.sleep(1)
    raise RuntimeError(f"emulator posture did not settle: {last_error}")


def set_night(tools, serial, value):
    adb(tools, serial, "shell", "cmd", "uimode", "night", value)


def force_stop(tools, serial, package):
    adb(tools, serial, "shell", "am", "force-stop", package)


def install_apk(tools, serial, path):
    output = adb(tools, serial, "install", "-r", str(path), timeout=120)
    if "Success" not in output:
        raise RuntimeError(f"adb install failed for {Path(path).name}: {output}")


def list_installed_packages(tools, serial):
    packages = set()
    for command in (("pm", "list", "packages"), ("pm", "list", "packages", "-u")):
        output = adb(tools, serial, "shell", *command)
        for line in output.splitlines():
            line = line.strip()
            if line.startswith("package:"):
                packages.add(line[len("package:"):])
    return packages


def ensure_packages_absent(packages, scenario):
    wanted = (scenario["target_package"], scenario["test_package"])
    conflicts = sorted(package for package in wanted if package in packages)
    if conflicts:
        raise GateError(
            "AVD already has package(s) installed: " + ", ".join(conflicts)
            + "; use a clean or dedicated AVD so existing app data is not modified")


def remove_installed_packages(tools, serial, packages):
    errors = []
    for package in packages:
        try:
            adb(tools, serial, "uninstall", package, timeout=60)
        except Exception as error:
            errors.append(f"could not uninstall {package}: {error}")
    if errors:
        raise RuntimeError("; ".join(errors))


def parse_instrumentation_output(output):
    if "INSTRUMENTATION_FAILED" in output or "INSTRUMENTATION_ABORTED" in output:
        raise RuntimeError(f"instrumentation did not complete: {output[-1200:]}")
    marker = "INSTRUMENTATION_RESULT: ui_gate_result="
    for line in output.splitlines():
        position = line.find(marker)
        if position >= 0:
            payload = line[position + len(marker):].strip()
            if len(payload) >= 2 and payload[0] == payload[-1] == '"':
                payload = json.loads(payload)
            return json.loads(payload)
    raise RuntimeError(f"instrumentation result missing: {output[-1200:]}")


def run_instrumentation(tools, serial, scenario, target_package, test_package, instrumentation,
                        screenshot_path=None):
    payload = json.dumps(scenario, separators=(",", ":"), ensure_ascii=False)
    encoded = base64.b64encode(payload.encode("utf8")).decode("ascii")
    component = f"{test_package}/{instrumentation}"
    force_stop(tools, serial, target_package)
    command = ["shell", "am", "instrument", "-w", "-r",
               "-e", "scenario_b64", encoded]
    if screenshot_path is not None:
        command.extend(["-e", "screenshot_path", str(screenshot_path)])
    command.append(component)
    output = adb(tools, serial, *command, timeout=180)
    return parse_instrumentation_output(output)


def is_int(value):
    return type(value) is int


def is_number(value):
    return type(value) in (int, float)


def parse_rect(value):
    if not (isinstance(value, list) and len(value) == 4
            and all(is_int(item) for item in value)):
        return None
    left, top, right, bottom = value
    if right <= left or bottom <= top:
        return None
    return left, top, right, bottom


def rect_contains(outer, inner):
    return (outer[0] <= inner[0] and outer[1] <= inner[1]
            and outer[2] >= inner[2] and outer[3] >= inner[3])


def rects_intersect(first, second):
    return (first[0] < second[2] and second[0] < first[2]
            and first[1] < second[3] and second[1] < first[3])


def validate_anchor_evidence(identifier, spec, item):
    errors = []
    prefix = f"anchor {identifier}"
    if item.get("kind") != spec["kind"]:
        errors.append(f"{prefix} kind is {item.get('kind')}, expected {spec['kind']}")
    item_errors = item.get("errors")
    if not isinstance(item_errors, list) or item_errors:
        errors.append(f"{prefix} reported errors or omitted errors list")
    if item.get("found") is not True:
        errors.append(f"{prefix} found is not true")
    if not is_int(item.get("matches")) or item.get("matches") != 1:
        errors.append(f"{prefix} matches is {item.get('matches')}, expected 1")
    if item.get("attached") is not True:
        errors.append(f"{prefix} attached is not true")
    if item.get("shown") is not True:
        errors.append(f"{prefix} shown is not true")
    for field in ("alpha", "ancestor_alpha"):
        value = item.get(field)
        if not is_number(value) or value <= 0:
            errors.append(f"{prefix} {field} is {value}, expected > 0")
    for field in ("width_px", "height_px", "content_width_px", "content_height_px"):
        value = item.get(field)
        if not is_int(value) or value <= 0:
            errors.append(f"{prefix} {field} is {value}, expected > 0")
    width = item.get("width_px")
    height = item.get("height_px")
    visible = parse_rect(item.get("visible_rect"))
    full = parse_rect(item.get("full_rect"))
    safe = parse_rect(item.get("safe_rect"))
    if visible is None:
        errors.append(f"{prefix} missing or invalid visible_rect")
    else:
        if (not is_int(width) or not is_int(height)
                or visible[2] - visible[0] != width or visible[3] - visible[1] != height):
            errors.append(f"{prefix} visible_rect does not match width and height")
        if full is None:
            errors.append(f"{prefix} missing or invalid full_rect")
        elif visible != full:
            errors.append(f"{prefix} visible_rect does not match full_rect")
        if safe is None:
            errors.append(f"{prefix} missing or invalid safe_rect")
        elif not rect_contains(safe, visible):
            errors.append(f"{prefix} visible_rect is outside safe_rect")
    if spec["kind"] == "text":
        if item.get("is_text_view") is not True:
            errors.append(f"{prefix} is_text_view is not true")
        if item.get("has_layout") is not True:
            errors.append(f"{prefix} has_layout is not true")
        if item.get("max_lines") != spec["max_lines"]:
            errors.append(f"{prefix} max_lines is {item.get('max_lines')}, "
                          f"expected {spec['max_lines']}")
        lines = item.get("lines")
        if not is_int(lines) or lines < 1 or lines > spec["max_lines"]:
            errors.append(f"{prefix} lines is {lines}, expected 1..{spec['max_lines']}")
        ellipsis = item.get("ellipsis")
        if not is_int(ellipsis) or ellipsis < 0:
            errors.append(f"{prefix} ellipsis is {ellipsis}, expected a non-negative integer")
        elif not spec.get("allow_ellipsis", False) and ellipsis != 0:
            errors.append(f"{prefix} ellipsis is {ellipsis}, expected 0")
        expected_text = spec.get("text")
        text = item.get("text")
        if expected_text is not None:
            if text != expected_text:
                errors.append(f"{prefix} text is {text!r}, expected {expected_text!r}")
        elif not isinstance(text, str):
            errors.append(f"{prefix} text is not a string")
        for field in ("layout_width_px", "layout_height_px"):
            value = item.get(field)
            if not is_int(value) or value <= 0:
                errors.append(f"{prefix} {field} is {value}, expected > 0")
        content_width = item.get("content_width_px")
        content_height = item.get("content_height_px")
        for field, limit in (("line_right", content_width), ("line_bottom", content_height)):
            value = item.get(field)
            if not is_number(value) or value < 0:
                errors.append(f"{prefix} {field} is {value}, expected a non-negative number")
            elif is_number(limit) and value > limit + 0.5:
                errors.append(f"{prefix} {field} {value} exceeds content limit {limit}")
    elif spec["kind"] == "view":
        if item.get("is_text_view") is not False:
            errors.append(f"{prefix} is_text_view is not false for a view anchor")
        if item.get("has_layout") is not False:
            errors.append(f"{prefix} has_layout is not false for a view anchor")
    return errors


def validate_overlap_evidence(first, second, item):
    errors = []
    prefix = f"overlap {first}, {second}"
    item_errors = item.get("errors")
    if not isinstance(item_errors, list) or item_errors:
        errors.append(f"{prefix} reported errors or omitted errors list")
    containment = item.get("ancestor_containment")
    overlap = item.get("overlap")
    if type(containment) is not bool or type(overlap) is not bool:
        errors.append(f"{prefix} missing boolean result fields")
        return errors
    if overlap is not False:
        errors.append(f"{prefix} reported overlap")
    if not containment:
        first_rect = parse_rect(item.get("first_rect"))
        second_rect = parse_rect(item.get("second_rect"))
        if first_rect is None or second_rect is None:
            errors.append(f"{prefix} missing valid rects")
        elif rects_intersect(first_rect, second_rect):
            errors.append(f"{prefix} rects intersect")
    return errors


def validate_geometry_evidence(scenario, result):
    if not isinstance(result, dict):
        return ["instrumentation result is not an object"]
    errors = []
    top_errors = result.get("errors")
    if not isinstance(top_errors, list) or top_errors:
        errors.append("instrumentation result reported errors or omitted errors list")
    anchors = result.get("anchors")
    if not isinstance(anchors, list):
        errors.append("instrumentation result missing anchors list")
        anchors = []
    expected_anchors = {anchor["id"]: anchor for anchor in scenario["anchors"]}
    seen_anchors = {}
    for index, item in enumerate(anchors):
        if not isinstance(item, dict) or not isinstance(item.get("id"), str):
            errors.append(f"instrumentation anchors[{index}] is malformed")
            continue
        identifier = item["id"]
        if identifier not in expected_anchors:
            errors.append(f"instrumentation returned unexpected anchor: {identifier}")
            continue
        if identifier in seen_anchors:
            errors.append(f"instrumentation returned duplicate anchor: {identifier}")
            continue
        seen_anchors[identifier] = item
    for identifier in expected_anchors:
        if identifier not in seen_anchors:
            errors.append(f"instrumentation anchor evidence missing: {identifier}")
    for identifier, spec in expected_anchors.items():
        item = seen_anchors.get(identifier)
        if item is not None:
            errors.extend(validate_anchor_evidence(identifier, spec, item))
    overlaps = result.get("overlaps")
    if not isinstance(overlaps, list):
        errors.append("instrumentation result missing overlaps list")
        overlaps = []
    expected_pairs = {tuple(sorted(pair)): list(pair)
                      for pair in scenario.get("non_overlapping", [])}
    seen_pairs = {}
    for index, item in enumerate(overlaps):
        if not (isinstance(item, dict) and isinstance(item.get("first"), str)
                and isinstance(item.get("second"), str)):
            errors.append(f"instrumentation overlaps[{index}] is malformed")
            continue
        key = tuple(sorted((item["first"], item["second"])))
        if key not in expected_pairs:
            errors.append(f"instrumentation returned unexpected overlap pair: "
                          f"{item['first']}, {item['second']}")
            continue
        if key in seen_pairs:
            errors.append(f"instrumentation returned duplicate overlap pair: "
                          f"{item['first']}, {item['second']}")
            continue
        seen_pairs[key] = item
    for key, pair in expected_pairs.items():
        if key not in seen_pairs:
            errors.append(f"instrumentation overlap evidence missing: {pair[0]}, {pair[1]}")
    for key, item in seen_pairs.items():
        pair = expected_pairs[key]
        errors.extend(validate_overlap_evidence(pair[0], pair[1], item))
    return errors


def validate_cell_result(scenario, cell, result, state_name, state_size, spec):
    errors = []
    if result.get("ok") is not True:
        detail = result.get("errors")
        if isinstance(detail, list) and detail:
            errors.extend(str(item) for item in detail)
        else:
            errors.append("instrumentation result ok is not true")
        return errors
    errors.extend(validate_geometry_evidence(scenario, result))
    window = result.get("window") or {}
    expected = cell
    if state_name != expected["posture"]:
        errors.append(f"posture is {state_name}, expected {expected['posture']}")
    if state_size != [expected["width_px"], expected["height_px"]]:
        errors.append(f"physical size is {state_size}, expected "
                      f"{[expected['width_px'], expected['height_px']]}")
    if window.get("screen_width_dp") != expected["width_dp"]:
        errors.append(f"screen_width_dp is {window.get('screen_width_dp')}, "
                      f"expected {expected['width_dp']}")
    if window.get("night_mode") != expected["night"]:
        errors.append(f"night_mode is {window.get('night_mode')}, expected {expected['night']}")
    if window.get("window_width_px") != expected["width_px"]:
        errors.append(f"window_width_px is {window.get('window_width_px')}, "
                      f"expected {expected['width_px']}")
    if window.get("window_height_px") != expected["height_px"]:
        errors.append(f"window_height_px is {window.get('window_height_px')}, "
                      f"expected {expected['height_px']}")
    if window.get("display_width_px") != expected["width_px"]:
        errors.append(f"display_width_px is {window.get('display_width_px')}, "
                      f"expected {expected['width_px']}")
    if window.get("display_height_px") != expected["height_px"]:
        errors.append(f"display_height_px is {window.get('display_height_px')}, "
                      f"expected {expected['height_px']}")
    if window.get("density_dpi") != spec["display"]["density"]:
        errors.append(f"density_dpi is {window.get('density_dpi')}, "
                      f"expected {spec['display']['density']}")
    return errors


def capture_screenshot(tools, serial, destination):
    remote = "/data/local/tmp/sill-ui-gate.png"
    try:
        adb(tools, serial, "shell", "screencap", "-p", remote, timeout=60)
        adb(tools, serial, "pull", remote, str(destination), timeout=60)
        return Path(destination).read_bytes()
    finally:
        subprocess.run([str(tools["adb"]), "-s", serial, "shell", "rm", "-f", remote],
                       capture_output=True, timeout=30)


def pull_captured_screenshot(tools, serial, remote, destination):
    try:
        adb(tools, serial, "pull", remote, str(destination), timeout=60)
        return Path(destination).read_bytes()
    finally:
        subprocess.run([str(tools["adb"]), "-s", serial, "shell", "rm", "-f", remote],
                       capture_output=True, timeout=30)


def run_gate_inner(args, scenario, report, out_dir):
    work = Path(tempfile.mkdtemp(prefix="sill-ui-gate-"))
    preserve_work = False
    try:
        started = False
        serial = None
        avd = None
        installed = []
        primary_error = None
        cleanup_errors = []
        expected_name = getattr(args, "expected_name", None)
        android_home = work / "android-home"
        avd_home = android_home / "avd"
        avd_home.mkdir(parents=True)
        gate_env = os.environ.copy()
        gate_env["ANDROID_AVD_HOME"] = str(avd_home)
        gate_env["ANDROID_EMULATOR_HOME"] = str(android_home)
        gate_env["ANDROID_USER_HOME"] = str(android_home)
        try:
            raw_spec = load_spec(args.spec, expected_name)
            expected_name = raw_spec["name"]
            spec = derived_spec(raw_spec, expected_name)
            cells = cell_specs(spec)
            report["spec"] = {
                "name": spec["name"],
                "display": spec["display"],
                "system_image": spec["system_image"],
            }
            tools = discover_tools(args)
            temp_spec = work / "emulator.json"
            temp_spec.write_text(json.dumps(spec, indent=2) + "\n", encoding="utf8", newline="\n")

            app_copy = work / "app-unsigned.apk"
            shutil.copyfile(args.apk, app_copy)
            report["app_apk_sha256"] = sha256_file(args.apk)
            status = retry_while_pending(lambda: run_emulator(
                "status", temp_spec, tools, args, timeout=60,
                env=gate_env, expected_name=expected_name))
            if status.get("serial"):
                raise GateError(f"AVD {status.get('avd')} is already running on "
                                f"{status['serial']}; stop it before running the gate")
            passphrase = secrets.token_hex(16)
            alias = "ui-gate"
            key = work / "qa-signing-key"
            create_debug_keystore(tools, key, passphrase, alias)
            app_signed = work / "app-signed.apk"
            sign_apk(tools, app_copy, app_signed, key, alias, passphrase)
            require(sha256_file(args.apk) == report["app_apk_sha256"],
                    "original unsigned APK changed during signing")

            if args.test_apk is not None:
                test_unsigned = work / "test-unsigned.apk"
                shutil.copyfile(args.test_apk, test_unsigned)
                report["test_apk_source"] = "apk"
            else:
                test_unsigned = build_test_apk(tools, scenario, args.test_source,
                                               work / "test-unsigned.apk")
                report["test_apk_source"] = "source"
            report["test_apk_sha256"] = sha256_file(test_unsigned)
            test_signed = work / "test-signed.apk"
            sign_apk(tools, test_unsigned, test_signed, key, alias, passphrase)

            avd = start_avd(tools, temp_spec, args, env=gate_env, expected_name=expected_name)
            serial = avd["serial"]
            started = True
            ensure_packages_absent(list_installed_packages(tools, serial), scenario)
            install_apk(tools, serial, app_signed)
            installed.append(scenario["target_package"])
            install_apk(tools, serial, test_signed)
            installed.append(scenario["test_package"])

            images = []
            for cell in cells:
                desired_posture = cell["posture"]
                current = read_posture(tools, serial)
                if current != desired_posture:
                    action = "unfold" if desired_posture == "OPENED" else "fold"
                    adb(tools, serial, "emu", action)
                    wait_for_posture(tools, serial, spec["display"], desired_posture)
                run_emulator("up", temp_spec, tools, args, timeout=240,
                             env=gate_env, expected_name=expected_name)
                state_name, state_size = read_device_state(tools, serial, spec["display"])
                set_night(tools, serial, cell["night"])
                remote_screenshot = f"/data/local/tmp/sill-ui-gate-{cell['name']}.png"
                result = run_instrumentation(
                    tools, serial, scenario, scenario["target_package"],
                    scenario["test_package"], scenario["instrumentation"],
                    screenshot_path=remote_screenshot)
                cell_report = {
                    "name": cell["name"],
                    "expected": {
                        "posture": cell["posture"],
                        "width_px": cell["width_px"],
                        "height_px": cell["height_px"],
                        "width_dp": cell["width_dp"],
                        "night": cell["night"],
                    },
                    "actual": {
                        "posture": state_name,
                        "physical_size_px": state_size,
                        "screen_width_dp": (result.get("window") or {}).get("screen_width_dp"),
                        "screen_height_dp": (result.get("window") or {}).get("screen_height_dp"),
                        "window_width_px": (result.get("window") or {}).get("window_width_px"),
                        "window_height_px": (result.get("window") or {}).get("window_height_px"),
                        "display_width_px": (result.get("window") or {}).get("display_width_px"),
                        "display_height_px": (result.get("window") or {}).get("display_height_px"),
                        "density_dpi": (result.get("window") or {}).get("density_dpi"),
                        "night_mode": (result.get("window") or {}).get("night_mode"),
                    },
                    "instrumentation": result,
                    "screenshot": None,
                    "ok": False,
                }
                report["cells"].append(cell_report)
                errors = validate_cell_result(
                    scenario, cell, result, state_name, state_size, spec)
                if result.get("target_package") != scenario["target_package"]:
                    errors.append(f"instrumentation reported package "
                                  f"{result.get('target_package')}")
                if result.get("scenario") != scenario["name"]:
                    errors.append(f"instrumentation reported scenario {result.get('scenario')}")
                if errors:
                    raise GateError([f"{cell['name']}: {message}" for message in errors])
                screenshot_path = out_dir / f"{cell['name']}.png"
                raw = pull_captured_screenshot(
                    tools, serial, remote_screenshot, screenshot_path)
                image, stats = validate_screenshot(
                    raw, cell["width_px"], cell["height_px"], cell["name"])
                cell_report["screenshot"] = {
                    "file": screenshot_path.name,
                    "width": image.width,
                    "height": image.height,
                    "bytes": len(raw),
                    "sha256": hashlib.sha256(raw).hexdigest(),
                    **stats,
                }
                cell_report["ok"] = True
                images.append(image)
                print(f"{cell['name']}: PASS ({image.width}x{image.height}, "
                      f"night={cell['night']})")
            matrix = compose_matrix(cells, images, out_dir / "app-ui-matrix.png")
            report["matrix"] = matrix
            report["ok"] = True
        except Exception as error:
            primary_error = error
        finally:
            if started:
                tools_for_cleanup = locals().get("tools")
                spec_for_cleanup = locals().get("temp_spec")
                if installed and serial is not None:
                    try:
                        remove_installed_packages(tools_for_cleanup, serial, installed)
                    except Exception as error:
                        cleanup_errors.append(f"package cleanup failed: {error}")
                try:
                    if tools_for_cleanup is not None and spec_for_cleanup is not None:
                        stop_avd(tools_for_cleanup, spec_for_cleanup, args,
                                 env=gate_env, expected_name=expected_name, identity=avd)
                except Exception as error:
                    cleanup_errors.append(f"emulator cleanup failed: {error}")
                    preserve_work = True
        if not preserve_work and work.exists():
            try:
                shutil.rmtree(work)
            except OSError as error:
                preserve_work = True
                cleanup_errors.append(
                    f"temporary directory cleanup failed at {work}: {error}")
        if cleanup_errors:
            cleanup_text = "; ".join(cleanup_errors)
            if primary_error is None:
                primary_error = GateError(cleanup_errors)
            elif isinstance(primary_error, GateError):
                primary_error = GateError(
                    primary_error.errors + [f"cleanup failed: {cleanup_text}"])
            else:
                primary_error = GateError([str(primary_error), f"cleanup failed: {cleanup_text}"])
        if preserve_work:
            recovery = {
                "path": str(work),
                "serial": avd.get("serial") if avd else serial,
                "port": avd.get("port") if avd else None,
                "pid": avd.get("pid") if avd else None,
            }
            report["recovery"] = recovery
            details = ", ".join(
                f"{key}={recovery[key]}"
                for key in ("serial", "port", "pid") if recovery[key] is not None)
            message = f"temporary AVD preserved at {recovery['path']}"
            if details:
                message += f" ({details})"
            if primary_error is None:
                primary_error = GateError([message])
            elif isinstance(primary_error, GateError):
                primary_error = GateError(primary_error.errors + [message])
            else:
                primary_error = GateError([str(primary_error), message])
        if primary_error is not None:
            raise primary_error
    finally:
        if not preserve_work and work.exists():
            shutil.rmtree(work, ignore_errors=True)


def write_report(out_dir, report):
    out_dir = Path(out_dir)
    out_dir.mkdir(parents=True, exist_ok=True)
    target = out_dir / "report.json"
    target.write_text(json.dumps(report, indent=2) + "\n", encoding="utf8", newline="\n")


def run_gate(args):
    out_dir = Path(args.out_dir)
    out_dir.mkdir(parents=True, exist_ok=True)
    matrix_path = out_dir / "app-ui-matrix.png"
    if matrix_path.exists():
        matrix_path.unlink()
    report = {
        "schema_version": 1,
        "ok": False,
        "scenario": None,
        "target_package": None,
        "test_package": None,
        "instrumentation": None,
        "errors": [],
        "cells": [],
    }
    exit_code = 0
    try:
        scenario = load_scenario(args.scenario)
        report["scenario"] = scenario["name"]
        report["target_package"] = scenario["target_package"]
        report["test_package"] = scenario["test_package"]
        report["instrumentation"] = scenario["instrumentation"]
        run_gate_inner(args, scenario, report, out_dir)
        report["ok"] = True
    except Exception as error:
        report["ok"] = False
        exit_code = 1
        if matrix_path.exists():
            matrix_path.unlink()
        if isinstance(error, GateError):
            messages = error.errors
        else:
            messages = [str(error)]
        report["errors"].extend(messages)
        for message in report["errors"]:
            print(f"UI gate failed: {message}", file=sys.stderr)
    finally:
        write_report(out_dir, report)
    if exit_code == 0:
        print(f"UI gate passed: 4 cells; matrix -> {matrix_path}")
    return exit_code


def build_parser():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--apk", required=True, type=Path, help="unsigned target APK")
    group = parser.add_mutually_exclusive_group(required=True)
    group.add_argument("--test-source", type=Path,
                       help="extra instrumentation Java source file or directory")
    group.add_argument("--test-apk", type=Path, help="prebuilt unsigned instrumentation APK")
    parser.add_argument("--scenario", required=True, type=Path)
    parser.add_argument("--out-dir", required=True, type=Path)
    parser.add_argument("--spec", type=Path, default=ROOT / "qa/emulator.json")
    parser.add_argument("--sdk", default=None)
    parser.add_argument("--cores", type=int)
    parser.add_argument("--memory", type=int)
    parser.add_argument("--port", type=int)
    parser.add_argument("--allow-software-gpu", action="store_true")
    parser.add_argument("--expected-name")
    return parser


def main():
    args = build_parser().parse_args()
    return run_gate(args)


if __name__ == "__main__":
    raise SystemExit(main())
