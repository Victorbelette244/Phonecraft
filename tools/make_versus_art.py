"""Draws the pieces and the icon of the Versus app. Needs Pillow; run it from the folder of the project."""
from PIL import Image

TEXTURES = "src/main/resources/assets/phonecraft/textures/"
SIZE = 11
# o: outline, x: body, l: light, s: shade
PAWN = ("...........", "....ooo....", "...olxxo...", "...oxxso...", "....oxo....", "...olxso...", "...oxxso...", "..olxxxso..", ".olxxxxxso.", ".ossssssso.", ".ooooooooo.")
KNIGHT = ("...oo.o....", "..olxoxo...", ".olxxxxxo..", "olxoxxxxso.", "oxxxxxxxso.", "olxxooxxso.", ".ooo.oxxso.", "....olxxso.", "..oolxxxsoo", ".osssssssso", ".oooooooooo")
BISHOP = (".....o.....", "....olo....", "...olxso...", "..olxoxso..", "..olooxso..", "..oxxxxso..", "...oxxso...", "...olxso...", "..olxxxso..", ".ossssssso.", ".ooooooooo.")
ROOK = (".oo.ooo.oo.", ".oxoolxoxo.", ".olxxxxxso.", ".ossssssso.", "..olxxxso..", "..olxxxso..", "..olxxxso..", "..olxxxso..", ".olxxxxxso.", ".ossssssso.", ".ooooooooo.")
QUEEN = ("o...oco...o", "co..olo..oc", "olo.oxo.oso", "olxooxooxso", "olxxxxxxxso", ".olxxxxxso.", ".olxxxxxso.", "..ossssso..", ".olxxxxxso.", ".ossssssso.", ".ooooooooo.")
KING = ("....oco....", "...occco...", "....oco....", ".oo.oxo.oo.", "olxooxooxso", "olxxxxxxxso", "olxxxxxxxso", ".olxxxxxso.", "..ossssso..", ".olxxxxxso.", ".ooooooooo.")
MAN = ("...........", "...ooooo...", "..olllllo..", ".olxsssxlo.", "olxsxxxlxso", "olxsxxxlxso", "osxxlllxxso", "ossxxxxxsso", ".ossssssso.", "..ooooooo..", "...........")
CROWNED = ("...........", "...ooooo...", "..olllllo..", ".olxxxxxlo.", "olcxxcxxcso", "olccxcxccso", "oxcccccccso", "osxcccccxso", ".ossssssso.", "..ooooooo..", "...........")
DIAMOND = (".....o.....", "....olo....", "...ollxo...", "..ollxxxo..", ".ollxxxxso.", "olllxxxxsso", ".oxxxxxsso.", "..oxxxsso..", "...oxsso...", "....oso....", ".....o.....")
CUT = ("...........", "..ooooooo..", ".olllllxxo.", "ollxxxxxsso", "olxllxxxsso", "olxlxxxxsso", "olxxxxxxsso", "oxxxxxxssso", ".oxsssssso.", "..ooooooo..", "...........")

SETS = [
    ((PAWN, KNIGHT, BISHOP, ROOK, QUEEN, KING), {"o": "#4a3d33", "x": "#f1e6cf", "l": "#ffffff", "s": "#cbb795", "c": "#e0a526"}),
    ((PAWN, KNIGHT, BISHOP, ROOK, QUEEN, KING), {"o": "#14141c", "x": "#474b60", "l": "#7f86a3", "s": "#2f3244", "c": "#ffd75a"}),
    ((MAN, CROWNED), {"o": "#4a3d33", "x": "#f1e6cf", "l": "#ffffff", "s": "#cbb795", "c": "#e0a526"}),
    ((MAN, CROWNED), {"o": "#3a0f16", "x": "#b8323f", "l": "#e2636b", "s": "#8a2130", "c": "#ffd75a"}),
    ((DIAMOND,), {"o": "#6e1622", "x": "#e0384a", "l": "#ff9aa0", "s": "#a82236"}),
    ((CUT,), {"o": "#0f5140", "x": "#2fbf87", "l": "#a4f5cf", "s": "#1c8b66"}),
]


def rgba(color):
    return tuple(int(color[i:i + 2], 16) for i in (1, 3, 5)) + (255,)


def draw(image, rows, colors, left, top):
    assert len(rows) == SIZE and all(len(row) == SIZE for row in rows), rows
    for y, row in enumerate(rows):
        for x, letter in enumerate(row):
            if letter != ".":
                image.putpixel((left + x, top + y), rgba(colors[letter]))


sheet = Image.new("RGBA", (SIZE * 6, SIZE * len(SETS)))
for line, (pieces, colors) in enumerate(SETS):
    for column, piece in enumerate(pieces):
        draw(sheet, piece, colors, column * SIZE, line * SIZE)
sheet.save(TEXTURES + "gui/versus.png")

# A knight on a tile of which each half belongs to one side
icon = Image.new("RGBA", (16, 16))
for y in range(16):
    for x in range(16):
        edge = min(x, 15 - x) + min(y, 15 - y)
        if edge >= 2:
            light = x + y < 15
            icon.putpixel((x, y), rgba(("#b83a86" if light else "#46308c") if y > 13 else ("#e85aa8" if light else "#6a4cc8")))
draw(icon, KNIGHT, SETS[0][1], 3, 2)
icon.save(TEXTURES + "app/versus.png")
