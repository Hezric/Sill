# /// script
# requires-python = ">=3.11"
# dependencies = []
# ///
"""Build the synthetic good or bad unsigned APK for the UI geometry gate."""
import argparse
from pathlib import Path
import shutil
import sys
import tempfile

FIXTURE = Path(__file__).resolve().parent
ROOT = FIXTURE.parents[2]
if str(ROOT / "tools") not in sys.path:
    sys.path.insert(0, str(ROOT / "tools"))
import ui_gate


def build(variant, output, sdk=None):
    tools = ui_gate.discover_tools(argparse.Namespace(sdk=sdk))
    with tempfile.TemporaryDirectory(prefix="sill-fixture-build-") as folder:
        res = Path(folder) / "res"
        shutil.copytree(FIXTURE / "res", res)
        layouts = res / "layout"
        selected = (layouts / f"activity_{variant}.xml").read_text(encoding="utf8")
        (layouts / "activity_main.xml").write_text(selected, encoding="utf8", newline="\n")
        for path in layouts.glob("activity_good.xml"):
            path.unlink()
        for path in layouts.glob("activity_bad.xml"):
            path.unlink()
        sources = sorted((FIXTURE / "src").rglob("*.java"))
        return ui_gate.build_unsigned_apk(
            tools, FIXTURE / "AndroidManifest.xml", sources, output, res_dir=res)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--variant", choices=("good", "bad"), required=True)
    parser.add_argument("--output", type=Path, required=True)
    parser.add_argument("--sdk", default=None)
    args = parser.parse_args()
    result = build(args.variant, args.output, args.sdk)
    print(f"Built unsigned fixture ({args.variant}): {result}")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
