from pathlib import Path
from tempfile import TemporaryDirectory
from unittest import TestCase, main
from unittest.mock import patch

import product_policy as policy


class SourcePolicy(TestCase):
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
