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


def java_files(*directories):
    files = []
    for directory in directories:
        files.extend(sorted((ROOT / directory).rglob("*.java")))
    return files


def run(command):
    subprocess.run([str(part) for part in command], check=True, cwd=ROOT)


def main():
    binary = Path(os.environ["JAVA_HOME"]) / "bin"
    javac = binary / "javac"
    java = binary / "java"
    with tempfile.TemporaryDirectory(prefix="sill-transport-") as folder:
        work = Path(folder)
        classes = work / "classes"
        classes.mkdir()
        jvm_sources = (
            java_files("tests/transport/fixtures", "transport", "shizuku",
                       "tests/transport/src")
            + [path for path in java_files("api") if path.name != "Components.java"]
        )
        run([javac, "--release", "11", "-encoding", "UTF-8", "-Xlint:all", "-Werror",
             "-d", classes, *jvm_sources])
        temp = work / "tmp"
        temp.mkdir()
        result = subprocess.run(
            [str(java), "-ea", f"-Djava.io.tmpdir={temp}", "-cp", str(classes),
             "com.hezric.sill.TransportChecks"],
            cwd=ROOT, capture_output=True, text=True, check=False)
        sys.stdout.write(result.stdout)
        if result.stderr:
            sys.stderr.write(result.stderr)
        if result.returncode != 0:
            raise SystemExit(result.returncode)
        if "PASS transport checks:" not in result.stdout:
            raise SystemExit("transport checks did not print a summary")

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
        print("PASS source boundaries: optional adapter isolated")

        android_jar = Path(os.getenv("ANDROID_JAR",
                                     Path(os.environ["ANDROID_HOME"]) / "platforms/android-35/android.jar"))
        compat = work / "compat"
        compat.mkdir()
        compat_sources = java_files("api", "settings", "transport", "shizuku") + [
            ROOT / "tests/transport/fixtures/rikka/shizuku/Shizuku.java",
        ]
        run([javac, "--release", "11", "-encoding", "UTF-8", "-Xlint:all", "-Werror",
             "-cp", android_jar, "-d", compat, *compat_sources])
        print("PASS Android API compatibility compile")


if __name__ == "__main__":
    main()
