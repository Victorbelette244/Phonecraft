"""Draws the two icons of the flashlight app. Needs Pillow; run it from the folder of the project."""
from PIL import Image, ImageDraw

OUT = "src/main/resources/assets/phonecraft/textures/app/"


def icon(name, base, light, dark, lit):
    im = Image.new("RGBA", (16, 16))
    d = ImageDraw.Draw(im)
    d.rectangle((0, 2, 15, 13), fill=base)
    d.rectangle((1, 1, 14, 14), fill=base)
    d.line((2, 0, 13, 0), fill=light)
    d.line((2, 15, 13, 15), fill=dark)
    d.point([(1, 14), (14, 14), (0, 13), (15, 13)], fill=dark)
    # The torch: a wide head, a neck and a handle with a button.
    d.rectangle((5, 5, 10, 6), fill="#e8ecf5" if lit else "#7d869c")
    d.rectangle((5, 7, 10, 7), fill="#9aa5bd" if lit else "#5c667c")
    d.rectangle((6, 8, 9, 13), fill="#e8ecf5" if lit else "#7d869c")
    d.line((9, 8, 9, 13), fill="#9aa5bd" if lit else "#5c667c")
    d.rectangle((7, 9, 7, 10), fill="#c9404f" if lit else "#2b3040")
    if lit:
        d.line((5, 4, 10, 4), fill="#ffffff")
        for x, y in ((7, 2), (8, 2), (7, 1), (8, 1), (4, 3), (3, 2), (11, 3), (12, 2)):
            d.point((x, y), fill="#fff6b8")
    else:
        d.line((5, 4, 10, 4), fill="#2b3040")
    im.save(OUT + name)


icon("flashlight.png", "#3a4258", "#5c667c", "#232838", False)
icon("flashlight_on.png", "#f0a83a", "#ffd98a", "#b8721a", True)
