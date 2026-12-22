# /// script
# requires-python = ">=3.11"
# dependencies = []
# ///
"""Compile settings against the Android SDK and run offline JVM behavior checks."""
from hashlib import sha256
import os
from pathlib import Path
import subprocess
import tempfile

ROOT = Path(__file__).resolve().parents[2]
ORG_JSON_NAME = "json-20240303.jar"
ORG_JSON_SHA256 = "3cf6cd6892e32e2b4c1c39e0f52f5248a2f5b37646fdfbb79a66b46b618414ed"


def run(*args):
    subprocess.run([str(arg) for arg in args], check=True)


def main():
    binary = Path(os.environ["JAVA_HOME"]) / "bin"
    javac, java = binary / "javac", binary / "java"
    android = Path(os.getenv("ANDROID_JAR", Path(os.environ["ANDROID_HOME"]) / "platforms/android-35/android.jar"))
    json_jar = Path(os.getenv("SILL_ORG_JSON_JAR", ROOT / ".local-state/libs" / ORG_JSON_NAME))
    if not json_jar.is_file() or sha256(json_jar.read_bytes()).hexdigest() != ORG_JSON_SHA256:
        raise SystemExit("Set SILL_ORG_JSON_JAR to the verified test jar (see README)")
    with tempfile.TemporaryDirectory() as folder:
        work = Path(folder)
        flags = ["--release", "11", "-Xlint:all", "-Werror", "-encoding", "UTF-8"]
        run(javac, *flags, "-cp", android, "-d", work,
            *(p for tree in ("api", "settings", "transport") for p in (ROOT / tree).rglob("*.java")))
        cp = os.pathsep.join([folder, str(json_jar)])
        run(javac, *flags, "-cp", cp, "-d", work,
            *(ROOT / "tests/transport/fixtures/android").rglob("*.java"),
            ROOT / "tests/settings/SettingsCheck.java")
        run(java, "-ea", f"-Djava.io.tmpdir={work}", "-cp", cp, "com.hezric.sill.SettingsCheck")


if __name__ == "__main__":
    main()
