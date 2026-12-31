# /// script
# requires-python = ">=3.11"
# dependencies = []
# ///
"""Run from the product root. Successful --release writes only the publishable body."""

import argparse
import io
import json
import tokenize
import os
import re
import subprocess
import sys
import xml.etree.ElementTree as ET
from html.parser import HTMLParser
from pathlib import Path
from urllib.parse import unquote, urlsplit


def require(ok, rule, detail):
    if not ok:
        raise SystemExit(f"{rule}: {detail}")


def github(path):
    return json.loads(subprocess.check_output(
        ["gh", "api", f"repos/{os.environ['GITHUB_REPOSITORY']}/{path}"]
    ))


def verified_update(title, sha, pr, login):
    if not sha:
        return False
    if re.fullmatch(r"chore\(deps(?:-dev)?\): bump .+", title):
        bot = "dependabot[bot]"
    else:
        return False
    if pr and login != bot:
        return False

    commit = github(f"commits/{sha}")
    if not (commit["sha"] == sha and commit["commit"]["verification"]["verified"]
            and (commit["author"] or {}).get("login") == bot
            and (commit["committer"] or {}).get("login") == "web-flow"):
        return False
    if pr:
        return True
    match = re.search(r" \(#(\d+)\)$", title)
    if match:
        pull = github(f"pulls/{match[1]}")
        return pull["user"]["login"] == bot and pull["merge_commit_sha"] == sha and pull["merged"]
    return any(p["user"]["login"] == bot and p["head"]["sha"] == sha
               for p in github(f"commits/{sha}/pulls"))


def private_patterns():
    terms = os.environ.get("PRODUCT_PRIVATE_TERMS", "").splitlines()
    if os.name == "nt" and not os.environ.get("CI"):
        terms.append(Path.home().name)
    patterns = []
    for term in filter(None, (t.strip() for t in terms)):
        parts = list(filter(None, re.split(r"[\s_-]+", term)))
        if parts:
            variants = re.escape(term) + "|" + r"[\s_-]*".join(map(re.escape, parts))
            boundary = r"[A-Za-z0-9_]"
            pattern = r"(?:" + variants + ")"
            if term.isascii():
                pattern = "(?<!" + boundary + ")" + pattern + "(?!" + boundary + ")"
            patterns.append(re.compile(pattern, re.I))
    return patterns


def message(text, pr=False, sha=None, login=None):
    title, _, body = text.partition("\n")
    if len(title) > 72 and verified_update(title, sha, pr, login):
        return
    pattern = r"(?:feat|fix|perf|refactor|docs|style|test|build|ci|chore|revert)\([a-z0-9][a-z0-9.-]*\)!?: [a-z].*"
    require(
        len(title) <= 72 and re.fullmatch(pattern, title), "commit-header-length", title
    )
    if len(title) > 50:
        print(f"warning: {len(title)} character header", file=sys.stderr)
    if pr or re.search(r" \(#\d+\)$", title):
        body = re.sub(r"<!--.*?-->", "", body, flags=re.S)
        residue = re.sub(
            r"(?i)\b(?:pull request|pr|version|release)\b|v?\d+\.\d+\.\d+(?:[-+][\w.-]+)?|#\d+",
            "",
            body,
        )
        require(re.search(r"\w", residue) or verified_update(title, sha, pr, login),
                "commit-pr-body-nonempty", title)


def dependabot(path):
    if not path.exists():
        return
    # The template uses block mappings with one commit policy per update.
    text = re.sub(r"(?m)[ \t]*#.*$", "", path.read_text(encoding="utf8"))
    starts = re.search(r"(?m)^updates:\s*\n([ \t]*)- ", text)
    items = re.split(r"(?m)^" + starts[1] + r"- +", text)[1:] if starts else []
    rule = "dependabot-commit-format"
    require(items, rule, path)
    for item in items:
        policy = re.search(
            r"(?m)^([ \t]+)commit-message:[ \t]*\n((?:\1[ \t]+.*\n?|\n)+)", item
        )
        fields = (
            dict(
                re.findall(
                    r"(?m)^\s*(prefix|include):\s*['\"]?([\w-]+)['\"]?[ \t]*$",
                    policy[2],
                )
            )
            if policy
            else {}
        )
        require(
            fields == {"prefix": "chore", "include": "scope"},
            rule,
            item.splitlines()[0],
        )


class Links(HTMLParser):
    def __init__(self, text):
        super().__init__()
        self.refs = []
        self.anchors = set()
        self.feed(text)
        for image, alt, url in re.findall(
            r'(!?)\[([^\]\n]*)\]\(([^)\s]+)(?:\s+"[^"]*")?\)', text
        ):
            self.refs.append((bool(image), alt, url))
        for heading in re.findall(r"(?m)^#{1,6} +(.+)", text):
            slug = re.sub(r"[^\w -]", "", heading.lower().strip()).replace(" ", "-")
            name = slug
            i = 0
            while name in self.anchors:
                i += 1
                name = f"{slug}-{i}"
            self.anchors.add(name)

    def handle_starttag(self, tag, attrs):
        a = dict(attrs)
        if tag == "img":
            self.refs.append((True, a.get("alt") or "", a.get("src") or ""))
        if tag == "a" and a.get("href"):
            self.refs.append((False, "", a["href"]))
        self.anchors.update(filter(None, (a.get("name"), a.get("id"))))


def parse(path):
    text = path.read_text(encoding="utf8")
    text = re.sub(r"(?m)^(#{1,6} .+)$", lambda m: m[0].replace("`", ""), text)
    visible = re.sub(
        r"(?ms)^```.*?^```[^\n]*|^~~~.*?^~~~[^\n]*|<!--.*?-->|`[^`\n]+`", "", text
    )
    return text, Links(visible)


def git_inventory(root):
    raw = subprocess.check_output(
        ["git", "ls-files", "-z", "-c", "-o", "--exclude-standard", "-t"], cwd=root
    ).decode().split("\0")
    tracked = []
    all_files = []
    for entry in raw:
        if len(entry) < 3 or entry[1] != " ":
            continue
        name = entry[2:]
        all_files.append(name)
        if entry[0] != "?":
            tracked.append(name)
    return tracked, all_files


def check_emulator(root, expected_name=None):
    spec = Path(root) / "qa/emulator.json"
    if not spec.is_file():
        return
    tools = Path(__file__).resolve().parent
    if str(tools) not in sys.path:
        sys.path.insert(0, str(tools))
    import emulator as emulator_tool
    try:
        data = json.loads(spec.read_text(encoding="utf8"), object_pairs_hook=emulator_tool.unique)
        emulator_tool.validate(data, expected_name=expected_name)
    except (OSError, ValueError) as error:
        require(False, "emulator-name", f"{spec}: {error}")


def documents(root, package, private, library=False, *, tracked=None):
    root = root.resolve()
    pair = "readme-bilingual-pair"
    offline = "offline-package-and-anchors"
    screen = "readme-locale-screenshots"
    privacy = "readme-hygiene-and-privacy"
    readmes = [root / "README.md", root / "README.zh-CN.md"]
    patterns = private_patterns() if not private else []
    require(all(p.is_file() for p in readmes), offline if package else pair, root)
    tracked_files = None
    if not package:
        dependabot(root / ".github/dependabot.yml")
        if root == Path(__file__).resolve().parents[1]:
            rules = root / ".config/truing"
            public = (rules / "packs/readme-public.yaml").read_text(encoding="utf8").partition("rules:\n")[2]
            require(public and (rules / "rubric.yaml").read_text(encoding="utf8").partition("rules:\n")[2].startswith(public),
                    "copy the public README rule from the tracked pack into the rubric", rules)
            # Truing 0.1 splits whole files at blank lines. Keep the overview together.
            for path in readmes:
                intro = re.split(r"(?m)^## (?:Install|安装)", path.read_text(encoding="utf8"), maxsplit=1)[0]
                lines = [line for line in intro.splitlines() if line.strip() and not line.lstrip().startswith("<")]
                (rules / ("overview-" + path.name)).write_text("\n".join(lines), encoding="utf8")
        tracked_files = (
            list(tracked)
            if tracked is not None
            else [n for n in subprocess.check_output(["git", "ls-files", "-z"], cwd=root).decode().split("\0") if n]
        )
        if not private:
            require(
                not any(
                    name.split("/", 1)[0] in {".local-state", ".agent-state"}
                    for name in tracked_files
                ),
                privacy,
                "checkout-local state",
            )
            require(
                not any(Path(name).name == "verdicts.json" for name in tracked_files),
                privacy, "verdicts.json",
            )
            for name in tracked_files if patterns else []:
                path = root / name
                if not path.is_file() or path.is_symlink():
                    continue
                data = path.read_bytes()
                if b"\0" in data:
                    continue
                try:
                    text = data.decode("utf8")
                except UnicodeDecodeError:
                    continue
                require(not any(pattern.search(text) for pattern in patterns), privacy, path)
    docs = {p: parse(p) for p in readmes}
    for i, p in enumerate(readmes):
        text, links = docs[p]
        if not library:
            maintainer = (
                r"(?im)\bRELEASE_KEYSTORE_\w*|^\s*#{1,6}\s*"
                r"(?:release signing\b|\u53d1\u5e03\u7b7e\u540d|\u7b7e\u540d\u5bc6\u94a5)"
                r"|\bapksigner\s+sign\b|\bkeytool\s+-gen(?:key|keypair)\b"
                r"|\bsdkmanager\s+(?:['\"\w]|--install)"
            )
            require(not re.search(maintainer, text), "readme-no-maintainer-internals",
                    f"{p}: move maintainer setup to CONTRIBUTING.md")
        other = readmes[1 - i]
        require(
            any(
                not img
                and urlsplit(u).path in (other.name, "./" + other.name)
                and not urlsplit(u).scheme
                and not urlsplit(u).netloc
                for img, _, u in links.refs
            ),
            pair,
            p,
        )
        last = re.sub(
            r"\[([^]]+)\]\([^)]+\)|<[^>]+>", r"\1", text.strip().splitlines()[-1]
        )
        require(
            not re.fullmatch(
                r"(?i)\s*(releases?|发布|下载)\s*[·|•]\s*(contributing|贡献指南|参与贡献)\s*[·|•]\s*(mit|license|许可协议)\s*",
                last,
            ),
            "readme-no-redundant-footer",
            p,
        )
        if not private:
            leak = re.search(
                r"(?i)(?:\b[a-z]:[\\/]|\\\\[\w.-]+\\|/(?:Users|home)/[^/\s]+/|file:///|https?://(?:localhost|127\.0\.0\.1|10\.\d+\.\d+\.\d+|192\.168\.\d+\.\d+|172\.(?:1[6-9]|2\d|3[01])\.\d+\.\d+|[\w.-]+\.(?:lan|internal|local))(?=[:/\s)]|$))",
                text,
            )
            leak = leak or re.search(
                r"(?i)(?:\.config[/\\]truing\b|\b127\.0\.0\.1:\d+\b)", text
            )
            require(
                not leak
                and not any(pattern.search(text) for pattern in patterns),
                privacy,
                p,
            )
    paths = list(readmes)
    if not package:
        paths += [root / name for name in tracked_files if name.endswith(".md") and root / name not in docs]
        if (root / "AGENTS.md").exists() and root / "AGENTS.md" not in paths:
            paths.append(root / "AGENTS.md")
    screenshots = {p: set() for p in readmes}
    for p in paths:
        if not p.is_file():
            continue
        links = docs[p][1] if p in docs else parse(p)[1]
        for image, alt, url in links.refs:
            u = urlsplit(url)
            if image and p in readmes:
                require(alt.strip() and url, screen, p)
            if u.scheme or u.netloc:
                if image and p in readmes:
                    require(
                        u.hostname in {"img.shields.io", "shields.io"}
                        or u.path.endswith("/badge.svg"),
                        screen,
                        url,
                    )
                continue
            target = (p.parent / unquote(u.path)).resolve() if u.path else p
            if p not in readmes and target not in readmes:
                continue
            require(
                target.is_relative_to(root) and target.exists(),
                screen if image and not package else offline,
                url,
            )
            if image and p in readmes:
                locale = "en" if p == readmes[0] else "zh-CN"
                require(
                    target.is_file()
                    and (
                        target.stem in {"icon", "logo", "badge"}
                        or target.stem.endswith("." + locale)
                    ),
                    screen,
                    url,
                )
                if target.stem.endswith("." + locale):
                    screenshots[p].add(target.stem.removesuffix("." + locale))
            if u.fragment and target.suffix.lower() == ".md":
                anchors = (docs[target] if target in docs else parse(target))[1].anchors
                require(unquote(u.fragment) in anchors, offline, url)

    require(
        screenshots[readmes[0]] == screenshots[readmes[1]],
        screen,
        "unpaired screenshots",
    )


SILL = Path(__file__).resolve().parents[1]
QUOTED = r'"(?:\\.|[^"\\])*"|\'(?:\\.|[^\'\\])*\''
BUILD = {".py", ".ps1", ".sh", ".bat", ".cmd", ".gradle", ".kts", ".js", ".mjs", ".ts"}


def java_body(code, start):
    depth = 1
    for i in range(start, len(code)):
        if code[i] == "{":
            depth += 1
        elif code[i] == "}":
            depth -= 1
            if depth == 0:
                return code[start:i]
    return code[start:]


def debug_identity(release, debug, label, debug_label):
    require(debug != release and debug.endswith(".debug"), "debug package must be distinct", debug)
    require(debug_label.strip() and label.strip() != debug_label.strip(),
            "debug label must be distinct", debug)


def bilingual(root):
    def strings(folder):
        values = {}
        for path in (root / "res" / folder).glob("*.xml"):
            for item in ET.parse(path).getroot().findall("string"):
                if item.get("translatable") != "false":
                    values[item.get("name")] = "".join(item.itertext()).strip()
        return values

    en, zh = strings("values"), strings("values-zh-rCN")
    require(en.keys() == zh.keys(), "localized key mismatch", sorted(en.keys() ^ zh.keys()))
    for key, value in en.items():
        tokens = r"%(?:\d+\$)?[sdif]"
        require(value and zh[key] and sorted(re.findall(tokens, value)) == sorted(re.findall(tokens, zh[key])),
                "localized text or placeholders missing", key)
    return en, zh


def check_debug(root, badging):
    application = ET.parse(root / "AndroidManifest.xml").getroot()
    label = application.find("application").get("{http://schemas.android.com/apk/res/android}label")
    package = re.search(r"^package: name='([^']+)'", badging, re.M)
    require(package and "application-debuggable" in badging.splitlines(), "debug badge missing", root)
    for suffix, strings in zip(("", "-zh-CN"), bilingual(root)):
        match = re.search(r"^application-label" + suffix + r":'(.*)'$", badging, re.M)
        require(match and label.startswith("@string/"), "localized debug label missing", suffix)
        debug_identity(application.get("package"), package[1], strings[label[8:]], match[1])


def check_source(path, text, *, consumer):
    if path.is_relative_to("vendor/sill"):
        return
    if path.suffix == ".xml":
        if "res" not in path.parts:
            return
        kind = path.parent.name.split("-")[0]
        if kind not in {"layout", "drawable", "color", "values"}:
            return
        root = ET.fromstring(text)
        for node in root.iter():
            for key, value in node.attrib.items():
                if key.split("}")[-1] in {"text", "hint", "contentDescription", "title"}:
                    require(value.startswith(("@", "?")), "use localized resources", path)
        if not consumer:
            return
        if kind == "values":
            copied = any(child.get("name", "").startswith("sill_") for child in root)
        else:
            copied = path.stem.startswith("sill_") or any(
                ET.canonicalize(text, strip_text=True) ==
                ET.canonicalize(from_file=original, strip_text=True)
                for original in (SILL / "res" / kind).glob("sill_*.xml")
            )
        require(not copied, "use shared Sill resources", path)
        return

    java = path.suffix in {".java", ".kt"}
    if not java and path.suffix not in BUILD:
        return
    if java and {"test", "tests", "androidTest", "testFixtures"} & set(path.parts):
        return
    if path.suffix == ".py" and (path.name.startswith("test_") or path.resolve() == Path(__file__).resolve()):
        return
    if path.suffix == ".py":
        code = tokenize.untokenize(t for t in tokenize.generate_tokens(io.StringIO(text).readline)
                                   if t.type != tokenize.COMMENT)
    else:
        comments = r"#[^\n]*" if path.suffix in {".ps1", ".sh"} else r"//[^\n]*|/\*.*?\*/"
        code = re.sub(f"({QUOTED})|{comments}", lambda m: m[1] or " ", text, flags=re.S)
    if not consumer and java and not path.is_relative_to("shizuku"):
        bare = re.sub(QUOTED, " ", code)
        require(not re.search(r"\bShizukuAccess\b|(?:\brikka|`rikka`)\s*\.\s*(?:shizuku\b|`shizuku`)", bare),
                "privileged imports belong in the adapter", path)
    if java and path.stem.endswith("Test"):
        return
    fixed_zone = r'\b(?:ZoneId\.of|TimeZone\.getTimeZone|ZoneInfo)\s*\(\s*["\x27](?:Africa|America|Antarctica|Arctic|Asia|Atlantic|Australia|Europe|Indian|Pacific|Etc)/[\w+/-]+["\x27]'
    require(not re.search(fixed_zone, code), "use the device timezone", path)
    if java:
        literal = (r'\b(?:(?:setText|setHint|setContentDescription|setMessage|setTitle|setContentTitle|'
                   r'setContentText|setPositiveButton|setNegativeButton|setNeutralButton|setSubText|Text)\s*\('
                   r'|Toast\.makeText\s*\([^,]+,|(?:text|hint|contentDescription)\s*=(?!=))\s*"[^"]*\w')
        require(not re.search(literal, code), "use localized resources", path)
        version = r'(?i)\b(?:\w+_)?version(?:_?name)?\s*=\s*"v?\d+\.\d+\.\d+[-+\w.]*"'
        require(not re.search(version, code), "read the build version", path)
        bare = re.sub(QUOTED, " ", code)
        parser = r"(?i)\b(?:class\s+\w*json(?:parser|reader|tokener|lexer)\b|(?:parse|read)(?:Json\w*|Object|Array|Value)\s*\([^{};]*\))\s*\{"
        scanner = r"\.\s*(?:charAt|toCharArray|codePointAt)\s*\("
        manual = any(re.search(scanner, java_body(bare, m.end()))
                     for m in re.finditer(parser, bare))
        require(not manual,
                "use org.json for parsing", path)
    else:
        signing = r"(?i)\b(?:storeFile|storePassword|keyPassword|RELEASE_KEYSTORE_\w+)\b|--(?:ks|key-pass|keystore)\b|(?<=\w)\.(?:jks|p12|keystore)\b"
        require(not re.search(signing, code), "release signing belongs in the release workflow", path)
        local = r"(?i)(?<![\w/])(?:[a-z]:[\\/]|/(?:var/)?tmp/|/Users/|/home/)|\.exe\b"
        require(not re.search(local, code), "use portable tool names and temporary paths", path)


def red_lines(text):
    visible = re.sub(r"<!--.*?-->", "", text, flags=re.S)
    headings = r"(?m)^## Red lines\s*$"
    section = re.search(r"(?ms)^## Red lines\s*\n(.*?)(?=^## |\Z)", visible)
    required = ("Only the owner's explicit request or approval of a specific revision authorizes changes to "
                "protected principles, authorization boundaries, or their enforcement gates. Ordinary development, "
                "fixes, upgrades, and migrations do not grant that authorization; never silently weaken or bypass them. "
                "Keep the core independent of privileged adapters. Every settings transport uses the application "
                "allowlist, excludes secrets and device grants, and preserves the last valid state on failure. "
                "Maintain one reading order across window sizes, font scales, and color modes; layout follows available "
                "window space. The authoritative details and enforcement live in [contracts](docs/features/contracts.md), "
                "[design](DESIGN.md), and the [rubric](.config/truing/rubric.yaml). Resolve conflicts explicitly before affected work.")
    require(len(re.findall(headings, text)) == 1 and len(re.findall(headings, visible)) == 1
            and section and " ".join(section[1].split()) == required,
            "preserve the red lines and approval boundary", "AGENTS.md")


def sources(root, *, files=None, expected_name=None):
    bilingual(root)
    check_emulator(root, expected_name)
    if root.resolve() == SILL:
        red_lines((root / "AGENTS.md").read_text(encoding="utf8"))
    if files is None and not (root / ".git").exists():
        files = (path.relative_to(root) for path in root.rglob("*") if path.is_file())
    if files is None:
        files = subprocess.check_output(["git", "ls-files", "-z", "--cached", "--others",
                                         "--exclude-standard"], cwd=root).decode().split("\0")
    for name in filter(None, files):
        path = Path(name)
        if path.suffix in BUILD | {".java", ".kt", ".xml"} and (root / path).is_file():
            check_source(path, (root / path).read_text(encoding="utf8"), consumer=root.resolve() != SILL)


def notes(version):
    text = Path("CHANGELOG.md").read_text(encoding="utf8")
    sections = re.split(r"(?m)^## +", text)[1:]
    matches = [
        s.partition("\n")[2]
        for s in sections
        if re.fullmatch(
            rf"\[{re.escape(version)}\](?: +[-–] +\d{{4}}-\d{{2}}-\d{{2}})?",
            s.split("\n")[0].strip(),
        )
    ]
    rule = "release-notes-structure"
    require(len(matches) == 1, rule, version)
    body = matches[0].strip()
    groups = re.split(r"(?m)^### +[^\n]+\n", body)
    require(
        len(groups) > 1
        and groups[0].strip()
        and not groups[0].lstrip().startswith(("#", "-", "*"))
        and all(re.search(r"(?m)^[-*] +\S", g) for g in groups[1:])
        and not re.search(r"\n(?:[ \t]*\n){3}", matches[0]),
        rule,
        version,
    )
    require(not re.search(r"(?m)^[-*] .+ \(#\d+\)$", body), rule, version)
    print(body)


if __name__ == "__main__":
    parser = argparse.ArgumentParser()
    mode = parser.add_mutually_exclusive_group()
    mode.add_argument("--message")
    mode.add_argument("--pr", action="store_true")
    mode.add_argument("--release")
    mode.add_argument("--sources", action="store_true")
    mode.add_argument("--debug-badging", type=Path)
    mode.add_argument("--package", type=Path)
    parser.add_argument("--private", action="store_true")
    parser.add_argument("--library", action="store_true")
    parser.add_argument("--expected-name")
    args = parser.parse_args()
    if args.debug_badging:
        check_debug(Path.cwd(), args.debug_badging.read_text(encoding="utf8"))
    elif args.message is not None:
        message(args.message)
    elif args.pr:
        message(os.environ["PR_TITLE"] + "\n\n" + os.environ["PR_BODY"], True,
                os.getenv("PR_HEAD"), os.getenv("PR_LOGIN"))
    elif args.release:
        notes(args.release)
    else:
        cwd = Path.cwd()
        tracked = all_files = None
        if not args.package and not args.sources:
            tracked, all_files = git_inventory(cwd)
        if not args.package:
            sources(cwd, files=all_files, expected_name=args.expected_name)
        if not args.sources:
            documents(args.package or cwd, bool(args.package), args.private, args.library, tracked=tracked)
