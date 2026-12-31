"""Offline tests for the static UI lint and the host-side UI gate helpers."""
import argparse
import copy
import importlib.util
import json
from pathlib import Path
import shutil
import struct
import sys
import tempfile
import unittest
from unittest.mock import patch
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
        same_packages = copy.deepcopy(base)
        same_packages["test_package"] = same_packages["target_package"]
        cases.append(same_packages)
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
        with self.assertRaisesRegex(ValueError, "project name"):
            gate.derived_spec(raw | {"name": "SillQA"})
        with tempfile.TemporaryDirectory() as folder:
            root = Path(folder) / "Demo"
            spec = root / "qa/emulator.json"
            spec.parent.mkdir(parents=True)
            spec.write_text(json.dumps(raw | {"name": "Demo"}), encoding="utf8")
            self.assertEqual(gate.load_spec(spec, "Demo")["name"], "Demo")
            with self.assertRaisesRegex(ValueError, "project name"):
                gate.load_spec(spec, "DemoQA")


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
        qualified = self.BAD.replace("<LinearLayout", "<android.widget.LinearLayout")
        qualified = qualified.replace("</LinearLayout>", "</android.widget.LinearLayout>")
        findings = lint.lint_xml_text(qualified, "qualified.xml")
        self.assertEqual(len(findings), 1)
        self.assertIn("android.widget.LinearLayout", findings[0])
        qualified_good = self.GOOD.replace("<LinearLayout", "<android.widget.LinearLayout")
        qualified_good = qualified_good.replace("</LinearLayout>", "</android.widget.LinearLayout>")
        self.assertEqual(lint.lint_xml_text(qualified_good, "qualified-good.xml"), [])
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


class EvidenceTest(unittest.TestCase):
    CUR = (12, 200, 916, 300)
    SAFE = [0, 84, 1080, 2448]

    @classmethod
    def make_result(cls):
        scenario = scenario_data()
        anchors = []
        for spec in scenario["anchors"]:
            text = spec["kind"] == "text"
            anchors.append({
                "id": spec["id"],
                "kind": spec["kind"],
                "found": True,
                "matches": 1,
                "attached": True,
                "shown": True,
                "alpha": 1.0,
                "ancestor_alpha": 1.0,
                "width_px": 904,
                "height_px": 100,
                "content_width_px": 872,
                "content_height_px": 80,
                "text": spec.get("text") if text else None,
                "is_text_view": text,
                "has_layout": text,
                "lines": 1 if text else -1,
                "max_lines": spec["max_lines"] if text else -1,
                "ellipsis": 0 if text else -1,
                "line_right": 420.0 if text else -1.0,
                "line_bottom": 60.0 if text else -1.0,
                "layout_width_px": 872 if text else -1,
                "layout_height_px": 60 if text else -1,
                "screen_rect": list(cls.CUR),
                "visible_rect": list(cls.CUR),
                "full_rect": list(cls.CUR),
                "safe_rect": list(cls.SAFE),
                "errors": [],
            })
        overlaps = [{
            "first": "rate_title",
            "second": "rate_value",
            "ancestor_containment": False,
            "overlap": False,
            "first_rect": [12, 200, 400, 300],
            "second_rect": [450, 200, 916, 300],
            "errors": [],
        }]
        spec = gate.derived_spec(json.loads((ROOT / "qa/emulator.json").read_text(
            encoding="utf8")))
        cell = gate.cell_specs(spec)[0]
        result = {
            "ok": True,
            "scenario": scenario["name"],
            "target_package": scenario["target_package"],
            "window": {
                "screen_width_dp": cell["width_dp"],
                "screen_height_dp": 840,
                "density_dpi": spec["display"]["density"],
                "night_mode": cell["night"],
                "window_width_px": cell["width_px"],
                "window_height_px": cell["height_px"],
                "display_width_px": cell["width_px"],
                "display_height_px": cell["height_px"],
            },
            "anchors": anchors,
            "overlaps": overlaps,
            "errors": [],
        }
        return scenario, spec, cell, result

    def test_complete_evidence_passes(self):
        scenario, spec, cell, result = self.make_result()
        self.assertEqual(gate.validate_geometry_evidence(scenario, result), [])
        self.assertEqual(gate.validate_cell_result(
            scenario, cell, result, "CLOSED", [1080, 2520], spec), [])

    def test_missing_anchor_or_overlap_fails(self):
        scenario, spec, cell, result = self.make_result()
        for anchor in scenario["anchors"]:
            missing = copy.deepcopy(result)
            missing["anchors"] = [item for item in missing["anchors"]
                                  if item["id"] != anchor["id"]]
            errors = gate.validate_cell_result(
                scenario, cell, missing, "CLOSED", [1080, 2520], spec)
            self.assertTrue(any(f"anchor evidence missing: {anchor['id']}" in error
                                for error in errors), errors)
        no_anchors = copy.deepcopy(result)
        del no_anchors["anchors"]
        self.assertTrue(any("missing anchors list" in error
                            for error in gate.validate_cell_result(
                                scenario, cell, no_anchors, "CLOSED", [1080, 2520], spec)))
        no_overlaps = copy.deepcopy(result)
        no_overlaps["overlaps"] = []
        errors = gate.validate_cell_result(
            scenario, cell, no_overlaps, "CLOSED", [1080, 2520], spec)
        self.assertTrue(any("overlap evidence missing: rate_title, rate_value" in error
                            for error in errors), errors)
        del no_overlaps["overlaps"]
        self.assertTrue(any("missing overlaps list" in error
                            for error in gate.validate_cell_result(
                                scenario, cell, no_overlaps, "CLOSED", [1080, 2520], spec)))

    def test_forged_or_failed_evidence_fails(self):
        scenario, spec, cell, result = self.make_result()
        extra_anchor = copy.deepcopy(result)
        forged = copy.deepcopy(extra_anchor["anchors"][0])
        forged["id"] = "forged_anchor"
        extra_anchor["anchors"].append(forged)
        self.assertTrue(any("unexpected anchor: forged_anchor" in error
                            for error in gate.validate_geometry_evidence(scenario, extra_anchor)))
        duplicate_anchor = copy.deepcopy(result)
        duplicate_anchor["anchors"].append(copy.deepcopy(duplicate_anchor["anchors"][0]))
        self.assertTrue(any("duplicate anchor: rate_title" in error
                            for error in gate.validate_geometry_evidence(scenario, duplicate_anchor)))
        zero_width = copy.deepcopy(result)
        zero_width["anchors"][0]["width_px"] = 0
        self.assertTrue(any("width_px is 0, expected > 0" in error
                            for error in gate.validate_geometry_evidence(scenario, zero_width)))
        clipped = copy.deepcopy(result)
        clipped["anchors"][0]["visible_rect"] = [12, 200, 500, 300]
        self.assertTrue(any("visible_rect" in error
                            for error in gate.validate_geometry_evidence(scenario, clipped)))
        extra_overlap = copy.deepcopy(result)
        extra_overlap["overlaps"].append({
            "first": "rate_title", "second": "rate_caption",
            "ancestor_containment": False, "overlap": False,
            "first_rect": [12, 200, 400, 300],
            "second_rect": [450, 200, 916, 300], "errors": [],
        })
        self.assertTrue(any("unexpected overlap pair" in error
                            for error in gate.validate_geometry_evidence(scenario, extra_overlap)))
        failed_overlap = copy.deepcopy(result)
        failed_overlap["overlaps"][0]["overlap"] = True
        self.assertTrue(any("reported overlap" in error
                            for error in gate.validate_geometry_evidence(scenario, failed_overlap)))
        intersecting = copy.deepcopy(result)
        intersecting["overlaps"][0]["second_rect"] = [300, 200, 916, 300]
        self.assertTrue(any("rects intersect" in error
                            for error in gate.validate_geometry_evidence(scenario, intersecting)))


class RunLifecycleTest(unittest.TestCase):
    @staticmethod
    def args(folder):
        app = Path(folder) / "app.apk"
        test = Path(folder) / "test.apk"
        app.write_bytes(b"app")
        test.write_bytes(b"test")
        return argparse.Namespace(
            apk=app,
            test_apk=test,
            test_source=None,
            scenario=FIXTURE / "scenario.json",
            out_dir=Path(folder) / "out",
            spec=ROOT / "qa/emulator.json",
            sdk=None,
            cores=None,
            memory=None,
            port=None,
            allow_software_gpu=False,
        )

    def run_gate_with_mocks(self, args, events, packages, install_fail=None,
                            cell_failure=False, env_events=None, identity_events=None,
                            stop_failure=None):
        from contextlib import redirect_stderr, redirect_stdout
        from io import StringIO
        scenario = gate.load_scenario(args.scenario)

        def fake_emulator(command, spec_path, tools, call_args, timeout=360,
                          env=None, expected_name=None):
            events.append(f"emulator:{command}")
            if env_events is not None:
                env_events.append((f"emulator:{command}", env, expected_name,
                                   Path(env["ANDROID_AVD_HOME"]).is_dir()))
            if command == "status":
                return {"avd": "Sill", "serial": None}
            if command == "up":
                return {"avd": "Sill", "serial": "emulator-5580", "reused": False,
                        "pid": 4321, "port": 5580}
            if command == "down":
                return ""
            raise AssertionError(command)

        def fake_install(tools, serial, path):
            events.append(f"install:{Path(path).name}")
            if install_fail and install_fail in Path(path).name:
                raise RuntimeError("simulated install failure")
            return "Success"

        def fake_remove(tools, serial, names):
            events.append("remove:" + ",".join(names))

        def fake_read_posture(tools, serial):
            if cell_failure:
                raise RuntimeError("simulated cell failure")
            return "CLOSED"

        def fake_stop(tools, spec_path, call_args, env=None, expected_name=None,
                      identity=None):
            events.append("stop")
            if env_events is not None:
                env_events.append(("stop", env, expected_name,
                                   Path(env["ANDROID_AVD_HOME"]).is_dir()))
            if identity_events is not None:
                identity_events.append(identity)
            if stop_failure:
                raise RuntimeError(stop_failure)

        patches = [
            patch.object(gate, "discover_tools", return_value={"sdk": ROOT}),
            patch.object(gate, "create_debug_keystore"),
            patch.object(gate, "sign_apk"),
            patch.object(gate, "run_emulator", side_effect=fake_emulator),
            patch.object(gate, "list_installed_packages", return_value=set(packages)),
            patch.object(gate, "install_apk", side_effect=fake_install),
            patch.object(gate, "remove_installed_packages", side_effect=fake_remove),
            patch.object(gate, "stop_avd", side_effect=fake_stop),
            patch.object(gate, "read_posture", side_effect=fake_read_posture),
        ]
        with redirect_stdout(StringIO()), redirect_stderr(StringIO()):
            for item in patches:
                item.start()
            try:
                code = gate.run_gate(args)
            finally:
                for item in reversed(patches):
                    item.stop()
        report = json.loads((args.out_dir / "report.json").read_text(encoding="utf8"))
        return code, report

    def test_existing_target_package_refused_without_uninstall(self):
        with tempfile.TemporaryDirectory() as folder:
            args = self.args(folder)
            events = []
            code, report = self.run_gate_with_mocks(
                args, events, ["org.example.ratecard"])
            self.assertEqual(code, 1)
            self.assertFalse(report["ok"])
            self.assertTrue(any("already has package(s) installed: org.example.ratecard" in error
                                and "clean or dedicated AVD" in error
                                for error in report["errors"]), report["errors"])
            self.assertFalse(any(event.startswith("install:") for event in events))
            self.assertFalse(any(event.startswith("remove:") for event in events))
            self.assertEqual(events[-1], "stop")

    def test_existing_test_package_refused_without_uninstall(self):
        with tempfile.TemporaryDirectory() as folder:
            args = self.args(folder)
            events = []
            code, report = self.run_gate_with_mocks(
                args, events, ["unrelated.package", "org.example.ratecard.gate"])
            self.assertEqual(code, 1)
            self.assertTrue(any("already has package(s) installed: org.example.ratecard.gate" in error
                                for error in report["errors"]), report["errors"])
            self.assertFalse(any(event.startswith("install:") for event in events))
            self.assertFalse(any(event.startswith("remove:") for event in events))

    def test_gate_uses_isolated_temporary_avd_home(self):
        with tempfile.TemporaryDirectory() as folder:
            args = self.args(folder)
            events, env_events = [], []
            code, report = self.run_gate_with_mocks(
                args, events, [], cell_failure=True, env_events=env_events)
            self.assertEqual(code, 1)
            self.assertIn("emulator:status", [event[0] for event in env_events])
            self.assertIn("stop", [event[0] for event in env_events])
            self.assertTrue(all(exists for _, _, _, exists in env_events))
            self.assertTrue(all(expected_name == ROOT.name
                                for _, _, expected_name, _ in env_events))
            homes = {event[1]["ANDROID_AVD_HOME"] for event in env_events}
            self.assertEqual(len(homes), 1)
            avd_home = Path(next(iter(homes)))
            self.assertEqual(avd_home.name, "avd")
            self.assertIn("sill-ui-gate-", str(avd_home))
            self.assertEqual(Path(env_events[0][1]["ANDROID_USER_HOME"]), avd_home.parent)
            self.assertEqual(Path(env_events[0][1]["ANDROID_EMULATOR_HOME"]), avd_home.parent)
            self.assertNotEqual(avd_home, Path.home() / ".android/avd")
            self.assertFalse(avd_home.exists())

    def test_stop_timeout_preserves_temp_avd_and_reports_recovery(self):
        with tempfile.TemporaryDirectory() as folder:
            args = self.args(folder)
            events, env_events, identity_events = [], [], []
            code, report = self.run_gate_with_mocks(
                args, events, [], cell_failure=True, env_events=env_events,
                identity_events=identity_events,
                stop_failure="emulator did not stop within 90 seconds")
            self.assertEqual(code, 1)
            recovery = report["recovery"]
            work = Path(recovery["path"])
            try:
                self.assertIn("temporary AVD preserved at", " ".join(report["errors"]))
                self.assertEqual(recovery["serial"], "emulator-5580")
                self.assertEqual(recovery["port"], 5580)
                self.assertEqual(recovery["pid"], 4321)
                self.assertTrue(work.exists())
                self.assertTrue((work / "android-home" / "avd").is_dir())
                self.assertEqual(identity_events[-1],
                                 {"serial": "emulator-5580", "pid": 4321, "port": 5580})
            finally:
                shutil.rmtree(work, ignore_errors=True)

    def test_startup_interruption_cleans_up_and_removes_temp_dir(self):
        with tempfile.TemporaryDirectory() as folder:
            args = self.args(folder)
            events, env_events, identity_events = [], [], []
            code, report = self.run_gate_with_mocks(
                args, events, [], install_fail="test-signed.apk",
                env_events=env_events, identity_events=identity_events)
            self.assertEqual(code, 1)
            self.assertIn("stop", events)
            self.assertEqual(identity_events,
                             [{"serial": "emulator-5580", "pid": 4321, "port": 5580}])
            avd_home = Path(env_events[0][1]["ANDROID_AVD_HOME"])
            self.assertFalse(avd_home.parent.parent.exists())
            self.assertNotIn("recovery", report)

    def test_stop_avd_does_not_treat_offline_as_stopped(self):
        calls = []

        def fake_run(command, spec_path, tools, call_args, timeout=360,
                     env=None, expected_name=None):
            calls.append(command)
            if command == "down":
                raise RuntimeError("cannot confirm AVD Sill: emulator device state is "
                                   "emulator-5580 offline")
            if command == "status":
                raise RuntimeError("cannot confirm AVD Sill: emulator device state is "
                                   "emulator-5580 offline")
            raise AssertionError(command)

        clock = [0.0]

        def tick():
            clock[0] += 1.0
            return clock[0]

        with patch.object(gate, "run_emulator", side_effect=fake_run), \
                patch.object(gate, "STOP_TIMEOUT", 2), \
                patch.object(gate.time, "monotonic", side_effect=tick), \
                patch.object(gate.time, "sleep"):
            with self.assertRaisesRegex(RuntimeError, "offline"):
                gate.stop_avd({}, ROOT / "spec.json", argparse.Namespace(),
                              identity={"serial": "emulator-5580", "pid": None,
                                        "port": 5580})
        self.assertEqual(calls, ["down", "status"])

    def test_stop_avd_waits_for_tracked_process(self):
        calls = []

        def fake_run(command, spec_path, tools, call_args, timeout=360,
                     env=None, expected_name=None):
            calls.append(command)
            if command == "down":
                return ""
            if command == "status":
                return {"avd": "Sill", "serial": None}
            raise AssertionError(command)

        clock = [0.0]

        def tick():
            clock[0] += 1.0
            return clock[0]

        with patch.object(gate, "run_emulator", side_effect=fake_run), \
                patch.object(gate.emu, "process_alive", return_value=True), \
                patch.object(gate, "STOP_TIMEOUT", 2), \
                patch.object(gate.time, "monotonic", side_effect=tick), \
                patch.object(gate.time, "sleep"):
            with self.assertRaisesRegex(RuntimeError, "still running"):
                gate.stop_avd({}, ROOT / "spec.json", argparse.Namespace(),
                              identity={"serial": "emulator-5580", "pid": 4321,
                                        "port": 5580})
        self.assertEqual(calls, ["down"])

    def test_cleanup_removes_only_packages_installed_this_run(self):
        with tempfile.TemporaryDirectory() as folder:
            args = self.args(folder)
            events = []
            code, report = self.run_gate_with_mocks(
                args, events, ["unrelated.package"], cell_failure=True)
            self.assertEqual(code, 1)
            self.assertTrue(any("simulated cell failure" in error
                                for error in report["errors"]), report["errors"])
            installs = [event for event in events if event.startswith("install:")]
            self.assertEqual(installs, ["install:app-signed.apk", "install:test-signed.apk"])
            removes = [event for event in events if event.startswith("remove:")]
            self.assertEqual(removes,
                             ["remove:org.example.ratecard,org.example.ratecard.gate"])
            self.assertLess(events.index(removes[0]), events.index("stop"))

    def test_failed_test_install_cleans_only_app_installed_this_run(self):
        with tempfile.TemporaryDirectory() as folder:
            args = self.args(folder)
            events = []
            code, report = self.run_gate_with_mocks(
                args, events, [], install_fail="test-signed.apk")
            self.assertEqual(code, 1)
            self.assertTrue(any("simulated install failure" in error
                                for error in report["errors"]), report["errors"])
            removes = [event for event in events if event.startswith("remove:")]
            self.assertEqual(removes, ["remove:org.example.ratecard"])
            self.assertEqual(events[-1], "stop")

    def test_remove_installed_packages_targets_only_given_packages(self):
        calls = []

        def fake_adb(tools, serial, *parts, **kwargs):
            calls.append(parts)
            return "Success"

        with patch.object(gate, "adb", side_effect=fake_adb):
            gate.remove_installed_packages({}, "emulator-5580", ["a.b"])
        self.assertEqual(calls, [("uninstall", "a.b")])

    def test_list_installed_packages_includes_retained_packages(self):
        calls = []

        def fake_adb(tools, serial, *parts, **kwargs):
            calls.append(parts)
            if "-u" in parts:
                return "package:org.example.ratecard\npackage:other.app"
            return "package:other.app"

        with patch.object(gate, "adb", side_effect=fake_adb):
            packages = gate.list_installed_packages({}, "emulator-5580")
        self.assertEqual(packages, {"org.example.ratecard", "other.app"})
        self.assertEqual(calls, [("shell", "pm", "list", "packages"),
                                 ("shell", "pm", "list", "packages", "-u")])

    def test_pull_captured_screenshot_cleans_remote_on_failure(self):
        calls = []
        rm_calls = []

        def fake_adb(tools, serial, *parts, **kwargs):
            calls.append(parts)
            if parts[0] == "pull":
                raise RuntimeError("pull failed")
            return ""

        def fake_run(command, **kwargs):
            rm_calls.append(command)
            return argparse.Namespace(returncode=0)

        remote = "/data/local/tmp/sill-ui-gate-cover-light.png"
        with patch.object(gate, "adb", side_effect=fake_adb), \
                patch.object(gate.subprocess, "run", side_effect=fake_run):
            with self.assertRaisesRegex(RuntimeError, "pull failed"):
                gate.pull_captured_screenshot(
                    {"adb": "adb"}, "emulator-5580", remote, Path("unused"))
        self.assertEqual(calls[0], ("pull", remote, "unused"))
        self.assertEqual(len(rm_calls), 1)
        command = [str(part) for part in rm_calls[0]]
        self.assertIn("rm", command)
        self.assertIn("-f", command)
        self.assertIn(remote, command)

    def test_screenshot_cleanup_runs_when_pull_fails(self):
        calls = []
        rm_calls = []

        def fake_adb(tools, serial, *parts, **kwargs):
            calls.append(parts)
            if parts[0] == "pull":
                raise RuntimeError("pull failed")
            return ""

        def fake_run(command, **kwargs):
            rm_calls.append(command)
            return argparse.Namespace(returncode=0)

        with patch.object(gate, "adb", side_effect=fake_adb), \
                patch.object(gate.subprocess, "run", side_effect=fake_run):
            with self.assertRaisesRegex(RuntimeError, "pull failed"):
                gate.capture_screenshot({"adb": "adb"}, "emulator-5580", Path("unused"))
        self.assertEqual(calls[0][:2], ("shell", "screencap"))
        self.assertEqual(len(rm_calls), 1)
        command = [str(part) for part in rm_calls[0]]
        self.assertIn("rm", command)
        self.assertIn("-f", command)
        self.assertIn("/data/local/tmp/sill-ui-gate.png", command)


class GateHostTest(unittest.TestCase):
    def test_renamed_checkout_uses_canonical_project_name(self):
        import argparse
        from contextlib import redirect_stderr, redirect_stdout
        from io import StringIO
        raw = json.loads((ROOT / "qa/emulator.json").read_text(encoding="utf8"))
        with tempfile.TemporaryDirectory() as folder:
            root = Path(folder) / "feature-one"
            spec = root / "qa/emulator.json"
            spec.parent.mkdir(parents=True)
            (root / "qa/project-name").write_text("Demo\n", encoding="utf8")
            app = Path(folder) / "app.apk"
            test = Path(folder) / "test.apk"
            app.write_bytes(b"app")
            test.write_bytes(b"test")

            def run(name):
                spec.write_text(json.dumps(raw | {"name": name}), encoding="utf8")
                out = Path(folder) / f"out-{name}"
                args = argparse.Namespace(
                    apk=app, test_apk=test, test_source=None,
                    scenario=FIXTURE / "scenario.json", out_dir=out, spec=spec,
                    sdk=None, cores=None, memory=None, port=None,
                    allow_software_gpu=False)
                with patch.object(gate, "discover_tools",
                                  side_effect=RuntimeError("stop-after-spec")), \
                        redirect_stdout(StringIO()), redirect_stderr(StringIO()):
                    code = gate.run_gate(args)
                return code, json.loads((out / "report.json").read_text(encoding="utf8"))

            code, report = run("Demo")
            self.assertEqual(code, 1)
            self.assertEqual(report["errors"], ["stop-after-spec"])
            self.assertEqual(report["spec"]["name"], "Demo")
            code, report = run("feature-one")
            self.assertEqual(code, 1)
            self.assertTrue(any("project name" in error for error in report["errors"]),
                            report["errors"])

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
        env = {"ANDROID_AVD_HOME": "avd-home"}
        with patch.object(gate.subprocess, "run") as run:
            run.return_value = argparse.Namespace(returncode=0, stdout="{}", stderr="")
            gate.run_emulator("up", ROOT / "spec.json", tools, args,
                              env=env, expected_name="Demo")
            command = run.call_args.args[0]
            self.assertIn("--allow-software-gpu", command)
            self.assertIn("--sdk", command)
            self.assertIn("--port", command)
            self.assertIn("--json", command)
            self.assertEqual(command[command.index("--expected-name") + 1], "Demo")
            self.assertEqual(run.call_args.kwargs["env"], env)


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
