# /// script
# requires-python = ">=3.11"
# dependencies = []
# ///
"""Offline checks for the Sill native UI components and resources."""
import os
import re
import subprocess
import tempfile
import xml.etree.ElementTree as ET
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
ANDROID = "{http://schemas.android.com/apk/res/android}"


def check(condition, message):
    if not condition:
        raise AssertionError(message)


def local(tag):
    return tag.rsplit("}", 1)[-1]


def attr(element, name):
    value = element.attrib.get(ANDROID + name)
    check(value is not None, f"missing android:{name} on <{local(element.tag)}>")
    return value


def maybe_attr(element, name):
    return element.attrib.get(ANDROID + name)


def child(element, tag):
    matches = [item for item in element if local(item.tag) == tag]
    check(len(matches) == 1, f"expected one <{tag}> in <{local(element.tag)}>")
    return matches[0]


def discover_tools():
    sdk = Path(os.environ["ANDROID_HOME"])
    tools = Path(os.getenv("ANDROID_BUILD_TOOLS", sdk / "build-tools/35.0.1"))
    binary = Path(os.environ["JAVA_HOME"]) / "bin"
    return {
        "aapt2": tools / "aapt2",
        "android_jar": Path(os.getenv("ANDROID_JAR", sdk / "platforms/android-35/android.jar")),
        "d8_jar": tools / "lib/d8.jar",
        "javac": binary / "javac",
        "java": binary / "java",
    }


def check_resource_names():
    res = ROOT / "res"
    for path in sorted(res.rglob("*.xml")):
        if not path.parent.name.startswith("values"):
            check(path.stem.startswith("sill_"),
                  f"non-values resource filename must use sill_ prefix: {path}")
        text = path.read_text(encoding="utf8")
        check(path.name == "colors.xml" or not re.search(r"#[0-9a-fA-F]{3,8}\b", text),
              f"use palette roles instead of literal colors: {path}")
    layout_dir = res / "layout"
    check({p.stem for p in layout_dir.glob("*.xml")} == {"sill_shell"},
          "layout resources are exactly sill_shell")
    check({p.stem for p in (res / "drawable").glob("*.xml")}
          == {"sill_card", "sill_status", "sill_dot", "sill_primary", "sill_tonal", "sill_settings", "sill_close",
              "sill_chevron", "sill_github", "sill_external"},
          "drawable resources match the frozen names")
    expected_colors = {
        "sill_primary_fill", "sill_tonal_fill", "sill_primary_label",
        "sill_tonal_label", "sill_link_label", "sill_primary_ripple",
        "sill_tonal_ripple",
    }
    actual_colors = {p.stem for p in (res / "color").glob("*.xml")}
    check(expected_colors <= actual_colors, "color state lists exist")
    for path in sorted((res / "layout").glob("*.xml")) + sorted((res / "drawable").glob("*.xml")) \
            + sorted((res / "color").glob("*.xml")):
        root = ET.parse(path).getroot()
        for element in root.iter():
            for key, value in element.attrib.items():
                if key == ANDROID + "id" and not value.startswith("@android:"):
                    check(value.startswith("@+id/sill_") or value.startswith("@id/sill_"),
                          f"resource id must use sill_ prefix: {value}")
                for prefix in ("@layout/", "@drawable/", "@color/", "@dimen/", "@id/"):
                    if value.startswith(prefix):
                        check(value[len(prefix):].startswith("sill_"),
                              f"local resource reference must use sill_ prefix: {value}")


def check_shell_layout():
    path = ROOT / "res" / "layout" / "sill_shell.xml"
    text = path.read_text(encoding="utf8")
    root = ET.parse(path).getroot()
    check(local(root.tag) == "ScrollView", "sill_shell is a scrollable shell")
    check(attr(root, "id") == "@+id/sill_shell", "shell id is sill_shell")
    check(attr(root, "background") == "@color/sill_page", "shell uses sill_page")
    check(attr(root, "fillViewport") == "true", "shell fills the viewport")
    children = list(root)
    check(len(children) == 1, "shell holds one column child")
    column = children[0]
    check(local(column.tag) == "LinearLayout", "sill_column is a LinearLayout")
    check(attr(column, "id") == "@+id/sill_column", "column id is sill_column")
    check(attr(column, "orientation") == "vertical", "column is vertical")
    check(attr(column, "layout_width") == "match_parent" and
          attr(column, "layout_height") == "wrap_content", "column fills width")
    check(attr(column, "paddingStart") == "@dimen/sill_gutter"
          and attr(column, "paddingEnd") == "@dimen/sill_gutter",
          "column centers with symmetric sill_gutter padding")
    check(attr(column, "paddingTop") == "@dimen/sill_top", "column uses sill_top")
    check(attr(column, "paddingBottom") == "@dimen/sill_space",
          "column uses sill_space bottom padding")
    check(maybe_attr(column, "paddingLeft") is None
          and maybe_attr(column, "paddingRight") is None,
          "column uses start/end padding")
    wide = {el.attrib["name"] for el in ET.parse(
        ROOT / "res" / "values-w600dp" / "dimens.xml").getroot()
        if local(el.tag) == "dimen"}
    used = set(re.findall(r"@dimen/(sill_\w+)", text))
    check({"sill_gutter", "sill_top"} <= used & wide,
          "shell dimensions have wide overrides")
    for attr_name in ("layout_width", "layout_height"):
        for element in root.iter():
            value = maybe_attr(element, attr_name)
            if value is not None:
                check(not re.fullmatch(r"\d+(?:\.\d+)?(?:dp|dip|px|sp)", value),
                      f"avoid fixed {attr_name} on adaptive shell: {value}")


def check_tokens():
    def values(folder, file):
        return {el.attrib["name"]: el.text for el in ET.parse(ROOT / "res" / folder / file).getroot()}

    for folder, page, card, ink, accent in (
            ("values", "@android:color/system_neutral1_10", "@android:color/system_neutral1_100", "@android:color/system_neutral1_900", "@android:color/system_accent1_600"),
            ("values-night", "#111418", "@android:color/system_neutral1_900", "@android:color/system_neutral1_50", "@android:color/system_accent1_200")):
        colors = values(folder, "colors.xml")
        theme = "light" if folder == "values" else "dark"
        system = values(folder + "-v34", "colors.xml")
        for role, token in (("tonal", "primary_container"), ("on_tonal", "on_primary_container"),
                            ("surface_container_highest", "surface_container_highest"),
                            ("ink_variant", "on_surface_variant")):
            check("sill_" + role in colors, role)
            check(system["sill_" + role] == f"@android:color/system_{token}_{theme}", token)
        for key, token in (("page", "surface"), ("card", "surface_container"), ("high", "surface_container_high")):
            check(system["sill_" + key] == f"@android:color/system_{token}_{theme}", key)
        expected = ("#111418", "#004880", "#d3e4ff") if theme == "dark" else ("#f8f9ff", "#d3e4ff", "#001c38")
        check(tuple(colors["sill_blue_" + key] for key in ("page", "tonal", "on_tonal")) == expected, theme)
        for role, color in (("page", page), ("card", card), ("ink", ink), ("primary", accent)):
            check(colors[f"sill_{role}"] == color, f"{folder} {role}")
    dims = values("values", "dimens.xml")
    for role, dp in (("card_padding", 20), ("group_gap", 4), ("dot", 6), ("target", 48),
                     ("action_min", 88), ("action_padding", 24), ("action_gap", 8),
                     ("heading_top", 24), ("heading_bottom", 8)):
        check(dims[f"sill_{role}"] == f"{dp}dp", role)
    check(values("values-w600dp", "dimens.xml")["sill_card_padding"] == "24dp", "wide card")


def check_drawables():
    directory = ROOT / "res" / "drawable"

    card = ET.parse(directory / "sill_card.xml").getroot()
    check(local(card.tag) == "shape" and attr(card, "shape") == "rectangle",
          "sill_card is a rounded rectangle")
    check(attr(child(card, "solid"), "color") == "@color/sill_card",
          "sill_card uses the card role")
    check(attr(child(card, "corners"), "radius") == "@dimen/sill_card_radius",
          "sill_card uses sill_card_radius")

    status = ET.parse(directory / "sill_status.xml").getroot()
    check(local(status.tag) == "shape" and attr(status, "shape") == "rectangle",
          "sill_status is a rectangle tag")
    check(all(local(element.tag) != "ripple" for element in status.iter()),
          "sill_status is outlined, not a ripple")
    check(attr(child(status, "solid"), "color") == "@android:color/transparent",
          "sill_status is outlined rather than filled")
    stroke = child(status, "stroke")
    check(attr(stroke, "width") == "1dp", "sill_status has a thin outline")
    check(attr(stroke, "color") == "@color/sill_outline_variant", "status outline uses sill_outline_variant")
    check(attr(child(status, "corners"), "radius") == "@dimen/sill_status_radius",
          "sill_status uses sill_status_radius")
    padding = child(status, "padding")
    for side in ("left", "top", "right", "bottom"):
        check(attr(padding, side) == ("10dp" if side in ("left", "right") else "4dp"),
              f"sill_status has {side} padding")

    dot = ET.parse(directory / "sill_dot.xml").getroot()
    check(local(dot.tag) == "shape" and attr(dot, "shape") == "oval",
          "sill_dot is oval")
    size = child(dot, "size")
    check(attr(size, "width") == "@dimen/sill_dot"
          and attr(size, "height") == "@dimen/sill_dot",
          "sill_dot uses its own diameter")
    check(attr(child(dot, "solid"), "color") == "@color/sill_primary",
          "sill_dot has a base tint")

    for name in ("sill_primary", "sill_tonal"):
        ripple = ET.parse(directory / f"{name}.xml").getroot()
        check(local(ripple.tag) == "ripple", f"{name} is a pressed ripple")
        check(attr(ripple, "color") == f"@color/{name}_ripple",
              f"{name} uses its ripple color state list")
        items = [item for item in ripple if local(item.tag) == "item"]
        check(len(items) == 2, f"{name} has content and mask layers")
        masks = [item for item in items
                 if item.attrib.get(ANDROID + "id") == "@android:id/mask"]
        contents = [item for item in items
                    if item.attrib.get(ANDROID + "id") != "@android:id/mask"]
        check(len(masks) == 1 and len(contents) == 1, f"{name} has one mask layer")
        for item in items:
            shape = child(item, "shape")
            check(local(shape.tag) == "shape" and attr(shape, "shape") == "rectangle",
                  f"{name} layer is a rectangle")
            check(attr(child(shape, "corners"), "radius") == "20dp",
                  f"{name} has a 20dp radius")
            check(attr(item, "top") == attr(item, "bottom") == "4dp", f"{name} insets")
        content_shape = child(contents[0], "shape")
        check(attr(child(content_shape, "solid"), "color") == f"@color/{name}_fill",
              f"{name} uses a disabled-aware fill state list")
        mask_shape = child(masks[0], "shape")
        check(attr(child(mask_shape, "solid"), "color") == "@android:color/white",
              f"{name} ripple mask is opaque")


def check_color_state_lists():
    directory = ROOT / "res" / "color"
    expected = {
        "sill_primary_fill": "@color/sill_primary",
        "sill_tonal_fill": "@color/sill_tonal",
        "sill_primary_label": "@color/sill_on_primary",
        "sill_tonal_label": "@color/sill_on_tonal",
        "sill_link_label": "@color/sill_primary",
        "sill_primary_ripple": "@color/sill_on_primary",
        "sill_tonal_ripple": "@color/sill_on_tonal",
    }
    for name, color in expected.items():
        root = ET.parse(directory / f"{name}.xml").getroot()
        check(local(root.tag) == "selector", f"{name} is a color state list")
        items = [item for item in root if local(item.tag) == "item"]
        check(items, f"{name} has states")
        if name.endswith("_ripple"):
            for item in items:
                check(attr(item, "color") == color, f"{name} uses {color}")
                alpha_text = maybe_attr(item, "alpha")
                check(alpha_text is not None and 0 < float(alpha_text) < 1,
                      f"{name} uses a translucent ripple")
            continue
        default_items = []
        for item in items:
            check(attr(item, "color") == color, f"{name} uses {color}")
            alpha_text = maybe_attr(item, "alpha")
            if maybe_attr(item, "state_enabled") == "false":
                check(alpha_text is not None and 0 < float(alpha_text) < 1,
                      f"{name} dims disabled color")
            else:
                default_items.append(item)
                if alpha_text is not None:
                    check(float(alpha_text) == 1, f"{name} default is opaque")
        check(len(default_items) == 1, f"{name} has one default enabled item")
        disabled = [item for item in items
                    if maybe_attr(item, "state_enabled") == "false"]
        check(len(disabled) == 1, f"{name} has a disabled state")


def run(*args):
    subprocess.run([str(arg) for arg in args], check=True)


def check_sheet_actions():
    ui = ROOT / "ui/com/hezric/sill"
    sheet = (ui / "AdaptiveScreen.java").read_text(encoding="utf8")
    expressive = (ui / "Expressive.java").read_text(encoding="utf8")
    check(sheet.count("new LayoutParams(0, MATCH_PARENT, 1)") == 2 and "ControlRules.split(" in sheet,
          "equal panes use the tested width breakpoint")
    check("wide ? Expressive.dp(getContext(), 16) : 0" in sheet,
          "footer aligns with the 20dp inset minus the primary drawable's 4dp inset")
    check("panel = scroll(right)" in sheet and "(wide ? right : sheet).addView(settings)" in sheet
          and "scroll.setFillViewport(true)" in sheet and "scroll.addView(child, MATCH_PARENT, WRAP_CONTENT)" in sheet
          and "settings.setLayoutParams(new LayoutParams(MATCH_PARENT, WRAP_CONTENT, 1))" in sheet
          and "new android.widget.Space(c), new LayoutParams(MATCH_PARENT, Expressive.dp(c, 12), 1)" in sheet,
          "footer fills spare height inside the scrolling pane")
    check("android.permission.INTERNET" not in (ROOT / "AndroidManifest.xml").read_text(), "external browser only")
    check("makeSheet(container, title, closeLabel, true)" in sheet
          and "content.getLayoutParams().width = adaptive && ControlRules.split(width," in sheet
          and "? width / 2 : MATCH_PARENT" in sheet, "panel width follows the measured window")
    check("sheet.addView(header, MATCH_PARENT, WRAP_CONTENT)" in sheet, "sheet header fills pane")
    check("header.addView(close, target, target)" in sheet and "target = Expressive.dp(c, 48)" in sheet,
          "close uses a square 48dp target")
    check("setContentDescription(closeLabel)" in sheet and "setPaddingRelative(gap, 0, Expressive.dp(c, 10), 0)" in sheet,
          "centered close glyph aligns with the 16dp content edge")
    check("R.drawable.sill_close" in sheet and "circleRipple" in sheet, "inset close circle")
    check("list_selector_background" not in sheet and "selectableItemBackground" not in sheet
          and "gear.setBackground(Expressive.circleRipple" in sheet, "gear uses a neutral circular ripple")
    check("ValueAnimator.areAnimatorsEnabled()" in sheet and "gear.animate().rotation(" in sheet
          and "setOnDismissListener" in sheet and "setDuration(280)" in sheet, "gear motion and return")
    check("window.setDecorFitsSystemWindows(false)" in sheet
          and "window.setNavigationBarContrastEnforced(false)" in sheet
          and "window.setNavigationBarColor(Color.TRANSPARENT)" in sheet
          and "window.setStatusBarColor(Color.TRANSPARENT)" in sheet, "transparent edge-to-edge sheet")
    glyph = ET.parse(ROOT / "res/drawable/sill_close.xml").getroot()
    check(attr(glyph, "width") == "20dp" and attr(child(glyph, "path"), "strokeLineCap") == "round",
          "round line cap on the 20dp close glyph")
    check("setDuration(280)" in expressive and "setInterpolator(SPRING)" in expressive
          and "areAnimatorsEnabled()" in expressive and "setCornerRadii" in expressive, "tile motion")
    for label in ("grantLabel", "importLabel", "exportLabel"):
        check(f"action(line, {label})" in expressive, label)
    check("b.setMinHeight(dp(c, 48))" in expressive and "b.setMinWidth(dp(c, 48))" in expressive,
          "row actions have 48dp touch targets")


def main():
    check_sheet_actions()
    check_resource_names()
    check_shell_layout()
    check_tokens()
    check_drawables()
    check_color_state_lists()
    tools = discover_tools()
    with tempfile.TemporaryDirectory() as folder:
        work = Path(folder)
        gen = work / "gen"
        gen.mkdir()
        classes = work / "classes"
        classes.mkdir()
        res_zip = work / "res.zip"
        apk = work / "test.apk"
        run(tools["aapt2"], "compile", "--dir", ROOT / "res", "-o", res_zip)
        run(tools["aapt2"], "link", "-I", tools["android_jar"],
            "--manifest", ROOT / "AndroidManifest.xml", "--java", gen,
            "-o", apk, res_zip)
        check(apk.is_file() and apk.stat().st_size > 0,
              "aapt2 link produces a resource archive")
        sources = [*sorted((ROOT / "api").rglob("*.java")),
                   *sorted((ROOT / "ui").rglob("*.java")),
                   *sorted(gen.rglob("R.java"))]
        run(tools["javac"], "--release", "11", "-Xlint:all", "-Werror",
            "-cp", tools["android_jar"], "-d", classes, *sources)

        d8_out = work / "dex"
        d8_out.mkdir()
        class_files = sorted(classes.rglob("*.class"))
        check(class_files, "product classes compiled")
        run(tools["java"], "-cp", tools["d8_jar"], "com.android.tools.r8.D8",
            "--min-api", "31", "--lib", tools["android_jar"],
            "--output", d8_out, *class_files)
        dex = d8_out / "classes.dex"
        check(dex.is_file() and dex.read_bytes()[:4] == b"dex\n",
              "D8 produces an Android dex")

        stubs = work / "stubs"
        stubs.mkdir()
        stub_sources = sorted((ROOT / "tests" / "ui" / "stubs").rglob("*.java"))
        run(tools["javac"], "--release", "11", "-Xlint:all", "-Werror",
            "-cp", tools["android_jar"], "-d", stubs, *stub_sources)
        test_classes = work / "test-classes"
        test_classes.mkdir()
        run(tools["javac"], "--release", "11", "-Xlint:all", "-Werror",
            "-cp", os.pathsep.join([str(classes), str(stubs), str(tools["android_jar"])]),
            "-d", test_classes, *(ROOT / "tests" / "ui").glob("*Test.java"))
        run(tools["java"], "-ea", "-cp", os.pathsep.join([str(test_classes), str(classes)]),
            "com.hezric.sill.ControlTest")
        run(tools["java"],
            "-cp", os.pathsep.join([str(test_classes), str(classes), str(stubs), str(tools["android_jar"])]),
            "ComponentsTest")
        run(tools["java"], "-ea", "-cp",
            os.pathsep.join(map(str, [test_classes, classes, stubs, tools["android_jar"]])),
            "SettingsViewsTest")
    print("Sill UI checks passed")


if __name__ == "__main__":
    main()
