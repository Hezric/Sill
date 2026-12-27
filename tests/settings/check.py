# /// script
# requires-python = ">=3.11"
# dependencies = []
# ///
"""Compile settings against the Android SDK and run offline JVM behavior checks."""
from hashlib import sha256
import os
from pathlib import Path
import subprocess
import sys
import tempfile

ROOT = Path(__file__).resolve().parents[2]
if str(ROOT / "tools") not in sys.path:
    sys.path.insert(0, str(ROOT / "tools"))
import check_cache as cache

ORG_JSON_NAME = "json-20240303.jar"
ORG_JSON_SHA256 = "3cf6cd6892e32e2b4c1c39e0f52f5248a2f5b37646fdfbb79a66b46b618414ed"
JAVAC_FLAGS = ("--release", "11", "-Xlint:all", "-Werror", "-encoding", "UTF-8")


def run(*args):
    subprocess.run([str(arg) for arg in args], check=True)


def android_core_classes(javac, android):
    sources = [p for tree in ("api", "settings", "transport") for p in sorted((ROOT / tree).rglob("*.java"))]
    key = cache.fingerprint("javac-android-core", files=sources, tools=(javac, android), extra=JAVAC_FLAGS)
    return cache.cached_dir(
        "javac-android-core",
        key,
        lambda out: run(javac, *JAVAC_FLAGS, "-cp", android, "-d", out, *sources),
    )


def run_suite() -> str:
    binary = Path(os.environ["JAVA_HOME"]) / "bin"
    javac, java = binary / "javac", binary / "java"
    android = Path(os.getenv("ANDROID_JAR", Path(os.environ["ANDROID_HOME"]) / "platforms/android-35/android.jar"))
    json_jar = Path(os.getenv("SILL_ORG_JSON_JAR", str(Path.home() / ".local/share/sill/libs" / ORG_JSON_NAME)))
    if not json_jar.is_file() or sha256(json_jar.read_bytes()).hexdigest() != ORG_JSON_SHA256:
        raise SystemExit("Set SILL_ORG_JSON_JAR to the verified test jar (see README)")

    core_classes = android_core_classes(javac, android)
    test_sources = [
        *sorted((ROOT / "tests/transport/fixtures/android").rglob("*.java")),
        ROOT / "tests/settings/SettingsCheck.java",
    ]
    test_key = cache.fingerprint(
        "javac-settings-test",
        files=test_sources,
        dirs=(core_classes,),
        tools=(javac, json_jar),
        extra=JAVAC_FLAGS,
    )
    compile_cp = os.pathsep.join([str(core_classes), str(json_jar)])
    test_classes = cache.cached_dir(
        "javac-settings-test",
        test_key,
        lambda out: run(javac, *JAVAC_FLAGS, "-cp", compile_cp, "-d", out, *test_sources),
    )

    run_cp = os.pathsep.join([str(test_classes), str(core_classes), str(json_jar)])
    run_key = cache.fingerprint(
        "run-settings",
        files=(Path(__file__),),
        dirs=(core_classes, test_classes),
        tools=(java, json_jar),
    )

    def execute() -> str:
        with tempfile.TemporaryDirectory() as folder:
            result = subprocess.run(
                [str(java), "-ea", f"-Djava.io.tmpdir={folder}", "-cp", run_cp, "com.hezric.sill.SettingsCheck"],
                capture_output=True, text=True, check=False,
            )
        if result.stderr:
            sys.stderr.write(result.stderr)
        if result.returncode != 0:
            sys.stdout.write(result.stdout)
            raise SystemExit(result.returncode)
        return result.stdout

    return cache.cached_run("run-settings", run_key, execute)


def main():
    sys.stdout.write(run_suite())


if __name__ == "__main__":
    main()
