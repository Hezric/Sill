"""Offline tests for the static UI lint and the host-side UI gate helpers."""
import argparse
import copy
import importlib.util
import json
from pathlib import Path
import struct
import sys
import tempfile
import unittest
import zipfile
import zlib

ROOT = Path(__file__).resolve().parents[2]
if str(ROOT / "tools") not in sys.path:
    sys.path.insert(0, str(ROOT / "tools"))
import emulator as emu
import ui_gate as gate
import ui_lint as lint

FIXTURE = ROOT / "tests/ui_gate/fixture"


def scenario_data():
    return json.loads((FIXTURE / "scenario.json").read_text(encoding="utf8"))


def encoded_png(width, height, pixel, filter_type=0):
    bpp = 3
    rows = []
    previous = bytearray(width * bpp)
    for y in range(height):
        row = bytearray()
        for x in range(width):
            row.extend(pixel(x, y))
        filtered = bytearray(row)
        if filter_type == 0:
            pass
        elif filter_type == 2:
            filtered = bytearray((a - b) & 0xff for a, b in zip(row, previous))
        elif filter_type == 1:
            for index in range(len(filtered)):
                left = row[index - bpp] if index >= bpp else 0
                filtered[index] = (row[index] - left) & 0xff
        elif filter_type == 3:
            for index in range(len(filtered)):
                left = row[index - bpp] if index >= bpp else 0
                filtered[index] = (row[index] - ((left + previous[index]) >> 1)) & 0xff
        elif filter_type == 4:
            for index in range(len(filtered)):
                left = row[index - bpp] if index >= bpp else 0
                up = previous[index]
                corner = previous[index - bpp] if index >= bpp else 0
                estimate = left + up - corner
                pa = abs(estimate - left)
                pb = abs(estimate - up)
                pc = abs(estimate - corner)
                predictor = left if pa <= pb and pa <= pc else (up if pb <= pc else corner)
                filtered[index] = (row[index] - predictor) & 0xff
        rows.append(bytes([filter_type]) + bytes(filtered))
        previous = row

    def chunk(kind, payload):
        return (struct.pack(">I", len(payload)) + kind + payload
                + struct.pack(">I", zlib.crc32(kind + payload) & 0xffffffff))

    return (gate.PNG_SIGNATURE
            + chunk(b"IHDR", struct.pack(">IIBBBBB", width, height, 8, 2, 0, 0, 0))
            + chunk(b"IDAT", zlib.compress(b"".join(rows)))
            + chunk(b"IEND", b""))


class ScenarioTest(unittest.TestCase):
    def test_fixture_scenario(self):
        data = scenario_data()
        self.assertIs(gate.validate_scenario(data), data)
        loaded = gate.load_scenario(FIXTURE / "scenario.json")
        self.assertEqual(loaded["name"], "rate-card")
        self.assertEqual(loaded["non_overlapping"], [["rate_title", "rate_value"]])

    def test_rejects_invalid_scenarios(self):
        base = scenario_data()
        cases = []
        cases.append(base | {"schema_version": 2})
        cases.append(base | {"schema_version": True})
        cases.append(base | {"name": "bad/name"})
        cases.append(base | {"target_package": "not-a-package"})
        cases.append(base | {"extra": 1})
        cases.append(base | {"anchors": []})
        duplicate = copy.deepcopy(base)
        duplicate["anchors"].append(copy.deepcopy(duplicate["anchors"][0]))
        cases.append(duplicate)
        bad_id = copy.deepcopy(base)
        bad_id["anchors"][0]["id"] = "Bad-Id"
        cases.append(bad_id)
        missing_lines = copy.deepcopy(base)
        del missing_lines["anchors"][0]["max_lines"]
        cases.append(missing_lines)
        bad_view = copy.deepcopy(base)
        bad_view["anchors"][2]["max_lines"] = 1
        cases.append(bad_view)
        bad_pair = copy.deepcopy(base)
        bad_pair["non_overlapping"] = [["rate_title", "missing"]]
        cases.append(bad_pair)
        duplicate_pair = copy.deepcopy(base)
        duplicate_pair["non_overlapping"] = [["rate_title", "rate_value"],
                                             ["rate_value", "rate_title"]]
        cases.append(duplicate_pair)
        for case in cases:
            with self.subTest(case=case), self.assertRaises(ValueError):
                gate.validate_scenario(case)

    def test_cells_and_derived_spec(self):
        raw = json.loads((ROOT / "qa/emulator.json").read_text(encoding="utf8"))
        spec = gate.derived_spec(raw)
        self.assertEqual(spec["provisions"], [])
        self.assertNotIn("night", spec.get("settings", {}))
        self.assertEqual(spec["settings"]["animator_duration_scale"], 0)
        cells = gate.cell_specs(spec)
        self.assertEqual([cell["name"] for cell in cells], list(gate.CELL_NAMES))
        self.assertEqual([cell["posture"] for cell in cells],
                         ["CLOSED", "CLOSED", "OPENED", "OPENED"])
        self.assertEqual([cell["night"] for cell in cells], ["no", "yes", "no", "yes"])
        self.assertEqual([cell["width_dp"] for cell in cells], [360, 360, 680, 680])
        self.assertEqual([cell["width_px"] for cell in cells], [1080, 1080, 2040, 2040])
        self.assertEqual([cell["height_px"] for cell in cells], [2520] * 4)


class LintTest(unittest.TestCase):
    GOOD = """<LinearLayout xmlns:android="http://schemas.android.com/apk/res/android"
        android:orientation="horizontal" android:layout_width="match_parent"
        android:layout_height="wrap_content">
      <TextView android:id="@+id/title" android:layout_width="0dp"
        android:layout_height="wrap_content" android:layout_weight="1"/>
      <TextView android:id="@+id/value" android:layout_width="wrap_content"
        android:layout_height="wrap_content"/>
    </LinearLayout>"""

    BAD = """<LinearLayout xmlns:android="http://schemas.android.com/apk/res/android"
        android:orientation="horizontal" android:layout_width="match_parent"
        android:layout_height="wrap_content">
      <TextView android:id="@+id/title" android:layout_width="0dp"
        android:layout_height="wrap_content" android:layout_weight="1"/>
      <TextView android:id="@+id/value" android:layout_width="match_parent"
        android:layout_height="wrap_content"/>
    </LinearLayout>"""

    def test_horizontal_mix(self):
        self.assertEqual(lint.lint_xml_text(self.GOOD, "good.xml"), [])
        findings = lint.lint_xml_text(self.BAD, "bad.xml")
        self.assertEqual(len(findings), 1)
        self.assertIn("bad.xml", findings[0])
        self.assertIn("rate_title" if "rate_title" in findings[0] else "title", findings[0])
        self.assertIn("value", findings[0])
        default_orientation = self.BAD.replace(
            'android:orientation="horizontal" ', "")
        self.assertEqual(len(lint.lint_xml_text(default_orientation, "default.xml")), 1)
        vertical = self.BAD.replace("horizontal", "vertical")
        self.assertEqual(lint.lint_xml_text(vertical, "vertical.xml"), [])

    def test_weight_edges(self):
        zero_weight = self.BAD.replace('android:layout_weight="1"', 'android:layout_weight="0"')
        self.assertEqual(lint.lint_xml_text(zero_weight, "zero.xml"), [])
        same_child = """<LinearLayout xmlns:android="http://schemas.android.com/apk/res/android"
            android:orientation="horizontal">
          <TextView android:layout_width="match_parent" android:layout_height="wrap_content"
            android:layout_weight="1"/>
        </LinearLayout>"""
        self.assertEqual(lint.lint_xml_text(same_child, "single.xml"), [])
        fill_parent = self.BAD.replace('android:layout_width="match_parent"',
                                       'android:layout_width="fill_parent"')
        self.assertEqual(len(lint.lint_xml_text(fill_parent, "legacy.xml")), 1)
        self.assertIn("invalid XML", lint.lint_xml_text("<LinearLayout>", "broken.xml")[0])

    def test_repository_and_fixture_layouts(self):
        self.assertEqual(lint.lint_paths([ROOT / "res"]), [])
        self.assertEqual(lint.lint_paths([FIXTURE / "res/layout/activity_good.xml"]), [])
        findings = lint.lint_paths([FIXTURE / "res/layout/activity_bad.xml"])
        self.assertEqual(len(findings), 1)
        self.assertIn("rate_value", findings[0])
        self.assertIn("rate_title", findings[0])
        with tempfile.TemporaryDirectory() as folder:
            path = Path(folder) / "layout.xml"
            path.write_text(self.BAD, encoding="utf8")
            self.assertTrue(lint.lint_paths([path]))
            path.write_text(self.GOOD, encoding="utf8")
            self.assertEqual(lint.lint_paths([path]), [])
            self.assertTrue(lint.lint_paths([Path(folder) / "missing.xml"]))


class PngTest(unittest.TestCase):
    @staticmethod
    def pattern(x, y):
        return ((x * 7) % 256, (y * 11) % 256, ((x + y) * 3) % 256)

    def test_round_trip_and_filters(self):
        source = gate.Image(24, 16, b"".join(bytes(self.pattern(x, y))
                                             for y in range(16) for x in range(24)))
        plain = gate.encode_png(source)
        decoded = gate.decode_png(plain)
        self.assertEqual((decoded.width, decoded.height), (24, 16))
        self.assertEqual(decoded.rgb, source.rgb)
        for filter_type in (0, 1, 2, 3, 4):
            with self.subTest(filter_type=filter_type):
                data = encoded_png(12, 8, self.pattern, filter_type)
                image = gate.decode_png(data)
                self.assertEqual(image.width, 12)
                self.assertEqual(image.height, 8)
                for y in range(8):
                    for x in range(12):
                        index = (y * 12 + x) * 3
                        self.assertEqual(tuple(image.rgb[index:index + 3]),
                                         self.pattern(x, y))
        for bad in (b"not-a-png", plain[:-8], plain[:20] + bytes([plain[20] ^ 1]) + plain[21:]):
            with self.subTest(length=len(bad)), self.assertRaises(Exception):
                gate.decode_png(bad)

    def test_screenshot_validation(self):
        blank = gate.Image(20, 30, bytes((12, 14, 16)) * 600)
        with self.assertRaisesRegex(ValueError, "blank"):
            gate.validate_screenshot(gate.encode_png(blank), 20, 30, "blank")
        patterned = gate.Image(40, 80, b"".join(
            bytes(self.pattern(x, y)) for y in range(80) for x in range(40)))
        image, stats = gate.validate_screenshot(
            gate.encode_png(patterned), 40, 80, "pattern")
        self.assertEqual((image.width, image.height), (40, 80))
        self.assertTrue(stats["non_blank"])
        with self.assertRaisesRegex(ValueError, "expected 41x80"):
            gate.validate_screenshot(gate.encode_png(patterned), 41, 80, "wrong")
        with self.assertRaisesRegex(ValueError, "empty screenshot"):
            gate.validate_screenshot(b"", 40, 80, "empty")

    def test_matrix_composition(self):
        cells = [
            {"name": "cover-light", "posture": "CLOSED", "width_px": 40,
             "height_px": 80, "width_dp": 20, "night": "no"},
            {"name": "cover-dark", "posture": "CLOSED", "width_px": 40,
             "height_px": 80, "width_dp": 20, "night": "yes"},
            {"name": "inner-light", "posture": "OPENED", "width_px": 80,
             "height_px": 80, "width_dp": 40, "night": "no"},
            {"name": "inner-dark", "posture": "OPENED", "width_px": 80,
             "height_px": 80, "width_dp": 40, "night": "yes"},
        ]
        images = []
        for index, cell in enumerate(cells):
            image = gate.Image(cell["width_px"], cell["height_px"], bytes(
                ((40 + index * 30) % 256, 90, 140) * (cell["width_px"] * cell["height_px"])))
            images.append(image)
        with tempfile.TemporaryDirectory() as folder:
            destination = Path(folder) / "app-ui-matrix.png"
            info = gate.compose_matrix(cells, images, destination)
            matrix = gate.decode_png(destination.read_bytes())
            self.assertEqual(matrix.width, 32 * 2 + 2 * 80 + 28)
            self.assertEqual(matrix.height, 32 * 2 + 96 + (150 + 80) + 28 + (150 + 80))
            self.assertEqual(info["width"], matrix.width)
            self.assertEqual(info["height"], matrix.height)
            self.assertTrue(gate.image_stats(matrix)["non_blank"])
            with self.assertRaises(ValueError):
                gate.compose_matrix(cells[:3], images[:3], destination)


class GateHostTest(unittest.TestCase):
    def test_instrumentation_output(self):
        payload = {"ok": True, "window": {"screen_width_dp": 360}}
        output = ("INSTRUMENTATION_STATUS_CODE: -1\n"
                  "INSTRUMENTATION_RESULT: ui_gate_result="
                  + json.dumps(payload, separators=(",", ":"))
                  + "\nINSTRUMENTATION_CODE: -1\n")
        self.assertEqual(gate.parse_instrumentation_output(output), payload)
        quoted = 'INSTRUMENTATION_RESULT: ui_gate_result="{\\"ok\\":true}"\n'
        self.assertEqual(gate.parse_instrumentation_output(quoted), {"ok": True})
        for bad in ("", "INSTRUMENTATION_RESULT: other=1",
                    "INSTRUMENTATION_FAILED: nope",
                    "INSTRUMENTATION_ABORTED: boom"):
            with self.subTest(bad=bad), self.assertRaises(RuntimeError):
                gate.parse_instrumentation_output(bad)

    def test_invalid_run_writes_report_without_matrix(self):
        import argparse
        from contextlib import redirect_stderr, redirect_stdout
        from io import StringIO
        with tempfile.TemporaryDirectory() as folder:
            out = Path(folder) / "out"
            args = argparse.Namespace(
                apk=Path(folder) / "missing.apk",
                test_apk=None,
                test_source=FIXTURE / "instrumentation",
                scenario=FIXTURE / "scenario.json",
                out_dir=out,
                spec=ROOT / "qa/emulator.json",
                sdk=None,
                cores=None,
                memory=None,
                port=None,
                allow_software_gpu=False,
            )
            with redirect_stdout(StringIO()), redirect_stderr(StringIO()):
                code = gate.run_gate(args)
            self.assertEqual(code, 1)
            report = json.loads((out / "report.json").read_text(encoding="utf8"))
            self.assertFalse(report["ok"])
            self.assertTrue(report["errors"])
            self.assertFalse((out / "app-ui-matrix.png").exists())

    def test_emulator_command_flags(self):
        import argparse
        from unittest.mock import patch
        tools = {"sdk": ROOT / "sdk", "adb": ROOT / "sdk/adb"}
        args = argparse.Namespace(allow_software_gpu=True, cores=4, memory=4096, port=5580)
        with patch.object(gate.subprocess, "run") as run:
            run.return_value = argparse.Namespace(returncode=0, stdout="{}", stderr="")
            gate.run_emulator("up", ROOT / "spec.json", tools, args)
            command = run.call_args.args[0]
            self.assertIn("--allow-software-gpu", command)
            self.assertIn("--sdk", command)
            self.assertIn("--port", command)
            self.assertIn("--json", command)


class CompilationTest(unittest.TestCase):
    def test_instrumentation_sources_compile(self):
        tools = gate.discover_tools(argparse.Namespace(sdk=None))
        sources = (sorted((ROOT / "instrumentation").rglob("*.java"))
                   + sorted((FIXTURE / "instrumentation").rglob("*.java")))
        with tempfile.TemporaryDirectory() as folder:
            gate.run_command([tools["javac"], "--release", "11", "-Xlint:all", "-Werror",
                              "-encoding", "UTF-8", "-cp", tools["android_jar"],
                              "-d", folder, *sources])

    def test_fixture_builds_good_and_bad_apks(self):
        spec = importlib.util.spec_from_file_location("fixture_build", FIXTURE / "build.py")
        module = importlib.util.module_from_spec(spec)
        spec.loader.exec_module(module)
        with tempfile.TemporaryDirectory() as folder:
            for variant in ("good", "bad"):
                target = Path(folder) / f"{variant}.apk"
                module.build(variant, target)
                with zipfile.ZipFile(target) as archive:
                    names = set(archive.namelist())
                    self.assertIn("AndroidManifest.xml", names)
                    self.assertIn("classes.dex", names)
                    self.assertIn("resources.arsc", names)


if __name__ == "__main__":
    unittest.main()
