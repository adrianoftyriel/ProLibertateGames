#!/usr/bin/env python3
"""Renders the iOS app icons from the Android artwork, so the two never drift.

The cloth is the Android launcher background (app/src/main/res/drawable/
ic_launcher_background.xml) cropped to the part an Android launcher shows, with
the Pro Libertate crest (shared/.../drawable/ic_crest_plg.xml) laid over it.
AppIcon is the production colourway (Wallace red), AppIconDev the dev one
(Wallace Hunting green), matching resValue("color", "tartan_field") in
app/build.gradle.kts.

Needs rsvg-convert and Pillow. Run from anywhere:

    python3 iosApp/scripts/make-app-icons.py
"""
import io
import re
import subprocess
import xml.etree.ElementTree as ET
from pathlib import Path

from PIL import Image

ROOT = Path(__file__).resolve().parents[2]
ANDROID = "{http://schemas.android.com/apk/res/android}"
BACKGROUND = ROOT / "app/src/main/res/drawable/ic_launcher_background.xml"
CREST = ROOT / "shared/src/commonMain/composeResources/drawable/ic_crest_plg.xml"
COLORS = ROOT / "app/src/main/res/values/colors.xml"
ASSETS = ROOT / "iosApp/iosApp/Assets.xcassets"
SIZE = 1024
FIELDS = {"AppIcon": "#E01B24", "AppIconDev": "#1E7A3C"}


def colour(value, colours):
    """An Android colour ("#AARRGGBB", "#RRGGBB" or "@color/x") as SVG fill and opacity."""
    if value.startswith("@color/"):
        value = colours[value[len("@color/"):]]
    value = value.lstrip("#")
    if len(value) == 8:
        return "#" + value[2:], int(value[:2], 16) / 255
    return "#" + value, 1.0


def paths(element, colours):
    out = []
    for node in element:
        tag = node.tag
        if tag == "group":
            rotation = node.get(ANDROID + "rotation", "0")
            px = node.get(ANDROID + "pivotX", "0")
            py = node.get(ANDROID + "pivotY", "0")
            out.append(f'<g transform="rotate({rotation} {px} {py})">')
            out.extend(paths(node, colours))
            out.append("</g>")
        elif tag == "path":
            attrs = [f'd="{node.get(ANDROID + "pathData")}"']
            fill = node.get(ANDROID + "fillColor")
            if fill:
                rgb, alpha = colour(fill, colours)
                alpha *= float(node.get(ANDROID + "fillAlpha", "1"))
                attrs.append(f'fill="{rgb}" fill-opacity="{alpha:g}"')
            else:
                attrs.append('fill="none"')
            stroke = node.get(ANDROID + "strokeColor")
            if stroke:
                rgb, alpha = colour(stroke, colours)
                attrs.append(f'stroke="{rgb}" stroke-opacity="{alpha:g}"')
                attrs.append(f'stroke-width="{node.get(ANDROID + "strokeWidth", "1")}"')
                join = node.get(ANDROID + "strokeLineJoin")
                if join:
                    attrs.append(f'stroke-linejoin="{join}"')
                cap = node.get(ANDROID + "strokeLineCap")
                if cap:
                    attrs.append(f'stroke-linecap="{cap}"')
            out.append(f"<path {' '.join(attrs)}/>")
    return out


def render(field):
    colours = {c.get("name"): c.text.strip() for c in ET.parse(COLORS).getroot().iter("color")}
    colours["tartan_field"] = field
    cloth = "\n".join(paths(ET.parse(BACKGROUND).getroot(), colours))
    crest = "\n".join(paths(ET.parse(CREST).getroot(), colours))
    # The adaptive icon is 108 units with the visible 72 in the middle; the
    # crest (64 units) sits centred in that, a little over half its width.
    svg = f"""<svg xmlns="http://www.w3.org/2000/svg" width="{SIZE}" height="{SIZE}" viewBox="18 18 72 72">
<rect x="0" y="0" width="108" height="108" fill="#0C0C0C"/>
{cloth}
<g transform="translate(54 55) scale(0.78) translate(-32 -33.5)">
<path d="M12,10 L52,10 L52,31 C52,44 39,53 32,57 C25,53 12,44 12,31 Z" fill="#000000" fill-opacity="0.35" transform="translate(0 1.6)"/>
{crest}
</g>
</svg>"""
    png = subprocess.run(
        ["rsvg-convert", "-w", str(SIZE), "-h", str(SIZE), "-f", "png"],
        input=svg.encode(), capture_output=True, check=True,
    ).stdout
    # Opaque RGB: App Store Connect and Xcode refuse an icon with alpha.
    return Image.open(io.BytesIO(png)).convert("RGB")


def main():
    for name, field in FIELDS.items():
        folder = ASSETS / f"{name}.appiconset"
        folder.mkdir(parents=True, exist_ok=True)
        render(field).save(folder / "icon-1024.png", optimize=True)
        print(f"wrote {folder / 'icon-1024.png'}")


if __name__ == "__main__":
    main()
