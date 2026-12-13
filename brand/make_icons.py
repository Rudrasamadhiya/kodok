"""Kotlin Go's Launch icon system: one faceted rocket, ten variations.

The rocket is traced from the approved Launch Icon System sheet. Writes the SVG series to
brand/icons/ (site, README, store listing), the Android vector drawables the shell app uses, and its
launcher icons: every rocket on a light and on a dark tile, each one an alias in the shell's manifest
that Profile turns on.
Run it again after changing a shape or a palette:

    python brand/make_icons.py
"""
import math
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
SVG_DIR = ROOT / "brand" / "icons"
RES_DIR = ROOT / "shell" / "src" / "main" / "res" / "drawable"
# The development build shows the mark too; its resources join the app's, so the name says whose it is.
DEV_CLIENT_MARK = ROOT / "devclient" / "src" / "main" / "res" / "drawable" / "kotlingo_mark.xml"
MIPMAP_DIR = ROOT / "shell" / "src" / "main" / "res" / "mipmap-anydpi"
MANIFEST = ROOT / "shell" / "src" / "main" / "AndroidManifest.xml"

# Points as traced on a 664 x 668 enlargement of the sheet's tile, mapped onto the 108-unit canvas
# Android's adaptive icons use.
def p(x, y):
    return round(x * 108 / 664, 2), round(y * 108 / 668, 2)


TIP, CREST = p(332, 88), p(332, 200)
NOSE_L, NOSE_R = p(218, 258), p(445, 258)
SHOULDER_L, SHOULDER_R = p(228, 305), p(440, 305)
DIAMOND_TOP, DIAMOND_L, DIAMOND_B, DIAMOND_R = p(332, 345), p(255, 425), p(332, 485), p(410, 425)
FIN_L_OUT, FIN_L_LOW = p(155, 380), p(155, 495)
FIN_R_OUT, FIN_R_LOW = p(510, 380), p(510, 495)
FLAME = [p(262, 430), p(402, 430), p(332, 590)]
FLAME_CORE = [p(300, 440), p(364, 440), p(332, 560)]
CENTER = p(332, 340)

# Back to front, after the flame.
FACETS = {
    "finLeftTop": [SHOULDER_L, FIN_L_OUT, DIAMOND_L],
    "finLeftLow": [FIN_L_OUT, FIN_L_LOW, DIAMOND_L],
    "finRightTop": [SHOULDER_R, FIN_R_OUT, DIAMOND_R],
    "finRightLow": [FIN_R_OUT, FIN_R_LOW, DIAMOND_R],
    "noseLeft": [TIP, NOSE_L, CREST],
    "noseRight": [TIP, CREST, NOSE_R],
    "collarLeft": [NOSE_L, CREST, SHOULDER_L],
    "collarRight": [NOSE_R, SHOULDER_R, CREST],
    "bodyLeftOuter": [CREST, SHOULDER_L, DIAMOND_L],
    "bodyLeftInner": [CREST, DIAMOND_L, DIAMOND_TOP],
    "bodyRightInner": [CREST, DIAMOND_TOP, DIAMOND_R],
    "bodyRightOuter": [CREST, DIAMOND_R, SHOULDER_R],
    "diamond": [DIAMOND_TOP, DIAMOND_L, DIAMOND_B, DIAMOND_R],
}
FLAME_TOP = FLAME[0][1]


def facets(*colors):
    """Facet colors in the order: fins (left top, left low, right top, right low), nose (left,
    right), collar (left, right), body (left outer, left inner, right inner, right outer), diamond.
    A pair is a gradient running across the facet."""
    return dict(zip(FACETS, colors))


# The ten variations of the sheet.
VARIANTS = {
    "primary": {  # 01 · the Kotlin Go app
        **facets("#4048D0", "#2B2A92", "#C2368C", ("#F0604A", "#D8405A"),
                 ("#3D63E6", "#4B33B8"), ("#F2553D", "#C23A86"), "#3A1F8A", "#A42C86",
                 ("#B455F5", "#8B3BE0"), ("#8F3DE0", "#6A2BC8"), ("#F0508F", "#D93A7A"), ("#FF9A4A", "#F26A3D"),
                 ("#4A2290", "#2E1460")),
        "flame": ("#FF5A3C", "#FF8A3A"), "core": ("#FF7A3A", "#FFB070"),
    },
    "default": {  # 02 · a project without an icon of its own
        **facets("#2E63DD", "#173A9A", "#5A9BFA", "#2F6FE8",
                 ("#4F8DF5", "#1E4FC9"), ("#7FB2FF", "#2F6FE8"), "#173A9A", "#2459D6",
                 ("#5B9BFF", "#2E6BE6"), ("#2F6FE8", "#1C4BBF"), ("#6AAEFF", "#3B7FF0"), ("#9CCBFF", "#4D93F7"),
                 ("#1A3C9E", "#0F2A78")),
        "flame": ("#3BA7F5", "#9BE7FF"), "core": ("#BDEFFF", "#E8FBFF"),
    },
    "preview": {  # 03 · preview builds
        **facets("#10B981", "#065F46", "#5EEAD4", "#0F766E",
                 ("#34D399", "#059669"), ("#A7F3D0", "#10B981"), "#065F46", "#0F9F75",
                 ("#6EE7B7", "#10B981"), ("#10B981", "#047857"), ("#5EEAD4", "#14B8A6"), ("#99F6E4", "#2DD4BF"),
                 ("#065F46", "#064E3B")),
        "flame": ("#14B8A6", "#A7F3D0"), "core": ("#D1FAE5", "#F0FDF4"), "ripples": "#34D399",
    },
    "dev": {  # 04 · development builds
        **facets("#4F46E5", "#312E81", "#8B5CF6", "#6D28D9",
                 ("#22D3EE", "#4F46E5"), ("#818CF8", "#6366F1"), "#312E81", "#4338CA",
                 ("#6366F1", "#4338CA"), ("#4F46E5", "#3730A3"), ("#7C3AED", "#6D28D9"), ("#A78BFA", "#8B5CF6"),
                 ("#312E81", "#1E1B4B")),
        "glyph": ("code", "#E0E7FF"), "circuit": "#818CF8",
    },
    "cli": {  # 05 · the CLI and tooling
        **facets("#273444", "#111827", "#2B3748", "#18212F",
                 "#1F2937", "#2B3748", "#111827", "#1A2332",
                 "#273444", "#1A2332", "#222D3D", "#2B3748",
                 "#0B1220"),
        "edges": "#22D3EE", "glyph": ("terminal", "#22D3EE"), "circuit": "#22D3EE",
    },
    "playground": {  # 06 · interactive sandbox
        **facets("#06B6D4", "#0E7490", "#FBBF24", "#F97316",
                 ("#2DD4BF", "#06B6D4"), ("#F472B6", "#FB923C"), "#0E7490", "#DB2777",
                 ("#22D3EE", "#14B8A6"), ("#8B5CF6", "#7C3AED"), ("#EC4899", "#DB2777"), ("#FDBA74", "#F97316"),
                 ("#6D28D9", "#4C1D95")),
        "flame": ("#F97316", "#FDE047"), "core": ("#FEF08A", "#FEF9C3"),
    },
    "canary": {  # 07 · experimental releases
        **facets("#F97316", "#C2410C", "#FCD34D", "#F59E0B",
                 ("#FB923C", "#EA580C"), ("#FDE047", "#FBBF24"), "#9A3412", "#D97706",
                 ("#FDBA74", "#F97316"), ("#F97316", "#C2410C"), ("#FBBF24", "#F59E0B"), ("#FDE68A", "#FBBF24"),
                 ("#9A3412", "#7C2D12")),
        "flame": ("#FF6B00", "#FFE14D"), "core": ("#FFF3B0", "#FFFBE6"),
    },
    "multiplatform": {  # 08 · cross-platform
        **facets("#7C3AED", "#4C1D95", "#C084FC", "#9333EA",
                 ("#A855F7", "#6D28D9"), ("#E879F9", "#A855F7"), "#4C1D95", "#7E22CE",
                 ("#C084FC", "#9333EA"), ("#8B5CF6", "#6D28D9"), ("#D946EF", "#A21CAF"), ("#F0ABFC", "#C026D3"),
                 ("#4C1D95", "#2E1065")),
        "flame": ("#7C3AED", "#67E8F9"), "core": ("#CFFAFE", "#ECFEFF"), "atom": ("#A855F7", "#38BDF8"),
    },
    "nightly": {  # 09 · nightly builds
        **facets("#27272A", "#09090B", "#3F3F46", "#18181B",
                 "#27272A", "#3F3F46", "#09090B", "#18181B",
                 "#3F3F46", "#27272A", "#18181B", "#27272A",
                 "#09090B"),
        "edges": "#FF7A1A", "flame": ("#FF3D00", "#FFB020"), "core": ("#FFD180", "#FFF1C1"),
    },
    "accelerator": {  # 10 · go fast
        **facets("#EF4444", "#991B1B", "#FB923C", "#EA580C",
                 ("#F97316", "#DC2626"), ("#FDBA74", "#F97316"), "#991B1B", "#C2410C",
                 ("#FB923C", "#EF4444"), ("#EF4444", "#B91C1C"), ("#F87171", "#DC2626"), ("#FDBA74", "#FB923C"),
                 ("#7F1D1D", "#450A0A")),
        "flame": ("#EF4444", "#FDE047"), "core": ("#FEF3C7", "#FFFBEB"), "streaks": "#F97316", "tilt": 45,
    },
}

GLYPHS = {
    "code": ["M50,43 L46.5,46.5 L50,50", "M55.5,42 L52.5,51", "M58,43 L61.5,46.5 L58,50"],
    "terminal": ["M47.5,43 L51,46.5 L47.5,50", "M54,51 L60.5,51"],
}
CIRCUIT = "M54,79 L54,87 M41,87 L67,87"
CIRCUIT_RINGS = [(38.4, 87), (69.6, 87)]
STREAKS = ["M12,76 L28,60", "M20,92 L34,78", "M30,102 L40,92"]
# The squircle the series sits on, in light and in dark mode.
TILES = {"light": ("#FFFFFF", "#EFEDF7"), "dark": ("#161925", "#0C0E14")}
# The launcher icons' tiles: Kotlin Go's own light one, and the series' dark one.
LAUNCHER_TILES = {"light": ("#F7F6FB", "#F7F6FB"), "dark": TILES["dark"]}
# The icon Kotlin Go starts with.
DEFAULT_ICON = ("primary", "light")
ICONS_START = "        <!-- Launcher icons, picked in Profile. Generated by brand/make_icons.py: edit that, not this. -->\n"
ICONS_END = "        <!-- End of launcher icons. -->\n"


def mix(color, target, amount):
    r, g, b = (int(color[i:i + 2], 16) for i in (1, 3, 5))
    t = 255 if target == "white" else 0
    return "#{:02X}{:02X}{:02X}".format(*(round(c + (t - c) * amount) for c in (r, g, b)))


def shade(color):
    """Every facet blends from lighter to darker, the way light falls on the sheet's rockets."""
    return color if not isinstance(color, str) else (mix(color, "white", 0.2), mix(color, "black", 0.14))


def path_of(points):
    return "M" + " L".join(f"{x:g},{y:g}" for x, y in points) + " Z"


def circle(cx, cy, r):
    return f"M{cx - r:g},{cy:g} a{r:g},{r:g} 0 1,0 {2 * r:g},0 a{r:g},{r:g} 0 1,0 {-2 * r:g},0 Z"


def ellipse(cx, cy, rx, ry, degrees):
    """An ellipse tilted by [degrees], and its two far ends (where the atom's electrons sit)."""
    a = math.radians(degrees)
    p1 = (cx - rx * math.cos(a), cy - rx * math.sin(a))
    p2 = (cx + rx * math.cos(a), cy + rx * math.sin(a))
    d = (f"M{p1[0]:.2f},{p1[1]:.2f} A{rx},{ry} {degrees} 1,0 {p2[0]:.2f},{p2[1]:.2f} "
         f"A{rx},{ry} {degrees} 1,0 {p1[0]:.2f},{p1[1]:.2f} Z")
    return d, [p1, p2]


def gradient_line(points):
    """From the facet's first point to the middle of the rest: light falls across it."""
    (x0, y0), rest = points[0], points[1:]
    return x0, y0, sum(x for x, _ in rest) / len(rest), sum(y for _, y in rest) / len(rest)


class Shape:
    """One path: filled (fill, across [points] for a gradient) or stroked (stroke, width, alpha)."""

    def __init__(self, path, fill=None, points=None, stroke=None, width=0, alpha=1.0, rotated=True):
        self.path, self.fill, self.points = path, fill, points
        self.stroke, self.width, self.alpha = stroke, width, alpha
        self.rotated = rotated  # Turned with the rocket in a tilted variant.


def shapes(variant, parts=("body", "flame")):
    """The variant's shapes, back to front."""
    v = VARIANTS[variant]
    body, flame = "body" in parts, "flame" in parts
    out = []
    if body and "ripples" in v:
        for r, alpha in ((28, 0.45), (36, 0.28), (44, 0.14)):
            out.append(Shape(circle(54, 56, r), stroke=v["ripples"], width=1.6, alpha=alpha, rotated=False))
    if body and "atom" in v:
        for degrees in (-28, 28):
            d, ends = ellipse(54, 54, 44, 12, degrees)
            out.append(Shape(d, stroke=v["atom"], width=2.2, points=[(10, 54), (98, 54)], rotated=False))
            for (x, y), color in zip(ends, v["atom"]):
                out.append(Shape(circle(x, y, 3.2), fill=color, rotated=False))
    if body and "streaks" in v:
        for d in STREAKS:
            out.append(Shape(d, stroke=v["streaks"], width=3, alpha=0.85, rotated=False))
    if flame and "flame" in v:
        out.append(Shape(path_of(FLAME), fill=v["flame"], points=FLAME))
        out.append(Shape(path_of(FLAME_CORE), fill=v["core"], points=FLAME_CORE))
    if body:
        for name, points in FACETS.items():
            out.append(Shape(path_of(points), fill=shade(v[name]), points=points))
        if "edges" in v:
            for points in FACETS.values():
                out.append(Shape(path_of(points), stroke=v["edges"], width=0.7))
        if "glyph" in v:
            kind, color = v["glyph"]
            for d in GLYPHS[kind]:
                out.append(Shape(d, stroke=color, width=2.2))
        if "circuit" in v:
            out.append(Shape(CIRCUIT, stroke=v["circuit"], width=1.6))
            for x, y in CIRCUIT_RINGS:
                out.append(Shape(circle(x, y, 2.6), stroke=v["circuit"], width=1.6))
            out.append(Shape(circle(54, 87, 1.8), fill=v["circuit"]))
    return out


# ---- SVG -------------------------------------------------------------------------------------

def glow_color(v):
    """The light a rocket gives off: its edges, or the bright side of its nose."""
    nose = v["noseRight"]
    return v.get("edges") or (nose if isinstance(nose, str) else nose[0])


def svg(variant, mode):
    v = VARIANTS[variant]
    top, bottom = TILES[mode]
    defs = [
        f'<linearGradient id="tile" x1="0" y1="0" x2="0" y2="1"><stop offset="0" stop-color="{top}"/>'
        f'<stop offset="1" stop-color="{bottom}"/></linearGradient>',
        # A soft colored glow around the rocket, stronger on the dark tile.
        f'<filter id="glow" x="-30%" y="-30%" width="160%" height="160%">'
        f'<feDropShadow dx="0" dy="{1.5 if mode == "light" else 0}" stdDeviation="{2.5 if mode == "light" else 3.2}" '
        f'flood-color="{glow_color(v)}" flood-opacity="{0.35 if mode == "light" else 0.7}"/></filter>',
    ]

    def paint(color, points, key):
        if isinstance(color, str):
            return color
        x0, y0, x1, y1 = gradient_line(points)
        defs.append(
            f'<linearGradient id="{key}" gradientUnits="userSpaceOnUse" x1="{x0:g}" y1="{y0:g}" x2="{x1:g}" y2="{y1:g}">'
            f'<stop offset="0" stop-color="{color[0]}"/><stop offset="1" stop-color="{color[1]}"/></linearGradient>'
        )
        return f"url(#{key})"

    still, turned = [], []
    for index, s in enumerate(shapes(variant)):
        if s.fill is not None:
            element = f'<path d="{s.path}" fill="{paint(s.fill, s.points, f"g{index}")}"/>'
        else:
            element = (f'<path d="{s.path}" fill="none" stroke="{paint(s.stroke, s.points, f"g{index}")}" '
                       f'stroke-width="{s.width}" stroke-opacity="{s.alpha}" stroke-linecap="round" stroke-linejoin="round"/>')
        (turned if s.rotated else still).append(element)
    rocket = "".join(turned)
    if "tilt" in v:
        cx, cy = CENTER
        rocket = f'<g transform="rotate({v["tilt"]} {cx} {cy}) translate({cx} {cy}) scale(0.86) translate({-cx} {-cy})">{rocket}</g>'
    tile = '<rect x="2" y="2" width="104" height="104" rx="26" fill="url(#tile)"/>'
    if mode == "dark":
        # A faint rim lifts the dark tile off a dark page.
        tile += '<rect x="2.5" y="2.5" width="103" height="103" rx="25.5" fill="none" stroke="#FFFFFF" stroke-opacity="0.09"/>'
    return (
        '<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 108 108" width="512" height="512">'
        f"<defs>{''.join(defs)}</defs>{tile}"
        f"<g filter=\"url(#glow)\">{''.join(still)}{rocket}</g></svg>\n"
    )


# ---- Android vector drawables ----------------------------------------------------------------

def argb(value):
    return "#FF" + value[1:]


def android_paint(attribute, color, points, indent):
    if isinstance(color, str):
        return f' android:{attribute}="{argb(color)}"', ""
    x0, y0, x1, y1 = gradient_line(points)
    pad = " " * indent
    return "", (
        f'{pad}<aapt:attr name="android:{attribute}">\n'
        f'{pad}    <gradient android:type="linear" android:startX="{x0:g}" android:startY="{y0:g}" android:endX="{x1:g}" android:endY="{y1:g}">\n'
        f'{pad}        <item android:offset="0" android:color="{argb(color[0])}" />\n'
        f'{pad}        <item android:offset="1" android:color="{argb(color[1])}" />\n'
        f"{pad}    </gradient>\n"
        f"{pad}</aapt:attr>\n"
    )


def vector_shape(s, indent, monochrome):
    pad = " " * indent
    if s.fill is not None:
        attribute, color, extra = "fillColor", ("#000000" if monochrome else s.fill), ""
    else:
        attribute, color = "strokeColor", ("#000000" if monochrome else s.stroke)
        extra = (f' android:strokeWidth="{s.width}" android:strokeAlpha="{s.alpha}"'
                 ' android:strokeLineCap="round" android:strokeLineJoin="round"')
    inline, child = android_paint(attribute, color, s.points, indent + 4)
    if not child:
        return f'{pad}<path android:pathData="{s.path}"{inline}{extra} />'
    return f'{pad}<path android:pathData="{s.path}"{extra}>\n{child}{pad}</path>'


def vector(comment, variant, parts=("body", "flame"), scale=1.0, monochrome=False):
    v = VARIANTS[variant]
    items = shapes(variant, parts)
    still = [vector_shape(s, 4, monochrome) for s in items if not s.rotated]
    turned = [vector_shape(s, 8, monochrome) for s in items if s.rotated]
    tilt = v.get("tilt", 0)
    rocket_scale = 0.86 if tilt else 1.0
    cx, cy = CENTER
    group = (f'    <group android:pivotX="{cx}" android:pivotY="{cy}" android:rotation="{tilt}"'
             f' android:scaleX="{rocket_scale}" android:scaleY="{rocket_scale}">\n' + "\n".join(turned) + "\n    </group>")
    content = "\n".join(still + [group])
    if scale != 1.0:
        # Adaptive icons show the middle 66 units; the rocket is scaled into them.
        content = (f'    <group android:pivotX="54" android:pivotY="54" android:scaleX="{scale}" android:scaleY="{scale}">\n'
                   f"{content}\n    </group>")
    return (
        '<?xml version="1.0" encoding="utf-8"?>\n'
        f"<!-- {comment} Generated by brand/make_icons.py: edit that, not this. -->\n"
        '<vector xmlns:android="http://schemas.android.com/apk/res/android"\n'
        '    xmlns:aapt="http://schemas.android.com/aapt"\n'
        '    android:width="108dp"\n    android:height="108dp"\n'
        '    android:viewportWidth="108"\n    android:viewportHeight="108">\n'
        f"{content}\n</vector>\n"
    )


# Rockets for projects without an icon of their own; the app picks one by project name.
FALLBACKS = ["default", "playground", "canary", "multiplatform", "preview"]


def main():
    SVG_DIR.mkdir(parents=True, exist_ok=True)
    for old in SVG_DIR.glob("**/kotlin-go-*.svg"):
        old.unlink()
    for mode in TILES:
        (SVG_DIR / mode).mkdir(exist_ok=True)
        for number, variant in enumerate(VARIANTS, start=1):
            (SVG_DIR / mode / f"kotlin-go-{number:02d}-{variant}.svg").write_text(svg(variant, mode), encoding="utf-8")

    for pattern in ("kg_rocket*.xml", "kg_launcher*.xml"):
        for old in RES_DIR.glob(pattern):
            old.unlink()
    drawables = {
        "kg_rocket": vector("Kotlin Go's mark inside the app.", "primary"),
        "kg_rocket_default_body": vector("The default rocket without its flame, for the loading animation.", "default", parts=("body",)),
        "kg_rocket_default_flame": vector("Its flame, animated apart while a project loads.", "default", parts=("flame",)),
    }
    for variant in FALLBACKS:
        drawables[f"kg_rocket_{variant}"] = vector(f"The {variant} rocket, for projects without an icon.", variant)
    for variant in VARIANTS:
        # Adaptive icons show the middle 66 units; the rocket is scaled into them.
        drawables[f"kg_launcher_{variant}"] = vector(f"The {variant} rocket as a launcher icon.", variant, scale=0.78)
        drawables[f"kg_launcher_{variant}_mono"] = vector(f"The {variant} launcher icon for themed icons.", variant, scale=0.78, monochrome=True)
    for mode, (top, bottom) in LAUNCHER_TILES.items():
        drawables[f"kg_launcher_tile_{mode}"] = (
            '<?xml version="1.0" encoding="utf-8"?>\n'
            f"<!-- The launcher icons' {mode} tile. Generated by brand/make_icons.py: edit that, not this. -->\n"
            '<vector xmlns:android="http://schemas.android.com/apk/res/android"\n'
            '    xmlns:aapt="http://schemas.android.com/aapt"\n'
            '    android:width="108dp"\n    android:height="108dp"\n'
            '    android:viewportWidth="108"\n    android:viewportHeight="108">\n'
            '    <path android:pathData="M0,0h108v108h-108z">\n'
            '        <aapt:attr name="android:fillColor">\n'
            '            <gradient android:type="linear" android:startX="54" android:startY="0" android:endX="54" android:endY="108">\n'
            f'                <item android:offset="0" android:color="{argb(top)}" />\n'
            f'                <item android:offset="1" android:color="{argb(bottom)}" />\n'
            "            </gradient>\n"
            "        </aapt:attr>\n"
            "    </path>\n"
            "</vector>\n"
        )
    for name, xml in drawables.items():
        (RES_DIR / f"{name}.xml").write_text(xml, encoding="utf-8")
    DEV_CLIENT_MARK.parent.mkdir(parents=True, exist_ok=True)
    DEV_CLIENT_MARK.write_text(drawables["kg_rocket"], encoding="utf-8")
    write_launcher_icons()
    print(f"flame top: {FLAME_TOP} of 108")


def write_launcher_icons():
    """An adaptive icon per rocket and tile, and the manifest aliases that put one on the home screen."""
    MIPMAP_DIR.mkdir(parents=True, exist_ok=True)
    for old in MIPMAP_DIR.glob("*.xml"):
        old.unlink()
    aliases = []
    for variant in VARIANTS:
        for mode in LAUNCHER_TILES:
            name = f"kg_icon_{variant}_{mode}"
            (MIPMAP_DIR / f"{name}.xml").write_text(
                '<?xml version="1.0" encoding="utf-8"?>\n'
                "<!-- Generated by brand/make_icons.py: edit that, not this. -->\n"
                '<adaptive-icon xmlns:android="http://schemas.android.com/apk/res/android">\n'
                f'    <background android:drawable="@drawable/kg_launcher_tile_{mode}" />\n'
                f'    <foreground android:drawable="@drawable/kg_launcher_{variant}" />\n'
                f'    <monochrome android:drawable="@drawable/kg_launcher_{variant}_mono" />\n'
                "</adaptive-icon>\n",
                encoding="utf-8",
            )
            enabled = "true" if (variant, mode) == DEFAULT_ICON else "false"
            aliases.append(
                "        <activity-alias\n"
                f'            android:name=".icon.{variant.capitalize()}{mode.capitalize()}"\n'
                f'            android:enabled="{enabled}"\n'
                '            android:exported="true"\n'
                f'            android:icon="@mipmap/{name}"\n'
                '            android:targetActivity=".home.HomeActivity">\n'
                "            <intent-filter>\n"
                '                <action android:name="android.intent.action.MAIN" />\n'
                '                <category android:name="android.intent.category.LAUNCHER" />\n'
                "            </intent-filter>\n"
                "        </activity-alias>\n"
            )
    manifest = MANIFEST.read_text(encoding="utf-8")
    start, end = manifest.index(ICONS_START), manifest.index(ICONS_END)
    MANIFEST.write_text(manifest[:start + len(ICONS_START)] + "".join(aliases) + manifest[end:], encoding="utf-8")


if __name__ == "__main__":
    main()
