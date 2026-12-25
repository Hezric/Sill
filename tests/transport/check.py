# /// script
# requires-python = ">=3.11"
# dependencies = []
# ///
"""Standalone offline verification for Sill transport and Shizuku adapter."""
import os
from pathlib import Path
import subprocess
import sys
import tempfile

ROOT = Path(__file__).resolve().parents[2]
if str(ROOT / "tools") not in sys.path:
    sys.path.insert(0, str(ROOT / "tools"))
import check_cache as cache

JAVAC_FLAGS = ("--release", "11", "-encoding", "UTF-8", "-Xlint:all", "-Werror")


def java_files(*directories):
    files = []
    for directory in directories:
        files.extend(sorted((ROOT / directory).rglob("*.java")))
    return files


def run(command):
    subprocess.run([str(part) for part in command], check=True, cwd=ROOT)


def run_suite() -> str:
    binary = Path(os.environ["JAVA_HOME"]) / "bin"
    javac = binary / "javac"
    java = binary / "java"
    jvm_sources = (
        java_files("tests/transport/fixtures", "transport", "shizuku",
                   "tests/transport/src")
        + [path for path in java_files("api") if path.name != "Components.java"]
    )
    jvm_key = cache.fingerprint("javac-transport-jvm", files=jvm_sources, tools=(javac,), extra=JAVAC_FLAGS)
    classes = cache.cached_dir(
        "javac-transport-jvm",
        jvm_key,
        lambda out: run([javac, *JAVAC_FLAGS, "-d", out, *jvm_sources]),
    )

    run_key = cache.fingerprint(
        "run-transport",
        files=(Path(__file__),),
        dirs=(classes,),
        tools=(java,),
    )

    def execute() -> str:
        with tempfile.TemporaryDirectory(prefix="sill-transport-") as folder:
            result = subprocess.run(
                [str(java), "-ea", f"-Djava.io.tmpdir={folder}", "-cp", str(classes),
                 "com.hezric.sill.TransportChecks"],
                cwd=ROOT, capture_output=True, text=True, check=False)
        if result.stderr:
            sys.stderr.write(result.stderr)
        if result.returncode != 0:
            sys.stdout.write(result.stdout)
            raise SystemExit(result.returncode)
        if "PASS transport checks:" not in result.stdout:
            raise SystemExit("transport checks did not print a summary")
        return result.stdout

    chunks = [cache.cached_run("run-transport", run_key, execute)]

    for path in java_files("api", "transport"):
        if "rikka.shizuku" in path.read_text(encoding="utf8"):
            raise SystemExit(f"optional adapter leaked into {path.relative_to(ROOT)}")
    for path in java_files("shizuku"):
        text = path.read_text(encoding="utf8")
        for token in ("ProcessBuilder", "Runtime.getRuntime", "ShizukuBinderWrapper",
                      ".transact("):
            if token in text:
                raise SystemExit(
                    f"forbidden shell capability {token} in {path.relative_to(ROOT)}")
    chunks.append("PASS source boundaries: optional adapter isolated\n")

    android_jar = Path(os.getenv("ANDROID_JAR",
                                 Path(os.environ["ANDROID_HOME"]) / "platforms/android-35/android.jar"))
    core_sources = java_files("api", "settings", "transport")
    core_key = cache.fingerprint(
        "javac-android-core",
        files=core_sources,
        tools=(javac, android_jar),
        extra=("--release", "11", "-Xlint:all", "-Werror", "-encoding", "UTF-8"),
    )
    core_classes = cache.cached_dir(
        "javac-android-core",
        core_key,
        lambda out: run([javac, "--release", "11", "-Xlint:all", "-Werror", "-encoding", "UTF-8",
                         "-cp", android_jar, "-d", out, *core_sources]),
    )
    shizuku_sources = java_files("shizuku") + [
        ROOT / "tests/transport/fixtures/rikka/shizuku/Shizuku.java",
    ]
    compat_cp = os.pathsep.join([str(core_classes), str(android_jar)])
    compat_key = cache.fingerprint(
        "javac-transport-compat",
        files=shizuku_sources,
        dirs=(core_classes,),
        tools=(javac, android_jar),
        extra=JAVAC_FLAGS,
    )
    cache.cached_dir(
        "javac-transport-compat",
        compat_key,
        lambda out: run([javac, *JAVAC_FLAGS, "-cp", compat_cp, "-d", out, *shizuku_sources]),
    )
    chunks.append("PASS Android API compatibility compile\n")
    return "".join(chunks)


def main():
    sys.stdout.write(run_suite())


if __name__ == "__main__":
    main()
