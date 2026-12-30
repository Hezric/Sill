# /// script
# requires-python = ">=3.11"
# dependencies = []
# ///
"""Static Android layout checks for horizontal LinearLayout sizing hazards."""
import argparse
from pathlib import Path
import sys
import xml.etree.ElementTree as ET

ANDROID = "{http://schemas.android.com/apk/res/android}"


def attr(element, name):
    return element.attrib.get(ANDROID + name)


def local(tag):
    return tag.rsplit("}", 1)[-1]


def element_name(element):
    identifier = attr(element, "id")
    tag = local(element.tag)
    if identifier:
        if identifier.startswith("@+id/"):
            identifier = identifier[5:]
        elif identifier.startswith("@id/"):
            identifier = identifier[4:]
        return f"{tag}[{identifier}]"
    return tag


def parse_weight(value):
    if value is None:
        return 0.0
    try:
        return float(value)
    except ValueError:
        return 0.0


def inspect_layout(root, source):
    findings = []
    for element in root.iter():
        if local(element.tag) not in ("LinearLayout", "android.widget.LinearLayout"):
            continue
        orientation = attr(element, "orientation") or "horizontal"
        if orientation != "horizontal":
            continue
        match_parent = []
        weighted = []
        for index, child in enumerate(list(element)):
            if attr(child, "layout_width") in ("match_parent", "fill_parent"):
                match_parent.append((index, child))
            weight = parse_weight(attr(child, "layout_weight"))
            if weight > 0:
                weighted.append((index, child, weight))
        for match_index, match_child in match_parent:
            siblings = [(index, child, weight) for index, child, weight in weighted
                        if index != match_index]
            if not siblings:
                continue
            for index, child, weight in siblings:
                findings.append(
                    f"{source}: {element_name(element)} mixes "
                    f"layout_width=match_parent child {element_name(match_child)} "
                    f"(index {match_index}) with weighted sibling {element_name(child)} "
                    f"(index {index}, weight {weight:g})"
                )
    return findings


def lint_xml_text(text, source):
    try:
        root = ET.fromstring(text)
    except ET.ParseError as error:
        return [f"{source}: invalid XML: {error}"]
    return inspect_layout(root, source)


def lint_paths(paths):
    findings = []
    for path in paths:
        path = Path(path)
        if path.is_dir():
            files = sorted(path.rglob("*.xml"))
        elif path.is_file():
            files = [path]
        else:
            findings.append(f"{path}: path does not exist")
            continue
        for file in files:
            try:
                text = file.read_text(encoding="utf8")
            except OSError as error:
                findings.append(f"{file}: cannot read XML: {error}")
                continue
            findings.extend(lint_xml_text(text, file.as_posix()))
    return findings


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("paths", nargs="*", type=Path)
    args = parser.parse_args()
    paths = args.paths or [Path("res")]
    findings = lint_paths(paths)
    if findings:
        for finding in findings:
            print(finding, file=sys.stderr)
        return 1
    print("UI lint passed")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
