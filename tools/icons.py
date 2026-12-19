#!/usr/bin/env python3
"""
Makes the app's icons from the iOS app's: parfait's own icons, which it keeps as SVGs in its asset catalog, each by the
name it's used by there (account, back, bell-off...), written out as Compose ImageVectors in one Kotlin file, so the
three apps draw the same signs by the same names, filled forms included (bookmark-filled, like-filled, pin-filled).

    python3 tools/icons.py ~/dev/parfait-ios/Parfait/Assets.xcassets/Icons \
        app/src/main/kotlin/social/parfait/android/ui/Icons.kt

Only what those SVGs use is understood: paths, circles and rectangles (rounded or not), in groups or not, stroked and
filled as they say, their attributes inherited from the group around them. Arcs are written out again with every number
apart, as their flags can come run together ("a1 1 0 011 1"), which Compose's path parser doesn't take.
"""

import os
import re
import sys
import xml.etree.ElementTree as ET

SVG = "{http://www.w3.org/2000/svg}"

# How many numbers each command takes at a time.
ARITY = {"m": 2, "l": 2, "h": 1, "v": 1, "c": 6, "s": 4, "q": 4, "t": 2, "a": 7, "z": 0}
NUMBER = re.compile(r"[-+]?(?:\d+\.?\d*|\.\d+)(?:[eE][-+]?\d+)?")


def numbers(text, count_flags):
    """The numbers in an arc's arguments, its two flags read as single digits."""
    out = []
    i = 0
    while i < len(text):
        c = text[i]
        if c in " ,\t\n":
            i += 1
            continue
        position = len(out) % 7
        if count_flags and position in (3, 4):
            out.append(c)
            i += 1
            continue
        m = NUMBER.match(text, i)
        if not m:
            raise ValueError(f"not a number at {text[i:i + 12]!r}")
        out.append(m.group(0))
        i = m.end()
    return out


def normalized(d):
    """A path's data with every command and number apart."""
    parts = []
    for command, args in re.findall(r"([MmLlHhVvCcSsQqTtAaZz])([^MmLlHhVvCcSsQqTtAaZz]*)", d):
        if command in "Zz":
            parts.append(command)
            continue
        found = numbers(args, command in "Aa")
        arity = ARITY[command.lower()]
        if arity and len(found) % arity:
            raise ValueError(f"{command} with {len(found)} numbers in {d!r}")
        parts.append(command + " " + " ".join(found))
    return " ".join(parts)


def num(value):
    return float(value) if value is not None else 0.0


def fmt(value):
    text = f"{value:.4f}".rstrip("0").rstrip(".")
    return text if text not in ("", "-0") else "0"


def circle(el):
    cx, cy, r = num(el.get("cx")), num(el.get("cy")), num(el.get("r"))
    return f"M {fmt(cx - r)} {fmt(cy)} A {fmt(r)} {fmt(r)} 0 1 0 {fmt(cx + r)} {fmt(cy)} A {fmt(r)} {fmt(r)} 0 1 0 {fmt(cx - r)} {fmt(cy)} Z"


def rect(el):
    x, y, w, h = num(el.get("x")), num(el.get("y")), num(el.get("width")), num(el.get("height"))
    rx = el.get("rx")
    ry = el.get("ry")
    rx = num(rx) if rx is not None else (num(ry) if ry is not None else 0.0)
    ry = num(ry) if ry is not None else rx
    rx, ry = min(rx, w / 2), min(ry, h / 2)
    if rx == 0 or ry == 0:
        return f"M {fmt(x)} {fmt(y)} H {fmt(x + w)} V {fmt(y + h)} H {fmt(x)} Z"
    return (
        f"M {fmt(x + rx)} {fmt(y)} H {fmt(x + w - rx)} A {fmt(rx)} {fmt(ry)} 0 0 1 {fmt(x + w)} {fmt(y + ry)} "
        f"V {fmt(y + h - ry)} A {fmt(rx)} {fmt(ry)} 0 0 1 {fmt(x + w - rx)} {fmt(y + h)} "
        f"H {fmt(x + rx)} A {fmt(rx)} {fmt(ry)} 0 0 1 {fmt(x)} {fmt(y + h - ry)} "
        f"V {fmt(y + ry)} A {fmt(rx)} {fmt(ry)} 0 0 1 {fmt(x + rx)} {fmt(y)} Z"
    )


INHERITED = ("fill", "stroke", "stroke-width", "stroke-linecap", "stroke-linejoin")


def shapes(el, inherited):
    """Each shape in an element and those inside it, with its stroke and fill as they come to it."""
    attrs = dict(inherited)
    for key in INHERITED:
        if el.get(key) is not None:
            attrs[key] = el.get(key)
    tag = el.tag.replace(SVG, "")
    if tag == "path":
        yield normalized(el.get("d")), attrs
    elif tag == "circle":
        yield circle(el), attrs
    elif tag == "rect":
        yield rect(el), attrs
    elif tag in ("g", "svg"):
        for child in el:
            yield from shapes(child, attrs)
    else:
        raise ValueError(f"<{tag}> isn't understood")


def kotlin_name(name):
    return "".join(part[:1].upper() + part[1:] for part in re.split(r"[-_]", name))


def main(icons, out):
    entries = []
    for folder in sorted(os.listdir(icons)):
        if not folder.endswith(".imageset"):
            continue
        name = folder[: -len(".imageset")]
        svgs = [f for f in os.listdir(os.path.join(icons, folder)) if f.endswith(".svg")]
        if len(svgs) != 1:
            continue
        root = ET.parse(os.path.join(icons, folder, svgs[0])).getroot()
        if root.get("viewBox") != "0 0 24 24":
            raise ValueError(f"{name}: a viewBox of {root.get('viewBox')}")
        parts = []
        for d, attrs in shapes(root, {"fill": "black", "stroke": "none", "stroke-width": "1"}):
            filled = attrs.get("fill", "black") not in ("none", "transparent")
            stroked = attrs.get("stroke", "none") not in ("none", "transparent")
            width = fmt(float(attrs.get("stroke-width", "1")))
            parts.append(f'Part("{d}", stroked = {str(stroked).lower()}, filled = {str(filled).lower()}, width = {width}f)')
        entries.append((name, parts))

    entries.sort(key=lambda entry: entry[0])

    lines = [
        "package social.parfait.android.ui",
        "",
        "import androidx.compose.ui.graphics.Color",
        "import androidx.compose.ui.graphics.SolidColor",
        "import androidx.compose.ui.graphics.StrokeCap",
        "import androidx.compose.ui.graphics.StrokeJoin",
        "import androidx.compose.ui.graphics.vector.ImageVector",
        "import androidx.compose.ui.graphics.vector.PathParser",
        "import androidx.compose.ui.unit.dp",
        "",
        "// Made by tools/icons.py from the iOS app's icons: change those, and run it again, rather than this.",
        "",
        "/**",
        " * The app's signs, as the web and the iOS app draw them: parfait's own, round and matched to its type, by the names",
        " * the iOS app uses for them, each made the first time it's drawn. Outlines with round ends and corners, a few filled,",
        " * all tinted where they're drawn.",
        " */",
        "object Icons {",
        "    private class Part(val d: String, val stroked: Boolean, val filled: Boolean, val width: Float)",
        "",
        "    private fun icon(name: String, vararg parts: Part): ImageVector {",
        "        val builder = ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f)",
        "        for (part in parts) {",
        "            builder.addPath(",
        "                pathData = PathParser().parsePathString(part.d).toNodes(),",
        "                fill = if (part.filled) SolidColor(Color.Black) else null,",
        "                stroke = if (part.stroked) SolidColor(Color.Black) else null,",
        "                strokeLineWidth = part.width,",
        "                strokeLineCap = StrokeCap.Round,",
        "                strokeLineJoin = StrokeJoin.Round,",
        "            )",
        "        }",
        "        return builder.build()",
        "    }",
    ]
    for name, parts in entries:
        lines.append("")
        lines.append(f"    /** `{name}` */")
        lines.append(f"    val {kotlin_name(name)}: ImageVector by lazy {{")
        lines.append(f'        icon(')
        lines.append(f'            "{name}",')
        for part in parts:
            lines.append(f"            {part},")
        lines.append("        )")
        lines.append("    }")
    lines.append("}")
    lines.append("")
    with open(out, "w") as f:
        f.write("\n".join(lines))
    print(f"{len(entries)} icons written to {out}")


if __name__ == "__main__":
    if len(sys.argv) != 3:
        sys.exit(__doc__)
    main(os.path.expanduser(sys.argv[1]), sys.argv[2])
