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


class EmulatorTest(unittest.TestCase):
    def setUp(self):
        temp = tempfile.TemporaryDirectory()
        self.addCleanup(temp.cleanup)
        self.root = Path(temp.name)
        self.spec = json.loads(SPEC.read_text())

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
                   "SillQA\nOK", "GLES: Google, Test GPU, OpenGL ES 3.2", "123 456"]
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
                self.assertEqual(result, {"avd": "SillQA", "serial": serial,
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

    def test_boot_failure(self):
        adb = Mock(side_effect=["", "emulator-5580 device", "SillQA\nOK",
                                RuntimeError("disconnected"), "SillQA\nOK", "OK"])
        args = Mock(command="up", cores=4, memory=4096, port=5580, window=False,
                    allow_software_gpu=False)
        with patch.object(em, "configure"), patch.object(em, "tool"), patch.object(em, "avd_dir"), \
                patch.object(em.subprocess, "Popen") as launch:
            launch.return_value.poll.return_value = None
            with self.assertRaisesRegex(RuntimeError, "disconnected"):
                em.operate(self.spec, args, self.root, adb)
            self.assertEqual(adb.call_args.args, ("-s", "emulator-5580", "emu", "kill"))
            launch.return_value.wait.assert_called()

    def test_reuse_mismatch(self):
        args = Mock(command="up", cores=4, memory=4096, port=5580, allow_software_gpu=False)
        for port, error in ((5582, "port"), (5580, "image"), (5580, "display")):
            image = "system-images/android-35/google_apis/x86_64" if error == "display" else "wrong"
            (self.root / "config.ini").write_text("image.sysdir.1=" + image)
            adb = Mock(side_effect=[f"emulator-{port} device", "SillQA\nOK"])
            with patch.object(em, "avd_dir", return_value=self.root), self.assertRaisesRegex(ValueError, error):
                em.operate(self.spec, args, self.root, adb)
            self.assertEqual(adb.call_count, 2)


    def test_conflicting_fold_profile(self):
        (self.root / "cmdline-tools/latest/bin").mkdir(parents=True)
        image = self.root.joinpath(*self.spec["system_image"].split(";"))
        image.mkdir(parents=True)
        (image / "package.xml").touch()
        config = self.root / "config.ini"
        for old in ("hw.device.name=other", "hw.sensor.hinge.resizable.config=2",
                    "hw.sensor.hinge.resizable.ranges=custom", "hw.sensor.hinge=yes"):
            original = "image.sysdir.1=system-images/android-35/google_apis/x86_64/\n" + old
            config.write_text(original)
            with self.assertRaisesRegex(ValueError, "new name"):
                em.configure(self.root, self.spec, self.root, 4, 4096, "host")
            self.assertEqual(config.read_text(), original)

    def test_stale_guest_mapping(self):
        em.check_fold_states("DeviceState{identifier=0, name='CLOSED'}, DeviceState{identifier=2, name='OPENED'}")
        with self.assertRaisesRegex(ValueError, "new name"):
            em.check_fold_states("DeviceState{identifier=1, name='CLOSED'}, DeviceState{identifier=3, name='OPENED'}")

    def test_launch_and_reuse(self):
        args = Mock(command="up", cores=4, memory=4096, port=5580, window=False,
                    allow_software_gpu=False, apk=None)
        directory = self.root / "SillQA.avd"
        directory.mkdir()
        (self.root / "cmdline-tools/latest/bin").mkdir(parents=True)
        image = self.root.joinpath(*self.spec["system_image"].split(";"))
        image.mkdir(parents=True)
        (image / "package.xml").touch()
        config = directory / "config.ini"
        config.write_text("image.sysdir.1=system-images/android-35/google_apis/x86_64/\nhw.sensor.hinge.resizable.config=1\nkeep=yes")
        (directory / "hardware-qemu.ini").write_text("hw.gpu.enabled=true\nhw.gpu.mode=host")
        serial = "emulator-5580"
        spec = self.spec | {"provisions": [], "settings": {}}
        with patch.object(em, "avd_dir", return_value=directory), patch.object(em, "tool", return_value="emulator"), \
                patch.object(em.subprocess, "Popen") as launch:
            launch.return_value.poll.return_value = None
            for reuse in (False, True):
                adb = Mock(side_effect=([] if reuse else [""]) + [serial + " device", "SillQA\nOK",
                           "1", "SillQA\nOK", "GLES: Google, SwiftShader, ES", "SillQA\nOK", "OK"])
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
