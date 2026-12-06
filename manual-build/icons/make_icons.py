"""Draw the Universal Odoo POS launcher icons (generic POS theme, not SaJa-specific).

Variants: receipt (green, default), cart (blue), store (amber).
Outputs: mipmap-mdpi/hdpi/xhdpi/xxhdpi/xxxhdpi PNGs (48/72/96/144/192),
adaptive-icon foregrounds (432x432, mark centred in the safe zone),
and the XML wrappers are written by hand in res/.
"""
from PIL import Image, ImageDraw
import os

# Resolve res/ relative to this script (manual-build/icons/) so the
# generator works from any checkout, not just the original VM path.
RES = os.path.normpath(os.path.join(
    os.path.dirname(os.path.abspath(__file__)),
    "..", "..", "app", "src", "main", "res"))
S = 512

GREEN = (2, 171, 55, 255)      # #02AB37
BLUE = (30, 111, 217, 255)     # #1E6FD9
AMBER = (232, 145, 12, 255)    # #E8910C
WHITE = (255, 255, 255, 255)


def rounded_bg(draw, color):
    draw.rounded_rectangle([0, 0, S - 1, S - 1], radius=96, fill=color)


def draw_receipt(draw):
    # White receipt sheet with zigzag bottom edge.
    x0, x1, y0 = 176, 336, 118
    draw.rounded_rectangle([x0, y0, x1, 330], radius=18, fill=WHITE)
    # Zigzag bottom: triangles pointing down from y=330 to y=360.
    step = 20
    for i in range(8):
        xa = x0 + i * step
        draw.polygon([(xa, 330), (xa + step, 330), (xa + step // 2, 360)], fill=WHITE)
    # Text lines (green) + a bold total line.
    for j, y in enumerate((180, 218, 256)):
        draw.rounded_rectangle([206, y, 306, y + 12], radius=6, fill=GREEN)
    draw.line([(206, 292), (306, 292)], fill=GREEN, width=4)
    draw.rounded_rectangle([206, 306, 286, 322], radius=6, fill=GREEN)
    # White circle with green check overlapping the bottom-right.
    draw.ellipse([312, 318, 388, 394], fill=WHITE)
    draw.line([(330, 356), (346, 372), (372, 338)], fill=GREEN, width=11)


def draw_cart(draw):
    # White shopping cart: handle, rim, basket with slits, two wheels.
    draw.line([(128, 138), (152, 192)], fill=WHITE, width=18)
    draw.line([(140, 192), (372, 192)], fill=WHITE, width=18)
    draw.polygon([(152, 192), (360, 192), (338, 322), (176, 322)], fill=WHITE)
    for x in (232, 282):
        draw.line([(x, 214), (x, 300)], fill=BLUE, width=10)
    draw.ellipse([186, 344, 222, 380], fill=WHITE)
    draw.ellipse([298, 344, 334, 380], fill=WHITE)


def draw_store(draw):
    # White storefront: awning with scalloped edge, body, door, windows.
    draw.polygon([(140, 148), (372, 148), (352, 208), (160, 208)], fill=WHITE)
    for x in (202, 256, 310):
        draw.line([(x, 148), (x, 208)], fill=AMBER, width=12)
    for cx in (172, 224, 276, 328):
        draw.pieslice([cx - 26, 182, cx + 26, 234], start=0, end=180, fill=WHITE)
    draw.rectangle([166, 208, 346, 344], fill=WHITE)
    draw.rectangle([186, 244, 222, 284], fill=AMBER)
    draw.rectangle([290, 244, 326, 284], fill=AMBER)
    draw.rectangle([238, 258, 274, 344], fill=AMBER)


VARIANTS = {
    "default": (GREEN, draw_receipt),
    "cart": (BLUE, draw_cart),
    "store": (AMBER, draw_store),
}
DENSITIES = {"mdpi": 48, "hdpi": 72, "xhdpi": 96, "xxhdpi": 144, "xxxhdpi": 192}


def main():
    for name, (color, fn) in VARIANTS.items():
        suffix = "" if name == "default" else f"_{name}"
        img = Image.new("RGBA", (S, S), (0, 0, 0, 0))
        d = ImageDraw.Draw(img)
        rounded_bg(d, color)
        fn(d)
        # Legacy mipmap PNGs.
        for dens, px in DENSITIES.items():
            outdir = os.path.join(RES, f"mipmap-{dens}")
            os.makedirs(outdir, exist_ok=True)
            img.resize((px, px), Image.LANCZOS).save(
                os.path.join(outdir, f"ic_launcher{suffix}.png"))
        # Adaptive foreground: mark centred, 268px on a 432px canvas.
        fg = Image.new("RGBA", (432, 432), (0, 0, 0, 0))
        mark = img.resize((268, 268), Image.LANCZOS)
        fg.paste(mark, (82, 82), mark)
        fg.save(os.path.join(RES, "drawable", f"ic_launcher_foreground{suffix}.png"))
        print("wrote", name)


if __name__ == "__main__":
    main()
