"""Build 12 native-size chest panels. Never paint the player's inventory."""
from pathlib import Path
import struct
import zlib

root = Path("target/pack/ItemsAdder/contents/vephilim_economy")
images = root / "textures/font"
images.mkdir(parents=True, exist_ok=True)
config = ["info:", "  namespace: vephilim_economy", "font_images:"]


def chunk(tag, data):
    return struct.pack(">I", len(data)) + tag + data + struct.pack(">I", zlib.crc32(tag + data))


def panel(theme, rows, colors):
    width, height = 176, 18 * rows + 18
    base, rim, light, edge, slot, shadow = [bytes.fromhex(c + "ff") for c in colors]
    pixels = [[base] * width for _ in range(height)]

    def rect(x, y, w, h, color):
        for line in pixels[y:y+h]:
            line[x:x+w] = [color] * w

    rect(0, 0, width, height, shadow)
    rect(1, 1, 174, height-2, rim)
    rect(2, 2, 172, height-4, base)
    rect(4, 3, 168, 13, base)
    rect(6, 15, 164, 1, rim)
    for x in (3, 171):
        rect(x, 3, 2, 2, light)
        rect(x, height-5, 2, 2, light)
    for x in (150, 157, 164):
        size = 3 if x == 157 else 1
        for dy in range(-size, size + 1):
            r = size - abs(dy)
            rect(x-r, 9+dy, r*2+1, 1, light if dy <= 0 else edge)
    for row in range(rows):
        for col in range(9):
            x, y = 7 + col * 18, 17 + row * 18
            rect(x, y, 18, 18, edge)
            rect(x, y, 17, 17, shadow)
            rect(x+1, y+1, 16, 16, slot)
            rect(x+1, y+1, 1, 1, rim)
    raw = b"".join(b"\0" + b"".join(line) for line in pixels)
    assert len(raw) == height * (1 + width * 4)
    png = (b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", struct.pack(">IIBBBBB", width, height, 8, 6, 0, 0, 0))
           + chunk(b"IDAT", zlib.compress(raw, 9)) + chunk(b"IEND", b""))
    name = f"{theme}_{rows}"
    (images / f"{name}.png").write_bytes(png)
    config.extend([f"  {name}:", "    permission: 0", "    show_in_gui: false",
                   f"    path: font/{name}.png", f"    scale_ratio: {height}", "    y_position: 13"])


for rows in range(1, 7):
    panel("ocean", rows, ["152432", "41677c", "98eadb", "325366", "203443", "0b1421"])
    panel("amber", rows, ["30231f", "946c43", "ffda88", "72543a", "47342b", "1e1719"])
(root / "shop.yml").write_text("\n".join(config) + "\n", encoding="utf-8")
assert len(list(images.glob("*.png"))) == 12
