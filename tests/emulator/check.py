"""No SDK, device or network access."""
import json
from pathlib import Path
import subprocess
import sys
import tempfile
import unittest
from unittest.mock import Mock, patch

sys.path.insert(0, str(Path("tools").resolve()))
import emulator as em

SPEC = Path("qa/emulator.json")
DESIGN = Path("DESIGN.md")
STATES = """Supported states: [
  DeviceState{identifier=0, name='CLOSED', app_accessible=true, cancel_when_requester_not_on_top=false},
  DeviceState{identifier=1, name='HALF_OPENED', app_accessible=true, cancel_when_requester_not_on_top=false},
  DeviceState{identifier=2, name='OPENED', app_accessible=true, cancel_when_requester_not_on_top=false},
  DeviceState{identifier=3, name='REAR_DISPLAY_MODE', app_accessible=true, cancel_when_requester_not_on_top=false},
]"""


def panel(identifier, size, state, kind="INTERNAL"):
    return (f'  DisplayDeviceInfo{{"Built-in Screen": uniqueId="local:{identifier}", {size}, modeId 1,\n'
            f'    type {kind}, address {{port={identifier}, model=0x1}}, '
            f'deviceProductInfo DeviceProductInfo{{name=EMU_display_{identifier}}},\n'
            f'    state {state}, committedState {state}, displayShape DisplayShape{{displayWidth=1080}}}}\n')


class EmulatorTest(unittest.TestCase):
    def setUp(self):
        temp = tempfile.TemporaryDirectory()
        self.addCleanup(temp.cleanup)
        self.root = Path(temp.name)
        self.spec = json.loads(SPEC.read_text()) | {"name": "DemoQA"}

    def test_contract(self):
        with patch.object(sys, "argv", ["emulator.py", "validate", str(SPEC), "--design-md", str(DESIGN)]):
            em.main()
        for width in range(2036, 2161):
            self.spec["display"]["width"] = width
            if width != 2040:
                with self.assertRaises(ValueError):
                    em.validate(self.spec, DESIGN)
        self.spec["display"]["width"] = 2040
        other = self.root / "design.md"
        other.write_text("QA widths: 360dp / 720dp")
        with self.assertRaises(ValueError):
            em.validate(self.spec, other)

    def test_explicit_identity(self):
        for name in ("DemoQA", "DemoUI", "Demo-Fold7", "feature-one"):
            em.validate(self.spec | {"name": name})
            em.validate(self.spec | {"name": name}, expected_name=name)
            with self.assertRaisesRegex(ValueError, "unexpected AVD name"):
                em.validate(self.spec | {"name": name}, expected_name="Demo")
        spec = self.root / "emulator.json"
        spec.write_text(json.dumps(self.spec), encoding="utf8")
        with patch.object(sys, "argv", ["emulator.py", "validate", str(spec),
                                         "--expected-name", "DemoQA"]):
            em.main()
        with patch.object(sys, "argv", ["emulator.py", "validate", str(spec),
                                         "--expected-name", "Demo"]), self.assertRaises(SystemExit):
            em.main()

    def test_untrusted_fields(self):
        for key, value in [("schema_version", True), ("name", "../demo"), ("name", "a b"),
                           ("system_image", "bad&cmd"), ("gpu", "auto"), ("extra", 1),
                           ("settings", {"night": "no; id"}), ("provisions", [None])]:
            with self.subTest(key=key), self.assertRaises(ValueError):
                em.validate(self.spec | {key: value})
        for section, key, bad in [("display", "density", False), ("display", "fold_height", 3000),
                                  ("resources", "min_cores", 9), ("resources", "disk_gb", 0)]:
            with self.assertRaises(ValueError):
                em.validate(self.spec | {section: self.spec[section] | {key: bad}})
        for key, value in [("url", "https://example.org/test.apk"), ("sha256", "abc"),
                           ("start_command", "id")]:
            with self.assertRaises(ValueError):
                em.validate(self.spec | {"provisions": [self.spec["provisions"][0] | {key: value}]})

    def test_renderer(self):
        ini = self.root / "hardware-qemu.ini"
        ini.write_text("hw.gpu.enabled = true\nhw.gpu.mode = host\n")
        good = "GLES: Google, Android Emulator OpenGL ES Translator (NVIDIA), OpenGL ES 3.2"
        self.assertIn("NVIDIA", em.renderer(good, ini))
        for bad in ("SwiftShader", "LAVAPIPE", "llvmpipe", "softpipe", "Software Rasterizer"):
            with self.assertRaises(ValueError):
                em.renderer(good.replace("NVIDIA", bad), ini)
        for missing in ("", "GLES: unknown", "GLES: vendor, , version"):
            with self.assertRaises(ValueError):
                em.renderer(missing, ini)
        ini.write_text("hw.gpu.enabled=true\nhw.gpu.mode=auto")
        with self.assertRaises(ValueError):
            em.renderer(good, ini)

    def test_down(self):
        adb = Mock(side_effect=["List of devices attached\nemulator-5580\tdevice\n"
                                "phone\tdevice\nemulator-5582\tdevice", "Demo2\nOK", "Demo\nOK",
                                "Demo\nOK", "OK"])
        em.down(adb, "Demo")
        self.assertEqual(adb.call_args.args, ("-s", "emulator-5582", "emu", "kill"))
        for last in ("Other", "Demo"):
            adb = Mock(side_effect=["emulator-5580 device\nemulator-5582 device",
                                    "Demo\nOK", last + "\nOK", "Other\nOK"])
            with self.assertRaises(ValueError):
                em.down(adb, "Demo")
            self.assertNotIn("kill", str(adb.call_args_list))

    def test_status_windows_line_endings(self):
        serial = "emulator-5580"
        outputs = ["List of devices attached\n" + serial + "\tdevice",
                   "DemoQA\nOK", "GLES: Google, Test GPU, OpenGL ES 3.2", "123 456"]
        script = "import sys; sys.stdout.buffer.write(bytes.fromhex(sys.argv[1]))"
        for ending in (b"\n", b"\r\n", b"\r\r\n"):
            with self.subTest(ending=ending):
                responses = iter(outputs)

                def fake_run(args, **kwargs):
                    data = next(responses).encode().replace(b"\n", ending) + ending + ending
                    return subprocess.CompletedProcess(args, 0, stdout=data, stderr=b"")

                def adb(*parts):
                    with patch.object(em.subprocess, "run", side_effect=fake_run):
                        return em.run("adb", *parts)

                result = em.operate(self.spec, Mock(command="status"), self.root, adb)
                self.assertEqual(result, {"avd": "DemoQA", "serial": serial,
                                          "gpu_renderer": "Test GPU", "shizuku_running": True})
                path = "/data/app/~~abc==/moe.shizuku.privileged.api-123=="
                data = ("package:" + path + "/base.apk").encode() + ending + ending
                output = em.run(sys.executable, "-c", script, data.hex())
                self.assertEqual(em.starter(output, self.spec["system_image"]),
                                 path + "/lib/x86_64/libshizuku.so")

    def test_digest(self):
        item = self.spec["provisions"][0]
        (self.root / (item["sha256"] + ".apk")).write_bytes(b"corrupt")
        with patch.object(em, "download", return_value=b"wrong"), self.assertRaises(ValueError):
            em.fetch(item, self.root)

    def test_starter(self):
        path = "/data/app/~~abc==/moe.shizuku.privileged.api-123=="
        self.assertEqual(em.starter("package:" + path + "/base.apk", self.spec["system_image"]),
                         path + "/lib/x86_64/libshizuku.so")
        for bad in ("", path + ";id", "/data/local/tmp", path.replace("123", "../")):
            with self.assertRaises(ValueError):
                em.starter("package:" + bad + "/base.apk", self.spec["system_image"])

    def test_shizuku(self):
        path = "/data/app/~~abc==/moe.shizuku.privileged.api-123=="
        for live in (False, True):
            shell = Mock(side_effect=["123"] if live else ["", "package:" + path + "/base.apk", "", "123"])
            device = Mock()
            with patch.object(em, "fetch", return_value="release.apk"):
                em.provision(self.spec | {"settings": {}}, device, shell, Mock(apk=None))
            device.assert_called_once_with("install", "-r", "release.apk")
            self.assertEqual(shell.call_args.args, ("pidof shizuku_server || true",))
            self.assertEqual("libshizuku.so" in str(shell.call_args_list), not live)

    def test_offline_and_unauthorized_are_not_stopped(self):
        for state in ("offline", "unauthorized"):
            adb = Mock(return_value=f"List of devices attached\nemulator-5580\t{state}\n")
            with self.subTest(state=state), self.assertRaisesRegex(ValueError, state):
                em.find(adb, "DemoQA")
            with self.subTest(down=state), self.assertRaisesRegex(ValueError, state):
                em.down(adb, "DemoQA")
            self.assertFalse(any("kill" in str(call) for call in adb.call_args_list))
            with self.subTest(status=state), self.assertRaisesRegex(ValueError, state):
                em.operate(self.spec, Mock(command="status"), self.root, adb)

    def test_boot_failure(self):
        adb = Mock(side_effect=["", "emulator-5580 device", "DemoQA\nOK",
                                RuntimeError("disconnected"), "DemoQA\nOK", "OK"])
        args = Mock(command="up", cores=4, memory=4096, port=5580, window=False,
                    allow_software_gpu=False)
        with patch.object(em, "configure"), patch.object(em, "tool"), patch.object(em, "avd_dir"), \
                patch.object(em.subprocess, "Popen") as launch:
            launch.return_value.poll.return_value = None
            with self.assertRaisesRegex(RuntimeError, "disconnected"):
                em.operate(self.spec, args, self.root, adb)
            self.assertEqual(adb.call_args.args, ("-s", "emulator-5580", "emu", "kill"))
            launch.return_value.terminate.assert_called_once()
            launch.return_value.wait.assert_called()

    def test_interrupted_start_kills_stuck_process(self):
        adb = Mock(side_effect=["", "emulator-5580 device", "DemoQA\nOK",
                                RuntimeError("disconnected"), "DemoQA\nOK", "OK"])
        args = Mock(command="up", cores=4, memory=4096, port=5580, window=False,
                    allow_software_gpu=False)
        process = Mock(pid=4321)
        process.poll.return_value = None
        process.wait.side_effect = [subprocess.TimeoutExpired("emulator", 10),
                                    subprocess.TimeoutExpired("emulator", 10), None]
        with patch.object(em, "configure"), patch.object(em, "tool"), \
                patch.object(em, "avd_dir"), patch.object(em.subprocess, "Popen",
                                                              return_value=process):
            with self.assertRaisesRegex(RuntimeError, "disconnected"):
                em.operate(self.spec, args, self.root, adb)
        process.terminate.assert_called_once()
        process.kill.assert_called_once()

    def test_reuse_mismatch(self):
        args = Mock(command="up", cores=4, memory=4096, port=5580, allow_software_gpu=False)
        for port, error in ((5582, "port"), (5580, "image"), (5580, "display")):
            image = "system-images/android-35/google_apis/x86_64" if error == "display" else "wrong"
            (self.root / "config.ini").write_text("image.sysdir.1=" + image + "\nhw.device.name=pixel_fold")
            adb = Mock(side_effect=[f"emulator-{port} device", "DemoQA\nOK"])
            with patch.object(em, "avd_dir", return_value=self.root), self.assertRaisesRegex(ValueError, error):
                em.operate(self.spec, args, self.root, adb)
            self.assertEqual(adb.call_count, 2)


    def test_conflicting_fold_profile(self):
        em.check_fold_profile({"hw.device.name": "pixel_fold", "hw.sensor.hinge": "yes",
                               "hw.sensor.hinge.resizable.config": "1"})
        for values in ({}, {"hw.device.name": "other"}, {"hw.sensor.hinge": "yes"},
                       {"hw.device.name": "pixel_fold", "hw.sensor.hinge.resizable.config": "2"}):
            with self.subTest(values=values), self.assertRaisesRegex(ValueError, "preserve old data"):
                em.check_fold_profile(values)
        (self.root / "cmdline-tools/latest/bin").mkdir(parents=True)
        image = self.root.joinpath(*self.spec["system_image"].split(";"))
        image.mkdir(parents=True)
        (image / "package.xml").touch()
        config = self.root / "config.ini"
        for old in ("hw.device.name=other", "hw.sensor.hinge.resizable.config=2",
                    "hw.sensor.hinge.resizable.ranges=custom", "hw.sensor.hinge=yes"):
            original = "image.sysdir.1=system-images/android-35/google_apis/x86_64/\n" + old
            config.write_text(original)
            with self.assertRaisesRegex(ValueError, "preserve old data"):
                em.configure(self.root, self.spec, self.root, 4, 4096, "host")
            self.assertEqual(config.read_text(), original)

    def test_stale_guest_mapping(self):
        states = em.check_fold_states(STATES)
        self.assertEqual(states, {"0": "CLOSED", "1": "HALF_OPENED",
                                  "2": "OPENED", "3": "REAR_DISPLAY_MODE"})
        for bad in (
                "DeviceState{identifier=1, name='CLOSED'}, DeviceState{identifier=3, name='OPENED'}",
                "DeviceState{identifier=0, name='CLOSED'}, DeviceState{identifier=3, name='OPENED'}",
                "DeviceState{identifier=0, name='CLOSED'}, DeviceState{identifier=2, name='OPENED'},"
                "DeviceState{identifier=3, name='OPENED'}",
                "DeviceState{identifier=0, name='CLOSED'}"):
            with self.subTest(bad=bad), self.assertRaisesRegex(ValueError, "preserve old data"):
                em.check_fold_states(bad)

    def test_device_posture(self):
        states = em.check_fold_states(STATES)
        for identifier, name in (("0", "CLOSED"), ("2", "OPENED")):
            self.assertEqual(em.check_fold_state(identifier, states), (identifier, name))
            self.assertEqual(em.check_fold_state(identifier), (identifier, name))
            output = f"Optional[DeviceState{{identifier={identifier}, name='{name}', app_accessible=true}}]"
            self.assertEqual(em.check_fold_state(output, states), (identifier, name))
        for output in ("1", "3", "9", "",
                       "DeviceState{identifier=3, name='OPENED'}",
                       "DeviceState{identifier=1, name='HALF_OPENED'}",
                       "DeviceState{identifier=0, name='CLOSED'} DeviceState{identifier=2, name='OPENED'}"):
            with self.subTest(output=output), self.assertRaises(ValueError):
                em.check_fold_state(output, states)

    def test_runtime_displays(self):
        on = panel("2", "1080 x 2520", "ON")
        off = panel("1", "2040 x 2520", "OFF")
        virtual = panel("3", "1080 x 2520", "ON", "VIRTUAL")
        em.check_displays(off + on + virtual)
        for bad in (on + panel("3", "1080 x 2520", "ON"),
                    panel("1", "2040 x 2520", "OFF") + panel("3", "1080 x 2520", "OFF"),
                    "", "DisplayDeviceInfo{state ON}", off + "DisplayDeviceInfo{state ON"):
            with self.subTest(bad=bad), self.assertRaises(ValueError):
                em.check_displays(bad)

    def test_runtime_wm_size(self):
        d = self.spec["display"]
        folded = f"Physical size: {d['fold_width']}x{d['fold_height']}"
        opened = f"Physical size: {d['width']}x{d['height']}"
        em.check_wm_size(folded, d, ("0", "CLOSED"))
        em.check_wm_size(opened, d, ("2", "OPENED"))
        em.check_wm_size(folded, d)
        em.check_wm_size(opened, d)
        for output, state in ((folded + "\nOverride size: 2040x2520", ("0", "CLOSED")),
                              ("Physical size: 1968x2184", ("0", "CLOSED")),
                              (folded, ("2", "OPENED")),
                              ("", ("0", "CLOSED")),
                              (folded + "\n" + opened, ("0", "CLOSED"))):
            with self.subTest(output=output, state=state), self.assertRaises(ValueError):
                em.check_wm_size(output, d, state)

    def test_presentation(self):
        size = (1080, 2520)
        windows = ("Display: mDisplayId=0 (organized)\n  init=1080x2520 cur=1080x2520\n"
                   "  mCurrentFocus=Window{abc u0 org.demo/.Main}\n"
                   "  mFocusedApp=ActivityRecord{def u0 org.demo/.Main t8}")
        em.check_foreground(windows, "org.demo", size)
        for bad in (windows.replace("Id=0", "Id=2"), windows + "\nDisplay: mDisplayId=2",
                    windows.replace("cur=1080", "cur=2040"), windows.replace("org.demo", "org.demo.qa", 1),
                    windows.replace("def u0 org.demo", "def u0 org.other")):
            with self.assertRaises(ValueError):
                em.check_foreground(bad, "org.demo", size)
        with self.assertRaises(ValueError):
            em.check_panel(panel("0", "2040 x 2520", "ON"), size)
        dump = ("mBaseState=Optional[DeviceState{identifier=0, name='CLOSED'}]\n"
                "mCommittedState=Optional[DeviceState{identifier=0, name='CLOSED'}]\n"
                "mPendingState=Optional.empty\nmOverrideState=Optional.empty")
        em.check_posture(dump, ("0", "CLOSED"))
        for bad in (dump.replace("identifier=0", "identifier=2", 1), dump.replace(".empty", "[x]")):
            with self.assertRaises(ValueError):
                em.check_posture(bad, ("0", "CLOSED"))

    def test_up_runtime_gates(self):
        args = Mock(command="up", cores=4, memory=4096, port=5580, window=False,
                    allow_software_gpu=True, apk=None)
        directory = self.root / "DemoQA.avd"
        directory.mkdir()
        geometry = em.geometry(self.spec)
        (directory / "config.ini").write_text(
            "image.sysdir.1=system-images/android-35/google_apis/x86_64/\n"
            + "".join(f"{key}={value}\n" for key, value in geometry.items()))
        serial = "emulator-5580"
        spec = self.spec | {"provisions": [], "settings": {}}
        for state, size in ((("0", "CLOSED"), "1080x2520"), (("2", "OPENED"), "2040x2520")):
            adb = Mock(side_effect=[
                serial + " device", "DemoQA\nOK", "1", "DemoQA\nOK",
                "GLES: Google, Test GPU, OpenGL ES 3.2",
                panel("1", size.replace("x", " x "), "ON"),
                STATES, state[0], "Physical size: " + size, ""])
            with patch.object(em, "avd_dir", return_value=directory):
                result = em.operate(spec, args, self.root, adb)
            self.assertEqual(result["serial"], serial)
            self.assertTrue(result["reused"])
        adb = Mock(side_effect=[
            serial + " device", "DemoQA\nOK", "1", "DemoQA\nOK",
            "GLES: Google, Test GPU, OpenGL ES 3.2",
            panel("1", "2040 x 2520", "ON") + panel("2", "1080 x 2520", "ON")])
        with patch.object(em, "avd_dir", return_value=directory), \
                self.assertRaisesRegex(ValueError, "one active physical display"):
            em.operate(spec, args, self.root, adb)
        self.assertNotIn("wm", str(adb.call_args_list))

    def test_launch_and_reuse(self):
        args = Mock(command="up", cores=4, memory=4096, port=5580, window=False,
                    allow_software_gpu=False, apk=None)
        directory = self.root / "DemoQA.avd"
        directory.mkdir()
        (self.root / "cmdline-tools/latest/bin").mkdir(parents=True)
        image = self.root.joinpath(*self.spec["system_image"].split(";"))
        image.mkdir(parents=True)
        (image / "package.xml").touch()
        config = directory / "config.ini"
        config.write_text("image.sysdir.1=system-images/android-35/google_apis/x86_64/\nhw.device.name=pixel_fold\nhw.sensor.hinge.resizable.config=1\nkeep=yes")
        (directory / "hardware-qemu.ini").write_text("hw.gpu.enabled=true\nhw.gpu.mode=host")
        serial = "emulator-5580"
        spec = self.spec | {"provisions": [], "settings": {}}
        with patch.object(em, "avd_dir", return_value=directory), patch.object(em, "tool", return_value="emulator"), \
                patch.object(em.subprocess, "Popen") as launch:
            launch.return_value.poll.return_value = None
            for reuse in (False, True):
                adb = Mock(side_effect=([] if reuse else [""]) + [serial + " device", "DemoQA\nOK",
                           "1", "DemoQA\nOK", "GLES: Google, SwiftShader, ES", "DemoQA\nOK", "OK"])
                with self.assertRaisesRegex(ValueError, "software GPU"):
                    em.operate(spec, args, self.root, adb)
                self.assertEqual("kill" in str(adb.call_args_list), not reuse)
            launch.assert_called_once()
            cmd = launch.call_args.args[0]
            self.assertIn("-no-window", cmd)
            self.assertEqual(cmd[cmd.index("-gpu") + 1], "host")
            values = em.read_ini(config)
            for key, value in {"hw.device.name": "pixel_fold", "hw.lcd.width": "2040",
                               "hw.displayRegion.0.1.width": "1080", "hw.displayRegion.0.1.height": "2520",
                               "hw.sensor.hinge": "yes", "hw.ramSize": "4096", "hw.cpu.ncore": "4",
                               "keep": "yes", "hw.gpu.mode": "host"}.items():
                self.assertEqual(values[key], value)


if __name__ == "__main__":
    unittest.main()
