"""The README's rockets: the ten Launch icons of make_icons.py, in light and dark, in flight.

They move the way the app's loading animation does (ProjectLoader in shell/.../ui/Components.kt),
with SMIL, which GitHub plays in <img>. Run it again after changing a rocket:

    python brand/make_readme_art.py
"""
from pathlib import Path

from make_icons import CENTER, FLAME_TOP, TILES, VARIANTS, glow_color, gradient_line, shapes

OUT = Path(__file__).resolve().parent / "readme"


class Art:
    """One SVG: gradients are collected as the shapes are drawn."""

    def __init__(self):
        self.defs = []
        self.count = 0

    def paint(self, color, points):
        if isinstance(color, str):
            return color
        self.count += 1
        key = f"p{self.count}"
        x0, y0, x1, y1 = gradient_line(points)
        self.defs.append(
            f'<linearGradient id="{key}" gradientUnits="userSpaceOnUse" x1="{x0:g}" y1="{y0:g}" x2="{x1:g}" y2="{y1:g}">'
            f'<stop offset="0" stop-color="{color[0]}"/><stop offset="1" stop-color="{color[1]}"/></linearGradient>')
        return f"url(#{key})"

    def parts(self, variant, parts, rotated):
        out = []
        for s in shapes(variant, parts):
            if s.rotated != rotated:
                continue
            if s.fill is not None:
                out.append(f'<path d="{s.path}" fill="{self.paint(s.fill, s.points)}"/>')
            else:
                out.append(f'<path d="{s.path}" fill="none" stroke="{self.paint(s.stroke, s.points)}" '
                           f'stroke-width="{s.width}" stroke-opacity="{s.alpha}" stroke-linecap="round" stroke-linejoin="round"/>')
        return "".join(out)

    def rocket(self, variant, mode):
        """The variant's icon in flight, as the app shows a project loading: the rocket hovers and
        its flame flickers from where it leaves the rocket."""
        v = VARIANTS[variant]
        top, bottom = TILES[mode]
        self.defs.append(
            f'<linearGradient id="tile" x1="0" y1="0" x2="0" y2="1"><stop offset="0" stop-color="{top}"/>'
            f'<stop offset="1" stop-color="{bottom}"/></linearGradient>'
            f'<filter id="glow" x="-30%" y="-30%" width="160%" height="160%">'
            f'<feDropShadow dx="0" dy="{1.5 if mode == "light" else 0}" stdDeviation="{2.5 if mode == "light" else 3.2}" '
            f'flood-color="{glow_color(v)}" flood-opacity="{0.35 if mode == "light" else 0.7}"/></filter>')
        rim = "#FFFFFF" if mode == "dark" else "#1F2328"
        flame = self.parts(variant, ("flame",), rotated=True)
        if flame:
            # 0.7 to 1.15 and back every 280 ms, like ProjectLoader's "burn".
            flame = (f'<g transform="translate(54 {FLAME_TOP:g})"><g>'
                     '<animateTransform attributeName="transform" type="scale" values="1 0.7;1 1.15;1 0.7" dur="0.28s" repeatCount="indefinite"/>'
                     '<animate attributeName="opacity" values="0.8;1;0.8" dur="0.28s" repeatCount="indefinite"/>'
                     f'<g transform="translate(-54 {-FLAME_TOP:g})">{flame}</g></g></g>')
        rocket = flame + self.parts(variant, ("body",), rotated=True)
        if "tilt" in v:
            cx, cy = CENTER
            rocket = f'<g transform="rotate({v["tilt"]} {cx} {cy}) translate({cx} {cy}) scale(0.86) translate({-cx} {-cy})">{rocket}</g>'
        still = self.parts(variant, ("body", "flame"), rotated=False)
        # Up and down by 4 % of the tile every 2.2 s, like ProjectLoader's "hover".
        spline = "0.4 0 0.2 1"
        return (f'<rect x="2" y="2" width="104" height="104" rx="26" fill="url(#tile)"/>'
                f'<rect x="2.5" y="2.5" width="103" height="103" rx="25.5" fill="none" stroke="{rim}" stroke-opacity="{0.09 if mode == "dark" else 0.08}"/>'
                f'<g filter="url(#glow)">{still}<g><animateTransform attributeName="transform" type="translate" '
                f'values="0 -2.2;0 2.2;0 -2.2" keyTimes="0;0.5;1" calcMode="spline" keySplines="{spline};{spline}" '
                f'dur="2.2s" repeatCount="indefinite"/>{rocket}</g></g>')

    def svg(self, width, height, body, title):
        return (f'<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 {width} {height}" width="512" height="512" '
                f'role="img" aria-label="{title}"><title>{title}</title><defs>{"".join(self.defs)}</defs>{body}</svg>\n')


def main():
    for old in OUT.glob("**/*.svg"):
        old.unlink()
    for mode in TILES:
        (OUT / mode).mkdir(parents=True, exist_ok=True)
        for number, variant in enumerate(VARIANTS, start=1):
            art = Art()
            body = art.rocket(variant, mode)
            (OUT / mode / f"kotlin-go-{number:02d}-{variant}.svg").write_text(
                art.svg(108, 108, body, f"Kotlin Go {variant} rocket"), encoding="utf-8")
    print("wrote", len(list(OUT.glob("**/*.svg"))), "icons")


if __name__ == "__main__":
    main()
