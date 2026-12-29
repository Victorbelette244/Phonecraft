"""Draws the laptop's textures and writes its models. Run it from the folder above this one (needs Pillow)."""
import json
from PIL import Image, ImageDraw
R = "src/main/resources/assets/phonecraft/"
SILVER, DARK, LIGHT, KEY, INK = "#8b96ae", "#5c667c", "#a3adc2", "#1d2029", "#0d0f14"

# ---- the body: 4 pixels per sixteenth of a block. Keyboard, edges, and the back of the lid.
b = Image.new("RGBA", (64, 64), SILVER)
d = ImageDraw.Draw(b)
d.rectangle((0, 0, 47, 31), outline=DARK)
d.line((1, 1, 46, 1), fill=LIGHT)
d.rectangle((3, 3, 44, 18), fill="#2a3042")
for row in range(4):
    x = 4
    wide = {0: (), 1: (0,), 2: (0, 11), 3: (0, 10)}[row]
    key = 0
    while x < 43:
        w = 4 if key in wide else 2
        d.rectangle((x, 4 + row * 3, min(43, x + w - 1), 5 + row * 3), fill="#e0485a" if (row, key) == (0, 0) else "#4b5675")
        x += w + 1
        key += 1
d.rectangle((4, 16, 11, 17), fill="#4b5675"); d.rectangle((13, 16, 32, 17), fill="#4b5675"); d.rectangle((34, 16, 43, 17), fill="#4b5675")
d.rectangle((16, 21, 31, 29), fill=DARK); d.rectangle((17, 22, 30, 28), fill="#7d88a0")
d.point((44, 29), fill="#6fe07a")
d.rectangle((48, 0, 63, 31), fill="#7d88a0"); d.line((48, 0, 63, 0), fill=LIGHT); d.line((48, 3, 63, 3), fill=DARK)
d.rectangle((0, 32, 47, 63), outline=DARK); d.line((1, 33, 46, 33), fill=LIGHT)
d.rectangle((20, 40, 27, 54), fill=LIGHT); d.rectangle((21, 41, 26, 51), fill="#3d6fb4"); d.point((23, 53), fill=DARK); d.point((24, 53), fill=DARK)
# the mouse
d.rectangle((48, 32, 53, 40), fill="#2a3042"); d.line((50, 32, 50, 35), fill=INK); d.line((51, 32, 51, 35), fill=INK)
d.rectangle((50, 33, 51, 34), fill="#4fa3e8"); d.line((48, 36, 53, 36), fill=INK)
b.save(R + "textures/block/laptop.png")

# ---- the front of the lid, with a small desktop that shows until the real one does
s = Image.new("RGBA", (64, 64), KEY)
d = ImageDraw.Draw(s)
for y in range(2, 28):
    t = y / 28
    d.line((2, y, 45, y), fill=tuple(int(a + (c - a) * t) for a, c in zip((61, 142, 224), (147, 210, 250))))
d.rectangle((2, 24, 45, 27), fill="#4cb85c"); d.rectangle((2, 27, 45, 28), fill="#171b27")
for i, c in enumerate(("#4cb85c", "#f08a4a", "#e8ecf5")):
    d.rectangle((4, 3 + i * 5, 6, 5 + i * 5), fill=c)
for x, y, c in ((12, 4, "#38415a"), (22, 9, "#e9ecf3")):
    d.rectangle((x, y, x + 17, y + 12), fill=c); d.rectangle((x, y, x + 17, y + 1), fill="#3d6fb4"); d.point((x + 16, y), fill="#e0485a")
d.point((3, 28), fill="#6fe07a")
s.save(R + "textures/block/laptop_screen.png")


def box(start, end, faces, rotation=None):
    e = {"from": start, "to": end, "faces": {side: dict(zip(("uv", "texture", "rotation"), (uv, "#" + texture) + rest)) for side, (uv, texture, *rest)
                                             in ((k, (v[0], v[1], *v[2:])) for k, v in faces.items()) for rest in (tuple(rest),)}}
    if rotation:
        e["rotation"] = rotation
    return e


def edge(length, height):
    return [12, 0, 12 + min(4, length), height]


base = box([2, 0, 3], [14, 0.8, 11], {"up": ([0, 0, 12, 8], "body", 180), "down": ([12, 1, 16, 7], "body"),
                                     **{side: (edge(4, 0.8), "body") for side in ("north", "south", "east", "west")}})
mouse = box([0.2, 0, 4.5], [1.7, 0.7, 6.75], {"up": ([12, 8, 13.5, 10.25], "body", 180), "down": ([12, 8, 13, 9], "body"),
                                             **{side: ([12, 9.5, 13.5, 10.2], "body") for side in ("north", "south", "east", "west")}})
lid = box([2, 0.8, 11], [14, 8.55, 11.5], {"north": ([0, 0, 12, 7.75], "screen"), "south": ([0, 8, 12, 16], "body"), "up": (edge(4, 0.5), "body"),
                                          "down": (edge(4, 0.5), "body"), "east": (edge(0.5, 4), "body"), "west": (edge(0.5, 4), "body")},
          {"origin": [8, 0.8, 11], "axis": "x", "angle": 22.5})
closed = box([2, 0.8, 3], [14, 1.3, 11], {"up": ([0, 8, 12, 16], "body"), **{side: (edge(4, 0.5), "body") for side in ("north", "south", "east", "west")}})
textures = {"body": "phonecraft:block/laptop", "screen": "phonecraft:block/laptop_screen", "particle": "phonecraft:block/laptop"}
hand = {"rotation": [15, 200, 0], "translation": [0, 3, 0], "scale": [0.6, 0.6, 0.6]}
display = {"gui": {"rotation": [22, 205, 0], "translation": [0.5, 3.5, 0], "scale": [0.95, 0.95, 0.95]},
           "ground": {"translation": [0, 3, 0], "scale": [0.45, 0.45, 0.45]},
           "fixed": {"rotation": [0, 180, 0], "translation": [0, 4, 0], "scale": [0.9, 0.9, 0.9]},
           "firstperson_righthand": {"rotation": [5, 200, 0], "translation": [0, 4, 0], "scale": [0.6, 0.6, 0.6]},
           "firstperson_lefthand": {"rotation": [5, 160, 0], "translation": [0, 4, 0], "scale": [0.6, 0.6, 0.6]},
           "thirdperson_righthand": hand, "thirdperson_lefthand": hand}
write = lambda path, what: json.dump(what, open(R + path, "w"), indent=2)
write("models/block/laptop.json", {"parent": "block/block", "textures": textures, "elements": [base, mouse, lid], "display": display})
write("models/block/laptop_closed.json", {"parent": "block/block", "textures": textures, "elements": [base, mouse, closed]})
write("models/item/laptop.json", {"parent": "phonecraft:block/laptop"})
write("blockstates/laptop.json", {"variants": {f"facing={side},lit={lit}": {"model": "phonecraft:block/laptop" + ("" if lit == "true" else "_closed"), "y": turn}
                                              for side, turn in (("north", 0), ("east", 90), ("south", 180), ("west", 270)) for lit in ("true", "false")}})
D = "src/main/resources/data/phonecraft/"
loot = json.load(open(D + "loot_table/blocks/screen.json"))
loot["pools"][0]["entries"][0]["name"] = "phonecraft:laptop"
del loot["pools"][0]["conditions"]
json.dump(loot, open(D + "loot_table/blocks/laptop.json", "w"), indent=2)
item = lambda name: {"item": "minecraft:" + name}
json.dump({"type": "minecraft:crafting_shaped", "category": "misc", "pattern": ["IGI", "IRI", "CCC"],
           "key": {"I": item("iron_ingot"), "G": item("glass_pane"), "R": item("redstone"), "C": item("copper_ingot")},
           "result": {"id": "phonecraft:laptop", "count": 1}}, open(D + "recipe/laptop.json", "w"), indent=2)
