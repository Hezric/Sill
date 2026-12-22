# /// script
# requires-python = ">=3.11"
# dependencies = []
# ///
"""Offline source and Android resource checks. Run from the repository root."""
import os
from pathlib import Path
import re
import subprocess
import sys
import tempfile
import xml.etree.ElementTree as ET


def run(*args):
    subprocess.run(args, check=True)


run(sys.executable, "-B", "tools/product_policy.py")
secret = re.compile(rb"-----BEGIN [A-Z ]*PRIVATE KEY-----|gh[pousr]_[\w]{30,}|github_pat_[\w]{30,}|(?i:password|access_token|api_key)\s*[:=]\s*['\"][^'\"]{8,}")
for name in subprocess.check_output(["git", "ls-files", "-z"]).decode().split("\0"):
    if not name:
        continue
    path = Path(name)
    if path.suffix in {".key", ".pem", ".p12", ".jks", ".keystore", ".jar", ".apk"} or secret.search(path.read_bytes()):
        raise ValueError(f"Check sensitive input: {name}")
    if path.suffix == ".md":
        for url in re.findall(r"\]\(([^)]+)\)", path.read_text(encoding="utf8")):
            if "://" not in url and not (path.parent / url.split("#")[0]).exists():
                raise ValueError(f"Broken link in {name}: {url}")


def tokens(path):
    names = [item.attrib["name"] for item in ET.parse(path).getroot()]
    if len(names) != len(set(names)) or any(not key.startswith("sill_") for key in names):
        raise ValueError(f"Invalid or duplicate resource in {path}")
    return set(names)


if tokens("res/values/colors.xml") != tokens("res/values-night/colors.xml"):
    raise ValueError("Day and night palettes differ")
if not tokens("res/values-w600dp/dimens.xml") <= tokens("res/values/dimens.xml"):
    raise ValueError("Wide dimension lacks default")

sdk = Path(os.environ["ANDROID_HOME"])
android = Path(os.getenv("ANDROID_JAR", sdk / "platforms/android-35/android.jar"))
tools = Path(os.getenv("ANDROID_BUILD_TOOLS", sdk / "build-tools/35.0.1"))
javac = Path(os.environ["JAVA_HOME"]) / "bin/javac"
with tempfile.TemporaryDirectory() as folder:
    work = Path(folder)
    run(tools / "aapt2", "compile", "--dir", "res", "-o", work / "res.zip")
    run(tools / "aapt2", "link", "-I", android, "--manifest", "AndroidManifest.xml",
        "--java", work, "-o", work / "test.apk", work / "res.zip")
    run(javac, "--release", "11", "-Xlint:all", "-Werror", "-cp", android, "-d", work,
        *Path("api").rglob("*.java"), *work.rglob("R.java"))
for suite in sorted(Path("tests").glob("*/check.py")):
    run(sys.executable, "-B", suite)
print("Sill checks passed")
