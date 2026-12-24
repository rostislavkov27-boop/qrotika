# Рисует скин Эйрона (64x64, обычная «широкая» модель). Запуск: python3 tools/make_skin.py
import random
from PIL import Image

img = Image.new("RGBA", (64, 64), (0, 0, 0, 0))
rnd = random.Random(7)

SKIN, SKIN_D, HAIR, HAIR_L = (214, 160, 122), (188, 134, 100), (128, 62, 30), (164, 88, 42)
COAT, COAT_D, SHIRT = (52, 92, 66), (38, 70, 50), (206, 194, 162)
LEATHER, LEATHER_D, GOLD = (112, 76, 44), (80, 52, 30), (214, 170, 72)
PANTS, PANTS_D, BOOT, BOOT_D = (66, 62, 78), (50, 47, 62), (74, 50, 34), (48, 32, 22)
EYE_W, EYE, MOUTH = (240, 240, 236), (54, 124, 150), (140, 78, 66)


def shade(c, k):
    n = rnd.randint(-5, 5)
    return tuple(max(0, min(255, int(v * k) + n)) for v in c) + (255,)


def box(u, v, w, h, d):
    """Грани куба в развёртке Minecraft: имя -> (x, y, ширина, высота)."""
    return {"top": (u + d, v, w, d), "bottom": (u + d + w, v, w, d), "right": (u, v + d, d, h),
            "front": (u + d, v + d, w, h), "left": (u + d + w, v + d, d, h), "back": (u + 2 * d + w, v + d, w, h)}


LIGHT = {"top": 1.08, "bottom": 0.72, "right": 0.88, "front": 1.0, "left": 0.88, "back": 0.92}


def paint(faces, fn):
    for name, (x, y, w, h) in faces.items():
        for j in range(h):
            for i in range(w):
                c = fn(name, i, j, w, h)
                if c is not None:
                    img.putpixel((x + i, y + j), shade(c, LIGHT[name] * (1.0 - 0.012 * j)))


# Голова и лицо
def head(f, i, j, w, h):
    if f == "top": return HAIR_L if (i + 2 * j) % 5 == 0 else HAIR
    if f == "bottom": return SKIN_D
    if f == "back": return HAIR if j < 7 else SKIN_D
    if f in ("left", "right"):
        back = i < 4 if f == "right" else i >= 4
        if j < 3 or (back and j < 6): return HAIR
        return SKIN_D if (i in (3, 4) and j in (4, 5)) else SKIN
    if j < 2 or (j == 2 and i in (0, 1, 6, 7)): return HAIR
    if j == 3 and i in (1, 2, 5, 6): return HAIR          # брови
    if j == 4 and i in (1, 6): return EYE_W
    if j == 4 and i in (2, 5): return EYE
    if j == 5 and i in (3, 4): return SKIN_D              # нос
    if j == 6 and 2 <= i <= 5: return MOUTH if i in (3, 4) else SKIN
    if j == 7 and i in (0, 7): return SKIN_D
    return SKIN


paint(box(0, 0, 8, 8, 8), head)


# Объёмная чёлка и волосы (второй слой головы)
def hair(f, i, j, w, h):
    tone = HAIR_L if (i * 3 + j) % 7 == 0 else HAIR
    if f == "top": return tone
    if f == "back": return tone if j < 6 or i % 3 == 0 else None
    if f == "front":
        if j == 0 or (j == 1 and i != 4) or (j == 2 and i in (0, 7, 5, 6)): return tone
        return None
    if f in ("left", "right"):
        back = i < 4 if f == "right" else i >= 4
        return tone if j < 2 or (back and j < 5) else None
    return None


paint(box(32, 0, 8, 8, 8), hair)


# Туловище: рубаха под расстёгнутой курткой, ремень с пряжкой
def torso(f, i, j, w, h):
    if f in ("top", "bottom"): return COAT_D
    if j >= 10: return GOLD if f == "front" and i in (3, 4) else LEATHER_D
    if f == "front":
        if i in (3, 4) and j < 9: return SKIN_D if j == 0 else SHIRT
        if i in (2, 5) and j < 9: return COAT_D
        if j == 6 and i in (0, 1, 6, 7): return COAT_D    # карманы
    return COAT


paint(box(16, 16, 8, 12, 4), torso)


# Куртка сверху: воротник и перевязь наискосок
def jacket(f, i, j, w, h):
    if f == "front":
        if i == 7 - (j * 7) // 10 and j < 10: return LEATHER
        if j == 0 and i in (0, 1, 2, 5, 6, 7): return COAT_D
    if f == "back":
        if i == (j * 7) // 10 and j < 10: return LEATHER
        if 2 <= i <= 5 and 3 <= j <= 8: return LEATHER_D if j in (3, 8) or i in (2, 5) else LEATHER  # сумка
    if f in ("left", "right") and j == 10: return LEATHER
    return None


paint(box(16, 32, 8, 12, 4), jacket)


def arm(f, i, j, w, h):
    if f == "top": return COAT
    if f == "bottom": return SKIN_D
    if j < 7: return COAT_D if j == 6 else COAT
    if j < 9: return LEATHER if j == 7 else LEATHER_D     # наручи
    return SKIN


def cuff(f, i, j, w, h):
    if f in ("top", "bottom"): return None
    if j == 0 or j == 6: return COAT_D
    if j == 8 and f == "front" and i == 1: return GOLD
    return None


for base, over in (((40, 16), (40, 32)), ((32, 48), (48, 48))):
    paint(box(*base, 4, 12, 4), arm)
    paint(box(*over, 4, 12, 4), cuff)


def leg(f, i, j, w, h):
    if f == "top": return PANTS
    if f == "bottom": return BOOT_D
    if j >= 8: return BOOT_D if j in (8, 11) else BOOT
    if f == "front" and j == 4 and i in (1, 2): return PANTS_D  # заплатка на колене
    return PANTS_D if i == 0 else PANTS


def boot_top(f, i, j, w, h):
    if f in ("top", "bottom"): return None
    if j == 8: return LEATHER
    if j == 9 and f == "front" and i in (1, 2): return GOLD
    return None


for base, over in (((0, 16), (0, 32)), ((16, 48), (0, 48))):
    paint(box(*base, 4, 12, 4), leg)
    paint(box(*over, 4, 12, 4), boot_top)

img.save("src/main/resources/assets/livingmind/textures/entity/aeron.png")

# Превью спереди и сзади для проверки глазами
view = Image.new("RGBA", (36, 34), (170, 190, 210, 255))


def put(src, x, y, w, h, dx, dy):
    part = img.crop((src, x, src + w, x + h)) if False else img.crop((src, y, src + w, y + h))
    view.alpha_composite(part, (dx, dy))


for bx, side in ((1, "front"), (19, "back")):
    def face(u, v, w, h, d, dx, dy):
        x, y, fw, fh = box(u, v, w, h, d)[side]
        put(x, 0, y, fw, fh, bx + dx, dy)
    mirror = side == "back"
    face(0, 0, 8, 8, 8, 4, 1); face(32, 0, 8, 8, 8, 4, 1)
    face(16, 16, 8, 12, 4, 4, 9); face(16, 32, 8, 12, 4, 4, 9)
    right_x, left_x = (12, 0) if mirror else (0, 12)
    face(40, 16, 4, 12, 4, right_x, 9); face(40, 32, 4, 12, 4, right_x, 9)
    face(32, 48, 4, 12, 4, left_x, 9); face(48, 48, 4, 12, 4, left_x, 9)
    right_x, left_x = (8, 4) if mirror else (4, 8)
    face(0, 16, 4, 12, 4, right_x, 21); face(0, 32, 4, 12, 4, right_x, 21)
    face(16, 48, 4, 12, 4, left_x, 21); face(0, 48, 4, 12, 4, left_x, 21)
view.resize((360, 340), Image.NEAREST).save("/tmp/skin_preview.png")
