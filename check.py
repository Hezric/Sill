# /// script
# requires-python = ">=3.11"
# dependencies = []
# ///
"""Offline source and Android resource checks. Run from the repository root."""
import argparse
from concurrent.futures import ThreadPoolExecutor
import importlib.util
import io
from pathlib import Path
import re
import sys
import unittest
import xml.etree.ElementTree as ET

ROOT = Path(__file__).resolve().parent
if str(ROOT / "tools") not in sys.path:
    sys.path.insert(0, str(ROOT / "tools"))
import check_cache as cache
import product_policy as policy
import ui_lint


def load_module(name: str, path: Path):
    spec = importlib.util.spec_from_file_location(name, path)
    module = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(module)
    return module


def run_emulator_suite() -> str:
    suite_path = ROOT / "tests/emulator/check.py"
    key = cache.fingerprint(
        "run-emulator",
        files=(suite_path, ROOT / "tools/emulator.py", ROOT / "qa/emulator.json",
               ROOT / "qa/project-name", ROOT / "DESIGN.md"),
    )

    def execute() -> str:
        mod = load_module("sill_emulator_check", suite_path)
        buf = io.StringIO()
        stdout_buf = io.StringIO()
        old_stdout = sys.stdout
        try:
            sys.stdout = stdout_buf
            suite = unittest.defaultTestLoader.loadTestsFromModule(mod)
            result = unittest.TextTestRunner(stream=buf, verbosity=1).run(suite)
        finally:
            sys.stdout = old_stdout
        out = stdout_buf.getvalue() + buf.getvalue()
        if not result.wasSuccessful():
            sys.stdout.write(out)
            raise SystemExit(1)
        return out

    return cache.cached_run("run-emulator", key, execute)


def run_ui_gate_suite() -> str:
    suite_path = ROOT / "tests/ui_gate/check.py"
    key = cache.fingerprint(
        "run-ui-gate",
        files=(suite_path, ROOT / "tools/ui_gate.py", ROOT / "tools/ui_lint.py",
               ROOT / "tools/UiGateSigner.java", ROOT / "qa/emulator.json",
               ROOT / "qa/project-name"),
        dirs=(ROOT / "tests/ui_gate/fixture", ROOT / "instrumentation"),
    )

    def execute() -> str:
        mod = load_module("sill_ui_gate_check", suite_path)
        buf = io.StringIO()
        suite = unittest.defaultTestLoader.loadTestsFromModule(mod)
        result = unittest.TextTestRunner(stream=buf, verbosity=1).run(suite)
        out = buf.getvalue()
        if not result.wasSuccessful():
            sys.stdout.write(out)
            raise SystemExit(1)
        return out

    return cache.cached_run("run-ui-gate", key, execute)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--expected-name")
    args = parser.parse_args()
    tracked, all_files = policy.git_inventory(ROOT)
    policy.sources(ROOT, files=all_files, expected_name=args.expected_name)
    policy.documents(ROOT, False, False, tracked=tracked)
    findings = ui_lint.lint_paths([ROOT / "res"])
    if findings:
        raise SystemExit("UI lint failed:\n" + "\n".join(findings))

    secret = re.compile(rb"-----BEGIN [A-Z ]*PRIVATE KEY-----|gh[pousr]_[\w]{30,}|github_pat_[\w]{30,}|(?i:password|access_token|api_key)\s*[:=]\s*['\"][^'\"]{8,}")
    for name in tracked:
        path = ROOT / name
        if path.suffix in {".key", ".pem", ".p12", ".jks", ".keystore", ".jar", ".apk"} or secret.search(path.read_bytes()):
            raise ValueError(f"Check sensitive input: {name}")
        if path.suffix == ".md":
            for url in re.findall(r"\]\(([^)]+)\)", path.read_text(encoding="utf8")):
                if "://" not in url and not (path.parent / url.split("#")[0]).exists():
                    raise ValueError(f"Broken link in {name}: {url}")

    def tokens(path):
        names = [item.attrib["name"] for item in ET.parse(ROOT / path).getroot()]
        if len(names) != len(set(names)) or any(not key.startswith("sill_") for key in names):
            raise ValueError(f"Invalid or duplicate resource in {path}")
        return set(names)

    if tokens("res/values/colors.xml") != tokens("res/values-night/colors.xml"):
        raise ValueError("Day and night palettes differ")
    if not tokens("res/values-w600dp/dimens.xml") <= tokens("res/values/dimens.xml"):
        raise ValueError("Wide dimension lacks default")

    ui_mod = load_module("sill_ui_check", ROOT / "tests/ui/check.py")
    settings_mod = load_module("sill_settings_check", ROOT / "tests/settings/check.py")
    transport_mod = load_module("sill_transport_check", ROOT / "tests/transport/check.py")

    # The emulator fixtures patch process-wide subprocess and sys attributes.
    emulator_out = run_emulator_suite()
    ui_gate_out = run_ui_gate_suite()
    with ThreadPoolExecutor(max_workers=3) as pool:
        f_settings = pool.submit(settings_mod.run_suite)
        f_transport = pool.submit(transport_mod.run_suite)
        f_ui = pool.submit(ui_mod.run_suite)
        outputs = [emulator_out, ui_gate_out, f_settings.result(), f_transport.result(), f_ui.result()]
    for out in outputs:
        sys.stdout.write(out)
    print("Sill checks passed")


if __name__ == "__main__":
    main()
