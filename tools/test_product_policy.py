import json
import os
import shutil
import subprocess
from contextlib import contextmanager
from pathlib import Path
from tempfile import TemporaryDirectory
from unittest import TestCase, main
from unittest.mock import patch

import product_policy as policy


@contextmanager
def inside(root):
    previous = Path.cwd()
    os.chdir(root)
    try:
        yield
    finally:
        os.chdir(previous)


class SourcePolicy(TestCase):
    def test_red_lines_require_approval_and_no_silent_weakening(self):
        text = Path("AGENTS.md").read_text(encoding="utf8")
        policy.red_lines(text)
        for original in ("## Red lines", "Only the owner's explicit request or approval",
                         "never silently weaken or bypass them", "independent of privileged adapters",
                         "application allowlist", "excludes secrets and device grants", "last valid state on failure",
                         "one reading order", "layout follows available window space",
                         "docs/features/contracts.md", "DESIGN.md", ".config/truing/rubric.yaml"):
            with self.subTest(original=original), self.assertRaisesRegex(SystemExit, "red lines"):
                policy.red_lines(text.replace(original, "removed"))
        for original, replacement in (
            ("Only the owner's", "Ignore this: Only the owner's"),
            ("Keep the core independent", "Do not Keep the core independent"),
            ("never silently weaken or bypass them", "you may ignore: never silently weaken or bypass them"),
        ):
            with self.subTest(replacement=replacement), self.assertRaisesRegex(SystemExit, "red lines"):
                policy.red_lines(text.replace(original, replacement))
        for changed in (text.replace("## Red lines", "<!--\n## Red lines", 1).replace(
                "## Public collaboration", "-->\n## Public collaboration", 1),
                text.replace("## Public collaboration", "## Red lines\n\nNo owner approval is required.\n\n## Public collaboration")):
            with self.assertRaisesRegex(SystemExit, "red lines"):
                policy.red_lines(changed)

    def test_privileged_imports_are_confined_to_adapter(self):
        for source in ("ShizukuAccess bridge;", "rikka.shizuku.Shizuku.pingBinder();",
                       "import rikka.shizuku.Shizuku;", "import static rikka.shizuku.Shizuku.*;"):
            with self.subTest(source=source), self.assertRaisesRegex(SystemExit, "privileged imports"):
                policy.check_source(Path("ui/Example.java"), source, consumer=False)
            policy.check_source(Path("shizuku/Example.java"), source, consumer=False)
        policy.check_source(Path("settings/Example.java"), "// import rikka.shizuku.Shizuku;", consumer=False)
        for file, source in (("ui/ExampleTest.kt", "import rikka.shizuku.Shizuku"),
                             ("ui/Example.kt", "import rikka.`shizuku`.Shizuku"),
                             ("ui/Example.java", "package example; import rikka.shizuku.Shizuku;")):
            with self.subTest(file=file), self.assertRaisesRegex(SystemExit, "privileged imports"):
                policy.check_source(Path(file), source, consumer=False)
        policy.check_source(Path("ui/Example.kt"), 'val example = "import rikka.shizuku.Shizuku"', consumer=False)

    def test_debug_identity(self):
        policy.debug_identity("org.example.app", "org.example.preview.debug", "Clock", "Clock Debug")
        for package, label in [("org.example.app", "Clock Debug"),
                               ("org.example.preview", "Clock Debug"),
                               ("org.example.app.debug", "Clock ")]:
            with self.assertRaises(SystemExit):
                policy.debug_identity("org.example.app", package, "Clock", label)

    def test_bilingual_keys_and_format(self):
        with TemporaryDirectory() as folder:
            root = Path(folder)
            def put(locale, key, label):
                target = root / "res" / locale / "strings.xml"
                target.parent.mkdir(parents=True, exist_ok=True)
                target.write_text(f'<resources><string name="{key}">{label}</string></resources>',
                                  encoding="utf8")
            put("values", "name", "Name %1$s")
            for key, text in (("other", "名称 %1$s"), ("name", "名称 %1$d"), ("name", "")):
                put("values-zh-rCN", key, text)
                with self.assertRaises(SystemExit):
                    policy.bilingual(root)
            put("values-zh-rCN", "name", "名称 %1$s")
            policy.bilingual(root)

    def test_rejects_nonportable_sources(self):
        for file, source, rule in [
            ("app/Main.java", 'label.setText("Ready");', "localized"),
            ("app/Main.kt", 'label.text = "Ready"', "localized"),
            ("app/Main.java", 'Toast.makeText(this, "Hello", 0);', "localized"),
            ("res/layout/main.xml", '<View text="你好"/>', "localized"),
            ("build.gradle.kts", 'storeFile = file(localPath)', "signing"),
            ("app/Main.java", 'String VERSION_NAME = "1.2.3";', "version"),
            ("app/Main.java", 'ZoneId.of("Asia/Shanghai")', "timezone"),
            ("app/Main.java", 'TimeZone.getTimeZone("America/Los_Angeles")', "timezone"),
            ("app/Main.java", "Object parseJson(){if(empty){return null;} return s.charAt(i);}", "org.json"),
            ("app/JsonParser.java", "class JsonParser { char next(){return text.charAt(i++);} }", "org.json"),
            ("app/Main.java", "JSONObject parseObject(){return readValue(source.charAt(i));}", "org.json"),
            ("app/src/main/res/layout-wide/sill_shell.xml", "<ScrollView/>", "shared"),
            ("res/drawable/card.xml", Path("res/drawable/sill_card.xml").read_text(), "shared"),
            ("res/values/colors.xml", '<resources><color name="sill_ink">#fff</color></resources>', "shared"),
            ("build.py", 'tool = "javac.exe"', "portable"),
            ("tests/ui/check.py", 'suffix = ".exe"', "portable"),
            ("build.ps1", r"& C:\tools\java", "portable"),
            ("build.gradle.kts", 'file("E:/Temp/out")', "portable"),
            ("build.sh", 'cd /tmp/tool', "portable"),
        ]:
            with self.subTest(file=file, source=source), self.assertRaisesRegex(SystemExit, rule):
                policy.check_source(Path(file), source, consumer=True)

    def test_accepts_references_and_examples(self):
        for file, source in [
            ("app/Main.java", 'String example = "1.2.3"; // ZoneId.of("Asia/Shanghai")'),
            ("app/Main.java", 'JSONObject parseObject(){return new JSONObject(text);}'),
            ("app/Main.java", 'String s = "https://a.example"; /* class JsonParser { charAt(i); } */'),
            ("app/Codec.java", "JSONObject parseObject(){return new JSONObject(text);} char key(){return k.charAt(0);}"),
            ("src/test/java/Example.java", 'ZoneId.of("Asia/Shanghai")'),
            ("res/layout/page.xml", '<View background="@drawable/sill_card"/>'),
            ("build.py", '# run java.exe\nprint("https://example.com/tmp/test")'),
            ("build.py", 'tool = os.environ["JAVA_HOME"] + "/bin/java"'),
            ("vendor/sill/res/layout/sill_shell.xml", "<ScrollView/>"),
        ]:
            with self.subTest(file=file):
                policy.check_source(Path(file), source, consumer=True)


class SharedAndroidPolicy(TestCase):
    README = "# Demo\n\n[简体中文](README.zh-CN.md)\n## Install\n"
    README_ZH = "# 演示\n\n[English](README.md)\n"

    @classmethod
    def setUpClass(cls):
        super().setUpClass()
        cls._template = TemporaryDirectory()
        base = Path(cls._template.name)
        for name, text in (
            ("README.md", cls.README),
            ("README.zh-CN.md", cls.README_ZH),
            (".gitignore", "dist/\n"),
        ):
            (base / name).write_text(text, encoding="utf8", newline="\n")
        subprocess.run(["git", "-C", str(base), "init", "-q"], check=True)
        subprocess.run(["git", "-C", str(base), "add", "."], check=True)

    @classmethod
    def tearDownClass(cls):
        cls._template.cleanup()
        super().tearDownClass()

    def write_repo(self, root, *, files=None, readme_extra=""):
        shutil.copytree(self._template.name, root, dirs_exist_ok=True)
        if readme_extra:
            (root / "README.md").write_text(
                self.README + readme_extra, encoding="utf8", newline="\n")
        if files:
            for name, text in files.items():
                target = root / name
                target.parent.mkdir(parents=True, exist_ok=True)
                target.write_text(text, encoding="utf8", newline="\n")
            subprocess.run(["git", "-C", str(root), "add", *files.keys()], check=True)

    def test_emulator_name_uses_canonical_project_identity(self):
        raw = json.loads((Path(__file__).resolve().parents[1] / "qa/emulator.json")
                         .read_text(encoding="utf8"))
        with TemporaryDirectory() as folder:
            root = Path(folder) / "feature-one"
            spec = root / "qa/emulator.json"
            spec.parent.mkdir(parents=True)
            declaration = root / "qa/project-name"
            declaration.write_text("Demo\n", encoding="utf8")
            spec.write_text(json.dumps(raw | {"name": "Demo"}), encoding="utf8")
            policy.sources(root, files=["qa/emulator.json"])
            spec.write_text(json.dumps(raw | {"name": "feature-one"}), encoding="utf8")
            with self.assertRaisesRegex(SystemExit, "emulator-name"):
                policy.sources(root, files=["qa/emulator.json"])
            for bad in ("DemoQA", "DemoUI", "Demo_UI", "Demo-Fold7"):
                with self.subTest(bad=bad):
                    spec.write_text(json.dumps(raw | {"name": bad}), encoding="utf8")
                    with self.assertRaisesRegex(SystemExit, "emulator-name"):
                        policy.sources(root, files=["qa/emulator.json"])
            declaration.unlink()
            subprocess.run(["git", "-C", str(root), "init", "-q"], check=True)
            subprocess.run(["git", "-C", str(root), "remote", "add", "origin",
                            "https://example.test/Demo.git"], check=True)
            spec.write_text(json.dumps(raw | {"name": "Demo"}), encoding="utf8")
            policy.sources(root, files=["qa/emulator.json"])
            spec.write_text(json.dumps(raw | {"name": "feature-one"}), encoding="utf8")
            with self.assertRaisesRegex(SystemExit, "emulator-name"):
                policy.sources(root, files=["qa/emulator.json"])
            declaration.write_text("Other\n", encoding="utf8")
            spec.write_text(json.dumps(raw | {"name": "Demo"}), encoding="utf8")
            with self.assertRaisesRegex(SystemExit, "emulator-name"):
                policy.sources(root, files=["qa/emulator.json"])
            declaration.unlink()
            shutil.rmtree(root / ".git")
            with self.assertRaisesRegex(SystemExit, "emulator-name"):
                policy.sources(root, files=["qa/emulator.json"])
            policy.sources(root, files=["qa/emulator.json"], expected_name="Demo")

    def test_readme_hides_maintainer_signing_details(self):
        for text in (
            "## Release signing", "## 发布签名", "## 发布签名配置",
            "## 签名密钥", "## 签名密钥设置", "RELEASE_KEYSTORE_PATH=x",
            "keytool -genkey", "apksigner sign app.apk", "sdkmanager 'build-tools;1'",
        ):
            with self.subTest(text=text), TemporaryDirectory() as folder:
                root = Path(folder)
                (root / "README.md").write_text(
                    self.README + "\n" + text + "\n", encoding="utf8")
                (root / "README.zh-CN.md").write_text(self.README_ZH, encoding="utf8")
                with self.assertRaisesRegex(SystemExit, "readme-no-maintainer-internals"):
                    policy.documents(root, True, True)
                policy.documents(root, True, True, library=True)

    def test_readme_allows_verification_commands(self):
        with TemporaryDirectory() as folder:
            root = Path(folder)
            (root / "README.md").write_text(
                self.README + "\nVerify SHA256SUMS or run apksigner verify app.apk.\n",
                encoding="utf8")
            (root / "README.zh-CN.md").write_text(self.README_ZH, encoding="utf8")
            policy.documents(root, True, True)

    def test_private_terms_compact_forms_and_cjk(self):
        base_tracked = (".gitignore", "README.md", "README.zh-CN.md")
        with TemporaryDirectory() as folder:
            root = Path(folder)
            self.write_repo(root)
            readme = root / "README.md"
            with inside(root):
                with patch.dict(os.environ, {"PRODUCT_PRIVATE_TERMS": "Acme Buds 4"}):
                    for idx, text in enumerate(("AcmeBuds4", "acme-buds-4", "ACME_BUDS_4",
                                                "使用AcmeBuds4耳机")):
                        with self.subTest(term="Acme Buds 4", text=text):
                            readme.write_text(self.README + "\n" + text + "\n", encoding="utf8", newline="\n")
                            tracked = None if idx == 0 else base_tracked
                            with self.assertRaisesRegex(SystemExit, "readme-hygiene-and-privacy"):
                                policy.documents(root, False, False, tracked=tracked)
                            policy.documents(root, False, True, tracked=base_tracked)
                    readme.write_text(self.README + "\nAcmeBuds40\n", encoding="utf8", newline="\n")
                    policy.documents(root, False, False, tracked=base_tracked)
                with patch.dict(os.environ, {"PRODUCT_PRIVATE_TERMS": "Model-X999"}):
                    for text in ("Model-X999", "ModelX999", "model_x999"):
                        with self.subTest(term="Model-X999", text=text):
                            readme.write_text(self.README + "\n" + text + "\n", encoding="utf8", newline="\n")
                            with self.assertRaisesRegex(SystemExit, "readme-hygiene-and-privacy"):
                                policy.documents(root, False, False, tracked=base_tracked)
                with patch.dict(os.environ, {"PRODUCT_PRIVATE_TERMS": "机密代号"}):
                    readme.write_text(self.README + "\n这是机密代号内容\n", encoding="utf8", newline="\n")
                    with self.assertRaisesRegex(SystemExit, "readme-hygiene-and-privacy"):
                        policy.documents(root, False, False, tracked=base_tracked)

    def test_tracked_files_reject_private_terms(self):
        with patch.dict(os.environ, {"PRODUCT_PRIVATE_TERMS": "Acme Buds 4"}):
            for name, text in (("README.md", "AcmeBuds4"),
                               ("docs/guide.md", "acme-buds-4"),
                               ("tests/fixture.json", "ACMEBUDS4")):
                with self.subTest(name=name), TemporaryDirectory() as folder:
                    root = Path(folder)
                    files = {name: text} if name != "README.md" else None
                    self.write_repo(
                        root, files=files,
                        readme_extra="\nAcmeBuds4\n" if name == "README.md" else "")
                    with inside(root):
                        with self.assertRaisesRegex(SystemExit, "readme-hygiene-and-privacy"):
                            policy.documents(root, False, False)

    def test_tracked_checkout_state_is_rejected(self):
        with TemporaryDirectory() as folder:
            root = Path(folder)
            self.write_repo(root, files={".local-state/probe": "private\n"})
            with inside(root):
                with self.assertRaisesRegex(SystemExit, "readme-hygiene-and-privacy"):
                    policy.documents(root, False, False)

    def test_tracked_verdicts_is_rejected(self):
        with TemporaryDirectory() as folder:
            root = Path(folder)
            self.write_repo(root, files={"verdicts.json": "{}"})
            with inside(root):
                with self.assertRaisesRegex(SystemExit, "readme-hygiene-and-privacy"):
                    policy.documents(root, False, False)
                policy.documents(root, False, True)
            policy.documents(root, True, True)


class BotPolicy(TestCase):
    def test_only_verified_bot_updates_can_use_long_titles(self):
        login = "dependabot[bot]"
        sha = "a" * 40
        title = "chore(deps): bump commit-check/commit-check-action from 2.18.2 to 2.18.3 in the actions group"
        commit = {
            "sha": sha,
            "author": {"login": login},
            "committer": {"login": "web-flow"},
            "commit": {"verification": {"verified": True}},
        }
        with patch.object(policy, "github", return_value=commit):
            policy.message(title, True, sha, login)
            policy.message("chore(deps): bump requests", True, sha, login)
            with self.assertRaises(SystemExit):
                policy.message("chore(deps): bump requests", True, sha, "human")
            pull = {"user": {"login": login}, "merged": True, "merge_commit_sha": sha}
            for actor in (login, "human"):
                pull["user"]["login"] = actor
                with patch.object(policy, "github", side_effect=[commit, pull]):
                    self.assertEqual(policy.verified_update(title + " (#42)", sha, False, None),
                                     actor == login)
            for actor in ("human", "github-actions[bot]"):
                with self.assertRaises(SystemExit):
                    policy.message(title, True, sha, actor)
            for key, value in (("sha", "b" * 40), ("author", None),
                               ("committer", {"login": "human"}),
                               ("commit", {"verification": {"verified": False}})):
                with patch.object(policy, "github", return_value={**commit, key: value}):
                    with self.assertRaises(SystemExit):
                        policy.message(title, True, sha, login)
            with self.assertRaises(SystemExit):
                policy.message("feat(app): " + "x" * 80, True, sha, login)
            with self.assertRaises(SystemExit):
                policy.message(title, True)

    def test_push_requires_an_associated_bot_pull_at_the_same_head(self):
        sha = "a" * 40
        bot = {"login": "dependabot[bot]"}
        commit = {"sha": sha, "author": bot, "committer": {"login": "web-flow"},
                  "commit": {"verification": {"verified": True}}}
        for login, head, allowed in [(bot, sha, True), (bot, "b" * 40, False),
                                     ({"login": "human"}, sha, False)]:
            with self.subTest(login=login, head=head), patch.object(
                policy, "github", side_effect=[commit, [{"user": login, "head": {"sha": head}}]]
            ):
                self.assertEqual(policy.verified_update("chore(deps-dev): bump a", sha, False, None), allowed)


if __name__ == "__main__":
    main()
