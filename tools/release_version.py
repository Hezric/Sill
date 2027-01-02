"""Check a release against the last signed, published first-parent tag."""
import os
from pathlib import Path
import re
import subprocess
import tomllib

from product_policy import github, notes, require

VERSION = r"(?:0|[1-9]\d*)\.(?:0|[1-9]\d*)\.(?:0|[1-9]\d*)"


def git(*args):
    return subprocess.check_output(["git", *args], encoding="utf8").strip()


def next_version(base, messages):
    major, minor, patch = map(int, base.split("."))
    breaking = feature = fix = False
    for message in messages:
        header = message.partition("\n")[0]
        if re.match(r"^[a-z]+(?:\([^)]+\))?!:", header) or re.search(
                r"(?m)^BREAKING[ -]CHANGE: ", message):
            breaking = True
        elif not re.match(r"^[a-z]+\((ci|repo|test|release)\)", header):
            feature |= bool(re.match(r"^feat(?:\([^)]+\))?:", header))
            fix |= bool(re.match(r"^(fix|perf)(?:\([^)]+\))?:", header))
    if breaking and major:
        return f"{major + 1}.0.0"
    if breaking or feature:
        return f"{major}.{minor + 1}.0"
    require(fix, "release-version", "no releasable changes since " + base)
    return f"{major}.{minor}.{patch + 1}"


def check_candidate(base, messages, version, heading, tag):
    expected = next_version(base, messages)
    require(version == heading == expected and (not tag or tag == "v" + expected),
            "release-version", f"expected v{expected} after v{base}, got {version}, {heading}, {tag}")


def history(start, end):
    return git("log", "--no-merges", "--format=%B%x00", f"{start}..{end}").split("\x00\n")


def check_release(tag):
    bump = tomllib.loads(Path("cliff.toml").read_text(encoding="utf8"))["bump"]
    require(bump.get("breaking_always_bump_major") is False
            and bump.get("features_always_bump_minor") is True,
            "release-version", "git-cliff must preserve pre-1.0 increments")
    require(git("rev-parse", "--is-shallow-repository") == "false",
            "release-version", "full history is required")
    # An annotated release tag may already point at HEAD on a retry.
    previous = git("describe", "--first-parent", "--abbrev=0", "--match", "v[0-9]*", "HEAD^")
    require(re.fullmatch("v" + VERSION, previous), "release-version", "no previous release")
    base = previous[1:]
    ref = "refs/tags/" + previous
    version = tomllib.loads(Path("version.toml").read_text(encoding="utf8"))["version"]
    headings = re.findall(r"(?m)^## +(.+)$", Path("CHANGELOG.md").read_text(encoding="utf8"))
    require(headings and re.fullmatch(r"\[" + VERSION + r"\]", headings[0]),
            "release-version", "expected a version at the top of CHANGELOG.md")
    heading = headings[0][1:-1]
    if not tag and version == heading == base:
        return
    if os.environ.get("GITHUB_ACTIONS") == "true":
        obj = github("git/tags/" + git("rev-parse", ref))
        published = github("releases/tags/" + previous)
        require(obj["verification"]["verified"] and obj["tag"] == published["tag_name"] == previous
                and not published["draft"] and not published["prerelease"],
                "release-version", "unverified or unpublished baseline " + previous)
    else:
        git("verify-tag", ref)
    require(tomllib.loads(git("show", ref + ":version.toml"))["version"] == base,
            "release-version", "baseline tag and version differ")
    check_candidate(base, history(ref, "HEAD"), version, heading, tag)
    if os.environ.get("GITHUB_EVENT_NAME") == "pull_request":
        # GitHub tests the merge ref. Check the future squash independently.
        squash = os.environ["PR_TITLE"] + "\n\n" + os.environ["PR_BODY"]
        check_candidate(base, history(ref, "HEAD^1") + [squash], version, heading, tag)
    if tag:
        require(git("rev-parse", "refs/tags/" + tag + "^{commit}") == git("rev-parse", "HEAD"),
                "release-version", "tag does not identify the tested revision")
    print(f"Verified release increment {previous} -> v{version}")
    notes(version)


if __name__ == "__main__":
    check_release(os.environ.get("RELEASE_TAG", ""))
