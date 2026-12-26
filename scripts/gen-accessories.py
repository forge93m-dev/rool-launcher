# Makes the hand-built accessories as Blockbench models (server/data/models/*.bbmodel).
# Coordinates are Blockbench's: the origin is the neck, the head is x -4..4, y 0..8, z -4..4 and looks toward -z.
import base64, io, json, math, os, random, uuid, zlib
from PIL import Image

OUT = os.path.join(os.path.dirname(__file__), '..', 'server', 'data', 'models')
FACES = ['north', 'east', 'south', 'west', 'up', 'down']
SHADE = {'north': 1.0, 'east': 0.86, 'south': 0.9, 'west': 0.86, 'up': 1.1, 'down': 0.68}


def box(frm, size, paint, group=None, pivot=None, rot=None, unit=1):
    return {'from': frm, 'to': [frm[i] + size[i] for i in range(3)], 'paint': paint, 'group': group, 'pivot': pivot, 'rot': rot, 'unit': unit}


def flat(color, grain=10, mark=None):
    """One colour with a little pixel noise; mark(face, u, v, w, h) may return another colour for a pixel."""
    def paint(face, u, v, w, h, rnd):
        c = (mark and mark(face, u, v, w, h)) or color
        n = rnd.randint(-grain, grain)
        return tuple(max(0, min(255, int(c[i] * SHADE[face]) + n)) for i in range(3)) + (255,)
    return paint


def build(name, boxes):
    rnd = random.Random(zlib.crc32(name.encode()))
    size = 128
    img = Image.new('RGBA', (size, size), (0, 0, 0, 0))
    x = y = row = 0
    elements = []
    groups = {}  # path -> node
    outliner = []
    for n, b in enumerate(boxes):
        d = [(b['to'][i] - b['from'][i]) / b['unit'] for i in range(3)]  # picture pixels per face
        faces = {}
        for f in FACES:
            fw, fh = (d[0], d[1]) if f in ('north', 'south') else (d[2], d[1]) if f in ('east', 'west') else (d[0], d[2])
            w, h = max(1, int(round(fw))), max(1, int(round(fh)))
            if x + w > size:
                x, y, row = 0, y + row, 0
            assert y + h <= size, name + ': the picture is full'
            for v in range(h):
                for u in range(w):
                    img.putpixel((x + u, y + v), b['paint'](f, u, v, w, h, rnd))
            faces[f] = {'uv': [x, y, x + w, y + h], 'texture': 0}
            x += w
            row = max(row, h)
        uid = str(uuid.uuid5(uuid.NAMESPACE_URL, f'rool/{name}/{n}'))
        el = {'uuid': uid, 'name': 'c%d' % n, 'from': b['from'], 'to': b['to'], 'origin': b['pivot'] or [(b['from'][i] + b['to'][i]) / 2 for i in range(3)], 'faces': faces}
        if b['rot']:
            el['rotation'] = b['rot']
        elements.append(el)
        children = outliner
        path = ''
        for part in (b['group'].split('/') if b['group'] else []):
            path += '/' + part
            if path not in groups:
                groups[path] = {'name': part, 'uuid': str(uuid.uuid5(uuid.NAMESPACE_URL, name + path)), 'origin': [0, 0, 0], 'children': []}
                children.append(groups[path])
            children = groups[path]['children']
        children.append(uid)
    assert len(elements) <= 64, name
    png = io.BytesIO()
    img.save(png, 'PNG')
    model = {'meta': {'format_version': '4.10', 'model_format': 'free', 'box_uv': False}, 'name': name,
             'resolution': {'width': size, 'height': size}, 'elements': elements, 'outliner': outliner,
             'textures': [{'name': name + '.png', 'source': 'data:image/png;base64,' + base64.b64encode(png.getvalue()).decode()}]}
    with open(os.path.join(OUT, name + '.bbmodel'), 'w') as fh:
        json.dump(model, fh)


def mirror(make):
    return [make(-1), make(1)]


def side(s, x0, w):
    """A box's x for one side: x0..x0+w on the right of +x, mirrored for s = -1."""
    return x0 if s > 0 else -x0 - w


# ------------------------------------------------------------------ the cat lying on the head
# A kitten in the game's shapes: the same parts as the grown cat, with a body half the model's size and a head that is
# larger for it, as the game draws its young animals. Black and white.
K = 0.5  # body, legs, tail
H = 0.7  # head
FUR, WHITE_FUR, PINK = (30, 27, 38), (214, 214, 220), (214, 112, 128)


def catbox(frm, size, paint, group=None, pivot=None, unit=K):
    """frm in head units, size in the cat's own pixels."""
    return box(frm, [n * unit for n in size], paint, group, pivot, unit=unit)


def body_fur(face, u, v, w, h):
    if face == 'down' and 1 <= u <= w - 2:
        return WHITE_FUR
    if face == 'north' and v >= h - 3 and 1 <= u <= w - 2:
        return WHITE_FUR


def cat_face(face, u, v, w, h):
    if face == 'north':
        if v == 1 and u in (0, 4):
            return (96, 190, 60)
        if v == 1 and u in (1, 3):
            return (170, 226, 90)


def muzzle(face, u, v, w, h):
    if face == 'north':
        if v == 0 and u == 1:
            return PINK
        if v == 1:
            return (150, 66, 86) if u == 1 else WHITE_FUR


def front_paw(face, u, v, w, h):
    # the front two thirds of a front leg are white
    if face == 'north' or (face in ('up', 'down') and v < 3) or (face == 'east' and u >= w - 3) or (face == 'west' and u < 3):
        return WHITE_FUR


def hind_paw(face, u, v, w, h):
    if face == 'north' or (face in ('up', 'down') and v < 2) or (face == 'east' and u >= w - 2) or (face == 'west' and u < 2):
        return WHITE_FUR


cat = [
    # body: it breathes. Short enough to lie on the head without hanging off the back of it
    catbox([-1, 8.1, -2], [4, 6, 12], flat(FUR, 5, body_fur), 'breathe', [0, 8.1, 1]),
    # haunches folded up at both sides of the rump, the hind paws peeking out in front of them
    *mirror(lambda s: catbox([side(s, 0.7, 1), 8.0, 1.4], [2, 4.4, 5.6], flat(FUR, 5), 'haunch', [s * 1.2, 9.6, 3.0])),
    *mirror(lambda s: catbox([side(s, 0.9, 1), 7.9, 0.0], [2, 1.6, 3.2], flat(WHITE_FUR, 5), 'haunch', [s * 1.2, 9.6, 3.0])),
    # front paws stretched out ahead
    *mirror(lambda s: catbox([side(s, 0.1, 1), 7.9, -3.6], [2, 2, 7], flat(FUR, 5, front_paw), 'paw', [s * 0.6, 8.6, -0.7])),
    # head: it looks around
    catbox([-1.75, 9.3, -4.4], [5, 4, 5], flat(FUR, 5, cat_face), 'look', [0, 9.8, -1.8], H),
    catbox([-1.05, 9.3, -5.1], [3, 2, 2], flat(FUR, 4, muzzle), 'look', unit=H),
    # ears, each twitching now and then
    *mirror(lambda s: catbox([side(s, 0.7, 0.7), 12.1, -2.5], [1, 1, 2], flat(FUR, 5), 'look/ear', [s * 1.05, 12.1, -1.8], H)),
    # eyelids wait just inside the face and come forward for a blink
    *mirror(lambda s: box([side(s, 0.35, 1.4), 10.7, -4.35], [1.4, 0.7, 0.4], flat(FUR, 0), 'look/blink')),
    # the tail stands up behind, the way a pleased cat holds it, with a white tip; each piece follows the one below
    catbox([-0.3, 9.9, 3.8], [1.2, 1.2, 2.8], flat(FUR, 5), 'tail1', [0, 10.2, 3.9]),
    catbox([-0.3, 10.3, 4.6], [1.2, 3.8, 1.2], flat(FUR, 5), 'tail2', [0, 10.4, 4.9]),
    catbox([-0.3, 12.2, 4.6], [1.2, 3.4, 1.2], flat(FUR, 5), 'tail3', [0, 12.2, 4.9]),
    catbox([-0.3, 13.9, 4.6], [1.2, 2.6, 1.2], flat(WHITE_FUR, 5), 'tail4', [0, 13.9, 4.9]),
]

def enlarged(b, k):
    """The whole kitten a bit bigger, about the point on top of the head it lies on; its pixels grow with it."""
    def at(p):
        return [round(p[0] * k, 3), round(8 + (p[1] - 8) * k, 3), round(p[2] * k - 1.1, 3)]  # and forward, onto the head
    return dict(b, **{'from': at(b['from']), 'to': at(b['to']), 'pivot': b['pivot'] and at(b['pivot']), 'unit': b['unit'] * k})


cat = [enlarged(b, 1.35) for b in cat]
build('hat-cat', cat)

# ------------------------------------------------------------------ ten more
GOLD, RED, WHITE, BLACK = (240, 196, 56), (200, 44, 44), (236, 236, 240), (30, 30, 36)
PINK = (232, 144, 150)

# frog hat
FROG = (96, 182, 72)
build('hat-frog', [
    box([-4.5, 7.6, -4.5], [9, 2, 9], flat(FROG)),
    box([-3.5, 9.6, -3.5], [7, 1, 7], flat(FROG)),
    *mirror(lambda s: box([side(s, 1.2, 3), 10.2, -4], [3, 3, 3], flat(FROG, 8, lambda f, u, v, w, h: (BLACK if (u, v) == (1, 1) else WHITE) if f == 'north' else None))),
    *mirror(lambda s: box([side(s, 2.4, 1.6), 8.2, -4.7], [1.6, 1, 0.2], flat(PINK, 4))),
])

# devil horns with glowing tips
build('hat-horns', [
    *mirror(lambda s: box([side(s, 2.0, 2), 7.8, -3], [2, 2, 2], flat((120, 24, 30)))),
    *mirror(lambda s: box([side(s, 2.9, 1.6), 9.4, -2.8], [1.6, 2.2, 1.6], flat(RED), rot=[0, 0, -18 * s], pivot=[s * 3.4, 9.4, -2])),
    *mirror(lambda s: box([side(s, 3.9, 1), 11.3, -2.5], [1, 1.8, 1], flat((255, 120, 60)), 'glow', rot=[0, 0, -34 * s], pivot=[s * 3.9, 11.3, -2])),
])

# the "deal with it" glasses
build('hat-shades', [
    box([-4.6, 4.4, -4.8], [9.2, 1, 0.6], flat(BLACK, 3)),
    *mirror(lambda s: box([side(s, 0.6, 3.4), 2.4, -4.8], [3.4, 2, 0.5], flat(BLACK, 3, lambda f, u, v, w, h: WHITE if f == 'north' and (u, v) in ((0, 0), (1, 1)) else None))),
    *mirror(lambda s: box([side(s, 4.4, 0.4), 4.4, -4.6], [0.4, 0.8, 5], flat(BLACK, 3))),
])


def spots(face, u, v, w, h):
    if face != 'down' and ((u // 2 + v // 2 * 3) % 5 == 0):
        return WHITE


# mushroom cap
build('hat-mushroom', [
    box([-6, 7.4, -6], [12, 2, 12], flat(RED, 8, spots)),
    box([-5, 9.4, -5], [10, 2, 10], flat(RED, 8, spots)),
    box([-3, 11.4, -3], [6, 1.5, 6], flat(RED, 8, spots)),
])

# viking helmet
IRON = (150, 154, 166)
build('hat-viking', [
    box([-4.6, 5.8, -4.6], [9.2, 1.4, 9.2], flat((128, 96, 48))),
    box([-4.4, 7.2, -4.4], [8.8, 2, 8.8], flat(IRON)),
    box([-3.2, 9.2, -3.2], [6.4, 1.4, 6.4], flat(IRON)),
    box([-0.6, 3.6, -4.9], [1.2, 2.4, 0.4], flat(IRON)),
    *mirror(lambda s: box([side(s, 4.4, 2.6), 6.6, -1.2], [2.6, 2.2, 2.4], flat((226, 214, 180)))),
    *mirror(lambda s: box([side(s, 6.0, 1.8), 8.6, -0.9], [1.8, 2.4, 1.8], flat((236, 228, 202)))),
    *mirror(lambda s: box([side(s, 6.6, 1), 11.0, -0.5], [1, 1.8, 1], flat((246, 240, 220)))),
])

# cap with a propeller
build('hat-propeller', [
    box([-4.5, 7.2, -4.5], [9, 2, 9], flat(RED, 7, lambda f, u, v, w, h: (60, 110, 230) if (u // 3) % 2 else None)),
    box([-3, 9.2, -3], [6, 1.2, 6], flat(GOLD)),
    box([-3, 7.2, -6.5], [6, 0.6, 2], flat((60, 110, 230))),
    box([-0.4, 10.4, -0.4], [0.8, 1.6, 0.8], flat(IRON)),
    box([-5, 12.0, -0.8], [5, 0.5, 1.6], flat((90, 200, 90)), 'spin', [0, 12, 0]),
    box([0, 12.0, -0.8], [5, 0.5, 1.6], flat(GOLD), 'spin', [0, 12, 0]),
])

# flower crown
LEAF = (70, 140, 60)
petals = [(244, 130, 170), WHITE, (250, 214, 70), (150, 130, 240), (255, 150, 90)]
ring = [box([-4.5, 6.8, -4.5], [9, 1, 0.6], flat(LEAF)), box([-4.5, 6.8, 3.9], [9, 1, 0.6], flat(LEAF)),
        box([-4.5, 6.8, -3.9], [0.6, 1, 7.8], flat(LEAF)), box([3.9, 6.8, -3.9], [0.6, 1, 7.8], flat(LEAF))]
for i, (fx, fz) in enumerate([(-3.6, -4.9), (-1, -4.9), (1.6, -4.9), (3.4, -2), (3.4, 1.6), (1, 3.7), (-2.4, 3.7), (-4.8, 1), (-4.8, -2.4)]):
    ring.append(box([fx, 6.6, fz], [1.6, 1.6, 1.2], flat(petals[i % 5], 6, lambda f, u, v, w, h: GOLD if (u, v) == (1, 1) else None)))
build('hat-flowers', ring)

# backpack
BAG, FLAP = (64, 112, 180), (44, 80, 134)
build('back-backpack', [
    box([-3.5, -10.5, 2.2], [7, 8, 3.5], flat(BAG)),
    box([-3.7, -4.6, 2.1], [7.4, 2.4, 3.9], flat(FLAP)),
    box([-2.5, -9.8, 5.7], [5, 3.4, 1.2], flat(FLAP)),
    box([-0.6, -7.4, 6.9], [1.2, 0.8, 0.3], flat(GOLD)),
    *mirror(lambda s: box([side(s, 3.5, 1.4), -9.8, 2.6], [1.4, 4, 2.6], flat(FLAP))),
    *mirror(lambda s: box([side(s, 1.6, 1.2), -2.4, -2.4], [1.2, 0.6, 4.8], flat(FLAP))),
    box([-3, -2.2, 2.4], [6, 1.8, 2.4], flat((180, 70, 60), 8, lambda f, u, v, w, h: WHITE if u % 3 == 0 else None)),
])

# two crossed katanas
katana = []
for s in (-1, 1):
    turn = [0, 0, 42 * s]
    mid = [0, -6, 2.8 + (s > 0) * 0.9]
    z = mid[2] - 0.4
    katana += [
        box([-0.7, -15, z], [1.4, 15, 0.8], flat((40, 26, 34), 5, lambda f, u, v, w, h: GOLD if v % 7 == 3 else None), rot=turn, pivot=mid),
        box([-1.6, 0, z - 0.3], [3.2, 0.7, 1.4], flat(GOLD), rot=turn, pivot=mid),
        box([-0.6, 0.7, z], [1.2, 4.6, 0.8], flat(BLACK, 4, lambda f, u, v, w, h: RED if (u + v) % 2 else None), rot=turn, pivot=mid),
    ]
build('back-katanas', katana)


def knit(face, u, v, w, h):
    if (u + v // 1) % 3 == 0:
        return (150, 30, 40)


# scarf: round the neck, with two ends that stay with the body
build('extra-scarf', [
    box([-4.4, -1.6, -2.8], [8.8, 2, 1], flat(RED, 7, knit), 'body'),
    box([-4.4, -1.6, 1.8], [8.8, 2, 1], flat(RED, 7, knit), 'body'),
    box([-4.4, -1.6, -1.8], [1, 2, 3.6], flat(RED, 7, knit), 'body'),
    box([3.4, -1.6, -1.8], [1, 2, 3.6], flat(RED, 7, knit), 'body'),
    box([1, -7.6, -3.2], [2.4, 6, 0.6], flat(RED, 7, knit), 'body'),
    box([1, -8.8, -3.2], [2.4, 1.2, 0.6], flat(WHITE, 6), 'body'),
    box([-2.6, -6, 2.4], [2.4, 4.4, 0.6], flat(RED, 7, knit), 'body'),
])

# ------------------------------------------------------------------ pets and magic for the Extra slot
# The top of the left shoulder is y = 0, x = 4..8; the head stands beside it (x -4..4, y 0..8).
# They are built from many small shapes with fine pictures (a picture pixel is a third of a model pixel or less).
EYE = (20, 18, 26)


def soft(color, mark=None, grain=7):
    """A rounded-looking surface: lighter towards the top, darker edges, small patches instead of single-pixel noise.
    mark(face, u, v, w, h) may give another colour for a pixel, or (0, 0, 0, 0) to leave a hole."""
    def paint(face, u, v, w, h, rnd):
        c = mark(face, u, v, w, h) if mark else None
        if c is not None and len(c) == 4:
            return c
        k = SHADE[face]
        if face not in ('up', 'down') and h > 2:
            k *= 1.1 - 0.24 * v / (h - 1)
        if (w > 3 and u in (0, w - 1)) or (h > 3 and v == h - 1):
            k *= 0.88
        n = ((u // 2 * 7 + v // 2 * 13 + SHADE_STEP[face]) % 5 - 2) * grain // 2
        return tuple(max(0, min(255, int((c or color)[i] * k) + n)) for i in range(3)) + (255,)
    return paint


def sized(b, k, about):
    at = lambda p: [round(about[i] + (p[i] - about[i]) * k, 3) for i in range(3)]
    return dict(b, **{'from': at(b['from']), 'to': at(b['to']), 'pivot': b['pivot'] and at(b['pivot']), 'unit': b['unit'] * k})


def shifted(b, dx):
    move = lambda p: [round(p[0] + dx, 3), p[1], p[2]]
    return dict(b, **{'from': move(b['from']), 'to': move(b['to']), 'pivot': b['pivot'] and move(b['pivot'])})


SHADE_STEP = {f: i * 3 for i, f in enumerate(FACES)}
CLEAR = (0, 0, 0, 0)


def cube(x, y, z, w, h, d, paint, group=None, pivot=None, rot=None, unit=0.34):
    return box([x, y, z], [w, h, d], paint, group, pivot, rot, unit)


def solid(rgb):
    return lambda f, u, v, w, h, rnd: rgb + (255,)


# ---------------- the game's parrot and slime, drawn with its chunky pixels (half a model pixel each) and made cuter


def block(color, mark=None, grain=9):
    """The game's look: flat colour broken into single pixels of slightly different shades."""
    def paint(face, u, v, w, h, rnd):
        c = mark(face, u, v, w, h) if mark else None
        k = {'up': 1.08, 'down': 0.74}.get(face, SHADE[face])
        n = rnd.choice((-grain, 0, 0, grain))
        return tuple(max(0, min(255, int((c or color)[i] * k) + n)) for i in range(3)) + (255,)
    return paint


WHITE_P = (255, 255, 255)
RED_P, RED_D, YEL_P, BLUE_P, BLUE_D, FACE, BEAK_L, BEAK_D, FOOT = (
    (218, 38, 34), (170, 24, 30), (252, 204, 40), (38, 116, 224), (28, 72, 176), (240, 236, 224), (206, 198, 176), (62, 54, 56), (132, 126, 124))


def pix(x, y, z, w, h, d, paint, group=None, pivot=None, rot=None):
    return box([x, y, z], [w, h, d], paint, group, pivot, rot, 0.5)


# ---------------- parrot: a scarlet macaw
R, R_DARK, Y, B, B_DARK, CREAM, HORN = (214, 36, 40), (160, 22, 36), (250, 198, 36), (32, 108, 214), (26, 66, 160), (238, 232, 212), (48, 42, 44)


def feathers(color, edge):
    """Smooth plumage."""
    return soft(color, None, 4)


parrot = [
    cube(4.7, 1.2, -1.1, 2.8, 3.4, 2.4, feathers(R, R_DARK), 'pbody', [6.1, 1.2, 0]),
    cube(5.0, 1.5, -1.18, 2.2, 2.3, 0.08, soft(R, None, 4), 'pbody'),
    cube(5.0, 0.8, -0.8, 2.2, 0.4, 1.9, soft(R_DARK), 'pbody'),
    # head, crest, white face patches with the eyes, and the curved beak
    cube(4.8, 4.6, -1.6, 2.6, 2.4, 2.4, soft(R), 'phead', [6.1, 4.6, -0.2]),
    cube(5.85, 7.2, -0.6, 0.5, 1.8, 0.5, soft(R), 'pcrest', [6.1, 7.2, -0.35], [28, 0, 0]),
    cube(5.35, 7.1, -0.2, 0.45, 1.4, 0.45, soft(Y), 'pcrest', [5.6, 7.1, 0], [45, 0, -14]),
    cube(6.4, 7.1, -0.2, 0.45, 1.4, 0.45, soft(Y), 'pcrest', [6.6, 7.1, 0], [45, 0, 14]),
    *[cube(x, 4.9, -1.5, 0.12, 1.7, 1.4, soft(CREAM, lambda f, u, v, w, h: R_DARK if (u + v * 2) % 7 == 0 else None, 3), 'phead', unit=0.28) for x in (4.69, 7.39)],
    *[cube(x, 5.55, -1.25, 0.1, 0.65, 0.65, solid(EYE), 'phead') for x in (4.6, 7.5)],
    *[cube(x, 5.92, -1.15, 0.06, 0.22, 0.22, solid((255, 255, 255)), 'phead') for x in (4.55, 7.59)],
    cube(5.6, 5.25, -2.4, 1.0, 1.05, 0.85, soft(CREAM, None, 4), 'phead'),
    cube(5.75, 4.7, -2.65, 0.7, 0.95, 0.5, soft(HORN, None, 4), 'phead'),
    cube(5.7, 4.65, -1.95, 0.8, 0.6, 0.4, soft((70, 60, 60), None, 4), 'pjaw', [6.1, 5.2, -1.6]),
    # eyelids, unseen until they close
    cube(4.55, 5.45, -1.32, 0.08, 0.8, 0.8, soft(CREAM, None, 3), 'plidm', [4.6, 6.25, -0.9]),
    cube(7.57, 5.45, -1.32, 0.08, 0.8, 0.8, soft(CREAM, None, 3), 'plidp', [7.6, 6.25, -0.9]),
]
for s_, x0, word in ((1, 7.45, 'pwingp'), (-1, 4.53, 'pwingm')):
    hinge = [7.5 if s_ > 0 else 4.7, 4.3, 0]
    parrot += [
        cube(x0, 2.9, -0.9, 0.22, 1.5, 2.0, feathers(R, R_DARK), word, hinge),
        cube(x0 + 0.02 * s_, 1.9, -0.7, 0.22, 1.1, 2.0, feathers(Y, (60, 150, 70)), word),
        cube(x0 + 0.01 * s_, 0.6, -0.4, 0.2, 1.4, 2.0, feathers(B, B_DARK), word),
        cube(x0, 0.2, 0.9, 0.18, 0.9, 1.7, soft(B_DARK), word),
    ]
parrot += [
    cube(5.7, -3.6, 1.55, 0.8, 5.2, 0.45, feathers(R, R_DARK), 'ptail1', [6.1, 1.4, 1.7], [-9, 0, 0]),
    cube(5.05, -2.4, 1.4, 0.7, 3.8, 0.4, soft(B), 'ptail1', [5.5, 1.4, 1.6], [-6, 0, -9]),
    cube(6.45, -2.4, 1.4, 0.7, 3.8, 0.4, soft(B), 'ptail1', [6.7, 1.4, 1.6], [-6, 0, 9]),
    *[cube(x, 0, -1.7, 0.35, 0.45, 1.3, soft((120, 108, 104), None, 4), leg, [x, 0.9, -0.4]) for x, leg in ((4.9, 'plegm'), (5.45, 'plegm'), (6.45, 'plegp'), (7.0, 'plegp'))],
    *[cube(x, 0.35, -0.8, 0.55, 0.7, 0.55, soft((96, 86, 84), None, 4), leg) for x, leg in ((5.2, 'plegm'), (6.45, 'plegp'))],
]
# smaller all round, about the spot on the shoulder it stands on; its pixels shrink with it
parrot = [shifted(sized(b, 0.68, [6.1, 0, 0]), 0.5) for b in parrot]
build('extra-parrot', parrot)


# the game's slime: a green cube with a darker one showing through, square eyes and a small mouth
SL, SL_RIM, SL_CORE, INK = (112, 190, 98), (132, 210, 112), (76, 150, 70), (28, 62, 30)


def jelly(face, u, v, w, h):
    if u in (0, w - 1) or v in (0, h - 1):
        return SL_RIM
    if face != 'down' and 2 <= u <= w - 3 and 2 <= v <= h - 3:
        return SL_CORE


slime = [
    pix(3.95, 0.0, -2.25, 4.5, 4.5, 4.5, block(SL, jelly, 8), 'hop', [6.2, 0, 0]),
    *[pix(x, 1.7, -2.37, 1.2, 1.35, 0.12, solid(INK), 'hop') for x in (4.45, 6.75)],
    *[pix(x, 2.5, -2.43, 0.5, 0.5, 0.06, solid(WHITE_P), 'hop') for x in (4.5, 7.4)],
    *[pix(x, 1.8, -2.43, 0.3, 0.3, 0.06, solid(WHITE_P), 'hop') for x in (5.25, 7.0)],
    pix(5.9, 0.85, -2.35, 0.6, 0.5, 0.1, solid(INK), 'hop'),
    *[pix(x, 1.0, -2.33, 0.8, 0.45, 0.08, solid((244, 134, 146)), 'hop') for x in (4.15, 7.45)],
]
build('extra-slime', slime)

# ---------------- owl
def feathers(color, edge):
    """Rows of rounded feather tips."""
    return soft(color, lambda f, u, v, w, h: edge if f != 'up' and v % 3 == 2 and (u + v // 3) % 2 == 0 else None)


OW, OW_DARK, OW_MID, OW_LIGHT, GOLDEN, BEAK = (134, 90, 56), (86, 56, 36), (170, 122, 76), (236, 214, 172), (255, 186, 32), (238, 164, 40)


def barred(face, u, v, w, h):
    if face != 'down' and v % 3 == 1 and (u + v) % 3 != 0:
        return OW_DARK


def chest(face, u, v, w, h):
    if v % 3 == 1 and (u + (v // 3) * 2) % 4 in (0, 1):
        return OW_MID
    if v % 3 == 2 and (u + (v // 3) * 2) % 4 == 1:
        return OW_MID


owl = [
    cube(4.3, 1.1, -1.6, 3.8, 3.5, 3.2, soft(OW, barred), 'obody', [6.2, 1.1, 0]),
    cube(4.75, 1.2, -1.95, 2.9, 3.2, 0.35, soft(OW_LIGHT, chest, 5), 'obody'),
    cube(4.7, 0.6, -1.2, 3.0, 0.5, 2.5, soft(OW_DARK), 'obody'),
    cube(3.95, 4.5, -1.9, 4.5, 3.5, 3.7, soft(OW, barred), 'ohead', [6.2, 4.5, 0]),
    cube(4.35, 8.0, -1.6, 3.7, 0.4, 3.1, soft(OW_MID), 'ohead'),
    # the pale face: two discs, the eyes in them, brows and the beak
    *[cube(x, 4.8, -2.06, 2.0, 2.6, 0.16, soft(OW_LIGHT, lambda f, u, v, w, h: OW_MID if u in (0, w - 1) or v in (0, h - 1) else None, 3), 'ohead', unit=0.28) for x in (4.1, 6.3)],
    *[cube(x, 5.55, -2.14, 1.4, 1.4, 0.08, solid(GOLDEN), 'ohead') for x in (4.45, 6.55)],
    *[cube(x, 5.85, -2.2, 0.8, 0.85, 0.06, solid(EYE), 'ohead') for x in (4.85, 6.75)],
    *[cube(x, 6.35, -2.24, 0.3, 0.3, 0.04, solid((255, 255, 255)), 'ohead') for x in (4.95, 6.85)],
    *[box([x, 5.5, -2.3], [1.5, 1.5, 0.2], soft(OW_MID), lid, [x, 7.0, -2.2], unit=0.34) for x, lid in ((4.4, 'olidm'), (6.5, 'olidp'))],
    cube(3.95, 7.15, -2.3, 2.3, 0.55, 0.6, soft(OW_DARK), 'ohead', [5.1, 7.4, -2], [0, 0, -16]),
    cube(6.15, 7.15, -2.3, 2.3, 0.55, 0.6, soft(OW_DARK), 'ohead', [7.3, 7.4, -2], [0, 0, 16]),
    cube(5.85, 5.25, -2.45, 0.7, 0.75, 0.45, soft(BEAK, None, 4), 'ohead'),
    cube(6.0, 4.75, -2.35, 0.4, 0.5, 0.3, soft((196, 122, 28), None, 4), 'ohead'),
    # ear tufts
    cube(4.0, 7.9, -1.3, 1.1, 1.0, 0.8, soft(OW_DARK), 'otuftm', [4.5, 7.9, -1], [0, 0, 22]),
    cube(3.7, 8.7, -1.2, 0.55, 0.9, 0.55, soft(OW), 'otuftm', [4.0, 8.7, -1], [0, 0, 32]),
    cube(7.3, 7.9, -1.3, 1.1, 1.0, 0.8, soft(OW_DARK), 'otuftp', [7.9, 7.9, -1], [0, 0, -22]),
    cube(8.15, 8.7, -1.2, 0.55, 0.9, 0.55, soft(OW), 'otuftp', [8.4, 8.7, -1], [0, 0, -32]),
]
for s_, x0, word in ((1, 8.1, 'owingp'), (-1, 3.75, 'owingm')):
    hinge = [8.15 if s_ > 0 else 4.3, 4.4, 0]
    owl += [
        cube(x0, 2.6, -1.3, 0.55, 1.9, 2.7, soft(OW_DARK, lambda f, u, v, w, h: OW_LIGHT if v == h - 2 and u % 3 == 1 else None), word, hinge),
        cube(x0 + 0.06 * s_, 1.3, -0.8, 0.45, 1.4, 2.5, feathers(OW, OW_DARK), word),
        cube(x0, 0.4, -0.1, 0.35, 1.0, 1.9, soft(OW_DARK), word),
    ]
owl += [
    cube(5.3, 0.1, 1.55, 1.8, 1.6, 0.5, feathers(OW, OW_DARK), 'obody', [6.2, 1.6, 1.7], [-20, 0, 0]),
    *[cube(x, 0, -2.0, 0.4, 0.45, 1.3, soft(BEAK, None, 4), 'olegs') for x in (4.7, 5.3, 6.7, 7.3)],
    *[cube(x, 0.4, -1.1, 0.9, 0.6, 0.6, soft(OW_LIGHT, None, 4), 'olegs') for x in (4.85, 6.75)],
]
# smaller and a little further out, so a flapping wing or a turning head stays clear of the player's head
owl = [shifted(sized(b, 0.62, [6.2, 0, 0]), 0.7) for b in owl]
build('extra-owl', owl)


# ---------------- baby dragon: modelled round x = 0 and then moved to the shoulder
DG, DG_DARK, DG_LIGHT, PLATE, WING, WING_DARK, BONE_C, TONGUE = (
    (46, 158, 104), (24, 104, 78), (92, 204, 130), (244, 222, 160), (232, 92, 62), (176, 48, 56), (250, 236, 200), (196, 56, 74))
FIRE_Y, FIRE_O, FIRE_R, SMOKE = (255, 236, 130), (255, 158, 40), (236, 82, 30), (120, 124, 132)


def scales(face, u, v, w, h):
    """Darker down the back, here and there a lighter scale."""
    if face == 'up' and abs(u - (w - 1) / 2) < 1.1:
        return DG_DARK
    if face != 'down' and (u * 3 + v * 5) % 11 == 0:
        return DG_LIGHT


def plates(face, u, v, w, h):
    if face == 'north' and v % 3 == 2:
        return (214, 178, 112)


def dragon_eye(side):
    def mark(face, u, v, w, h):
        inner = u if side < 0 else w - 1 - u  # counted from the outer corner
        if v == 0:
            return DG_DARK
        if inner in (1, 2) and v < h - 1:
            return (255, 255, 255) if (v == 1 and u == (1 if side < 0 else w - 3)) else (30, 18, 30)
        return (255, 206, 58) if v < h - 1 else (236, 142, 34)
    return lambda f, u, v, w, h, rnd: mark(f, u, v, w, h) + (255,)


def membrane(outer):
    """Skin between the fingers: a scalloped lower edge, darker lines where the fingers run."""
    def mark(face, u, v, w, h):
        if face not in ('north', 'south'):
            return CLEAR if face != 'up' else None
        along = u / max(1, w - 1)
        if outer is not None and ((face == 'north') == (outer > 0)):
            along = 1 - along
        # along: 0 at the body side, 1 at the tip side
        reach = (0.98 - 0.12 * along) if outer is None else (0.9 - 0.62 * along)
        reach -= 0.2 * math.sin(math.pi * ((along * 2) % 1))
        if v / (h - 1) > reach:
            return CLEAR
        if (along * 2) % 1 < 0.13:
            return WING_DARK
        return tuple(int(WING[i] + (255 - WING[i]) * 0.22 * v / h) for i in range(3))
    return soft(WING, mark, 3)


def fin(face, u, v, w, h):
    if face in ('north', 'south') and (v == 0 and u in (0, w - 1) or v == h - 1 and u % 2 == 1):
        return CLEAR


def dc(x, y, z, w, h, d, paint, group, pivot=None, rot=None, unit=0.25):
    return cube(x, y, z, w, h, d, paint, group, pivot, rot, unit)


HEAD_AT, EYE_TOP = [0, 2.9, -0.4], 4.78
dragon = [
    dc(-1.05, 0.75, -1.0, 2.1, 2.0, 2.3, soft(DG, scales), 'dbody', [0, 0, 0.3]),
    dc(-1.25, 0.4, 0.4, 2.5, 1.75, 1.6, soft(DG, scales), 'dbody'),
    dc(-0.75, 0.55, -1.12, 1.5, 2.3, 0.2, soft(PLATE, plates, 4), 'dbody'),
    dc(-0.65, 2.3, -1.0, 1.3, 1.0, 1.2, soft(DG, scales), 'dbody'),
    dc(-0.15, 2.55, 0.1, 0.3, 0.75, 0.75, soft(WING), 'dbody', [0, 2.8, 0.45], [45, 0, 0]),
    dc(-0.15, 1.9, 1.1, 0.3, 0.7, 0.7, soft(WING), 'dbody', [0, 2.1, 1.45], [45, 0, 0]),
    # head: a round skull, a short snout, big eyes
    dc(-1.5, 2.9, -2.1, 3.0, 2.2, 2.4, soft(DG, scales), 'dhead', HEAD_AT),
    dc(-1.15, 5.05, -1.75, 2.3, 0.25, 1.8, soft(DG, scales), 'dhead'),
    dc(-0.95, 3.0, -3.05, 1.9, 1.0, 1.0, soft(DG_LIGHT), 'dhead'),
    *[dc(x, 3.72, -3.1, 0.3, 0.2, 0.1, solid(DG_DARK), 'dhead') for x in (-0.65, 0.35)],
    *[dc(x, 3.55, -2.18, 0.95, 1.2, 0.1, dragon_eye(s), 'dhead', unit=0.24) for x, s in ((-1.45, -1), (0.5, 1))],
    dc(-1.6, 4.65, -2.35, 1.2, 0.32, 0.5, soft(DG_DARK), 'dhead', [-1.0, 4.8, -2.1], [0, 0, -9]),
    dc(0.4, 4.65, -2.35, 1.2, 0.32, 0.5, soft(DG_DARK), 'dhead', [1.0, 4.8, -2.1], [0, 0, 9]),
    *[dc(x, 4.85, -0.7, 0.5, 0.5, 1.25, soft(BONE_C), 'dhead', [x + 0.25, 5.0, -0.6], [-38, 0, 0]) for x in (-1.15, 0.65)],
    *[dc(x + 0.08, 5.55, 0.2, 0.34, 0.34, 0.95, soft((222, 192, 140)), 'dhead', [x + 0.25, 5.7, 0.25], [-14, 0, 0]) for x in (-1.15, 0.65)],
    dc(-0.15, 5.0, -1.2, 0.3, 0.75, 0.75, soft(WING), 'dhead', [0, 5.3, -0.85], [45, 0, 0]),
    dc(1.4, 3.6, -0.5, 1.3, 1.3, 0.12, soft(WING, fin), 'dearp', [1.4, 4.2, -0.45], [0, -58, 14]),
    dc(-2.7, 3.6, -0.5, 1.3, 1.3, 0.12, soft(WING, fin), 'dearm', [-1.4, 4.2, -0.45], [0, 58, -14]),
    *[dc(x, 2.72, -2.95, 0.2, 0.32, 0.2, solid((255, 255, 250)), 'dhead') for x in (-0.8, 0.6)],
    dc(-0.8, 2.55, -2.9, 1.6, 0.42, 1.7, soft(DG_LIGHT, lambda f, u, v, w, h: TONGUE if f == 'up' else None), 'djaw', [0, 2.95, -1.4]),
    dc(-1.5, 3.5, -2.24, 1.05, EYE_TOP - 3.5, 0.1, soft(DG), 'dlidm', [-1.0, EYE_TOP, -2.2]),
    dc(0.45, 3.5, -2.24, 1.05, EYE_TOP - 3.5, 0.1, soft(DG), 'dlidp', [1.0, EYE_TOP, -2.2]),
]
for s_, w_ in ((1, 'p'), (-1, 'm')):
    at = lambda x, w: x if s_ > 0 else -x - w  # the same thing on either side
    wing_, tip_ = [s_ * 1.0, 2.5, 0.62], [s_ * 3.3, 2.5, 0.62]
    dragon += [
        dc(at(1.0, 2.35), 2.35, 0.5, 2.35, 0.3, 0.3, soft(DG_DARK), 'dwing' + w_, wing_),
        dc(at(1.0, 2.3), 0.55, 0.62, 2.3, 1.85, 0.06, membrane(None), 'dwing' + w_, unit=0.2),
        dc(at(3.3, 2.4), 2.38, 0.53, 2.4, 0.24, 0.24, soft(DG_DARK), 'dtip' + w_, tip_),
        dc(at(3.3, 2.3), 0.55, 0.62, 2.3, 1.85, 0.06, membrane(s_), 'dtip' + w_, unit=0.2),
        dc(at(3.18, 0.24), 2.6, 0.5, 0.24, 0.5, 0.24, soft(BONE_C), 'dtip' + w_),
        dc(at(0.95, 0.6), 0.25, 0.25, 0.6, 1.3, 1.5, soft(DG, scales), 'dhind', [0, 0.6, 1.0]),
        dc(at(0.8, 0.8), 0, -0.55, 0.8, 0.38, 1.3, soft(DG_LIGHT, lambda f, u, v, w, h: BONE_C if f == 'north' and u % 2 == 0 else None), 'dhind'),
        dc(at(0.3, 0.6), 0, -1.45, 0.6, 1.25, 0.65, soft(DG, lambda f, u, v, w, h: BONE_C if f == 'north' and v == h - 1 and u % 2 == 0 else None), 'dfront', [0, 1.1, -1.1]),
    ]
dragon += [
    dc(-0.65, 0.5, 1.9, 1.3, 1.1, 1.25, soft(DG, scales), 'dtail1', [0, 1.0, 1.9]),
    dc(-0.15, 1.35, 2.2, 0.3, 0.55, 0.55, soft(WING), 'dtail1', [0, 1.6, 2.5], [45, 0, 0]),
    dc(-0.5, 0.58, 3.05, 1.0, 0.85, 1.2, soft(DG, scales), 'dtail2', [0, 1.0, 3.1]),
    dc(-0.35, 0.68, 4.15, 0.7, 0.6, 1.15, soft(DG, scales), 'dtail3', [0, 1.0, 4.2]),
    dc(-0.2, 0.75, 5.2, 0.4, 0.45, 0.5, soft(DG_DARK), 'dtail4', [0, 1.0, 5.2]),
    dc(-0.6, 0.82, 5.55, 1.2, 0.3, 1.2, soft(WING), 'dtail4', [0, 1.0, 6.15], [0, 45, 0]),
]
for n, (half, colour, top) in enumerate([(0.55, FIRE_Y, FIRE_Y), (0.65, FIRE_O, FIRE_Y), (0.75, FIRE_R, FIRE_O)] * 2):
    dragon.append(dc(-half, 3.05 - half, -3.1 - half, half * 2, half * 2, half * 2,
                     lambda f, u, v, w, h, rnd, c=colour, t=top: (t if f == 'up' or (u + v) % 4 == 0 else c) + (255,), 'dfire%d' % (n + 1), [0, 3.05, -3.1], unit=0.32))
dragon.append(dc(-0.35, 3.6, -3.4, 0.7, 0.7, 0.7, soft(SMOKE), 'dsmoke', [0, 3.95, -3.05]))
dragon = [shifted(b, 6.4) for b in dragon]
build('extra-babydragon', dragon)


def around(centre_radius, angle, y, parts):
    """Boxes of something circling the player: parts are (dx, dy, dz, size, paint, group, unit), placed as seen facing -x
    at the back (+z) of the circle and then turned by angle round the upright axis."""
    out = []
    a = math.radians(angle)
    for dx, dy, dz, size, paint, group, unit in parts:
        x, z = dx, centre_radius + dz
        cx, cz = x * math.cos(a) + z * math.sin(a), -x * math.sin(a) + z * math.cos(a)
        cy = y + dy
        frm = [round(cx - size[0] / 2, 3), round(cy - size[1] / 2, 3), round(cz - size[2] / 2, 3)]
        out.append(box(frm, size, paint, group, [round(cx, 3), round(cy, 3), round(cz, 3)], [0, angle, 0], unit))
    return out


# ---------------- bees
BEE, STRIPE, FUZZ, WING = (250, 196, 44), (70, 46, 28), (255, 232, 140), (226, 238, 252)


def bee_skin(face, u, v, w, h):
    if face == 'west':  # the face
        if v in (2, 3, 4) and u in (1, 2, w - 3, w - 2):
            return (255, 255, 255, 255) if v == 2 and u in (1, w - 3) else (24, 22, 40, 255)
        if v == h - 2 and w // 2 - 1 <= u <= w // 2:
            return (150, 80, 40)
        return FUZZ if v == 0 else None
    if face in ('north', 'south', 'up', 'down') and (u * 7 // w) in (2, 4, 6):
        return STRIPE


def wing_skin(face, u, v, w, h):
    if face not in ('up', 'down'):
        return CLEAR
    if (u in (0, w - 1) and v in (0, h - 1)):
        return CLEAR
    return (150, 178, 214) if (u + v) % 3 == 0 or u in (0, w - 1) or v in (0, h - 1) else None


bees = []
for angle, y, word in [(0, 4, 'bob'), (120, -5, 'bob2'), (240, 9, 'bob')]:
    group = word + '_spin'
    bees += around(9.5, angle, y, [
        (0, 0, 0, [3.6, 2.8, 2.8], soft(BEE, bee_skin, 6), group, 0.34),
        (0.2, 1.45, 1.3, [1.8, 0.06, 2.0], soft(WING, wing_skin, 2), group + '_buzz', 0.28),
        (0.2, 1.45, -1.3, [1.8, 0.06, 2.0], soft(WING, wing_skin, 2), group + '_buzz', 0.28),
        (-1.9, 1.5, 0.7, [0.25, 0.9, 0.25], solid(STRIPE), group, 0.25),
        (-1.9, 1.5, -0.7, [0.25, 0.9, 0.25], solid(STRIPE), group, 0.25),
        (-2.15, 2.0, 0.7, [0.45, 0.35, 0.35], solid(STRIPE), group, 0.25),
        (-2.15, 2.0, -0.7, [0.45, 0.35, 0.35], solid(STRIPE), group, 0.25),
        (2.1, -0.3, 0, [0.7, 0.35, 0.35], solid((60, 56, 64)), group, 0.25),
        (-0.8, -1.65, 0.7, [0.35, 0.55, 0.35], solid(STRIPE), group, 0.25),
        (0.2, -1.65, -0.7, [0.35, 0.55, 0.35], solid(STRIPE), group, 0.25),
        (1.0, -1.65, 0.7, [0.35, 0.55, 0.35], solid(STRIPE), group, 0.25),
    ])
build('extra-bees', bees)


# ---------------- crystals: cut stones with stepped points, each with a little splinter beside it
def facet(color):
    light = tuple(min(255, c + 90) for c in color)
    mid = tuple(min(255, c + 35) for c in color)
    dark = tuple(int(c * 0.72) for c in color)

    def paint(face, u, v, w, h, rnd):
        d = u + v
        c = light if d in (2, 3) or u == 0 else mid if d < (w + h) // 2 else dark if d > (w + h) * 2 // 3 else color
        return c + (255,)
    return paint


crystals = []
for i, (angle, color) in enumerate([(0, (78, 200, 232)), (90, (168, 96, 236)), (180, (78, 200, 232)), (270, (168, 96, 236))]):
    group = ('bob' if i % 2 == 0 else 'bob2') + '_spin_glow'
    crystals += around(10, angle, -3 if i % 2 == 0 else 2, [
        (0, 0, 0, [1.9, 2.8, 1.9], facet(color), group, 0.3),
        (0, 1.75, 0, [1.35, 0.7, 1.35], facet(color), group, 0.3),
        (0, 2.45, 0, [0.8, 0.7, 0.8], facet(color), group, 0.3),
        (0, 3.0, 0, [0.35, 0.45, 0.35], facet(color), group, 0.3),
        (0, -1.75, 0, [1.35, 0.7, 1.35], facet(color), group, 0.3),
        (0, -2.45, 0, [0.8, 0.7, 0.8], facet(color), group, 0.3),
        (1.6, -1.2, 0.3, [0.7, 1.2, 0.7], facet(color), group, 0.3),
        (1.6, -0.45, 0.3, [0.35, 0.35, 0.35], facet(color), group, 0.3),
        (-1.5, 1.4, -0.4, [0.5, 0.8, 0.5], facet(color), group, 0.3),
    ])
build('extra-crystals', crystals)

# ---------------- a sleepy little rain cloud
CL, CL_TOP, CL_LOW, DROP = (214, 222, 236), (244, 248, 255), (166, 178, 204), (84, 156, 244)
puff = lambda color: soft(color, lambda f, u, v, w, h: CL_LOW if f not in ('up', 'down') and v == h - 1 else None, 4)
cloud = [cube(*a, paint=puff(c), group='bob', unit=0.45) for a, c in [
    ((4.6, 11.0, -2.0, 5.8, 2.4, 4.0), CL),
    ((3.4, 11.3, -1.4, 1.2, 1.7, 2.8), CL),
    ((10.4, 11.3, -1.5, 1.3, 1.6, 3.0), CL),
    ((5.0, 13.4, -1.6, 2.8, 1.5, 3.2), CL_TOP),
    ((7.8, 13.4, -1.3, 2.0, 0.9, 2.6), CL_TOP),
    ((5.6, 14.9, -1.0, 1.6, 0.6, 2.0), CL_TOP),
    ((5.0, 10.6, -1.5, 5.0, 0.4, 3.0), CL_LOW),
]]
# closed happy eyes, rosy cheeks
for x in (5.7, 8.2):
    cloud += [cube(x, 12.35, -2.1, 0.9, 0.3, 0.1, solid(INK if False else (60, 70, 104)), 'bob'),
              cube(x - 0.25, 12.05, -2.1, 0.3, 0.3, 0.1, solid((60, 70, 104)), 'bob'),
              cube(x + 0.85, 12.05, -2.1, 0.3, 0.3, 0.1, solid((60, 70, 104)), 'bob')]
cloud += [cube(x, 11.55, -2.08, 0.7, 0.35, 0.08, solid((244, 150, 166)), 'bob') for x in (4.95, 9.35)]
cloud.append(cube(7.0, 11.7, -2.1, 0.6, 0.3, 0.1, solid((60, 70, 104)), 'bob'))
for i, (x, z) in enumerate([(5.0, -1.2), (7.0, 0.8), (9.2, -0.6), (6.2, 1.3), (8.3, -1.6), (4.4, 0.4)]):
    group = 'rain%d' % (i % 3 + 1)
    cloud += [cube(x, 9.2, z, 0.6, 0.7, 0.6, soft(DROP, lambda f, u, v, w, h: (190, 224, 255) if (u, v) == (0, 0) else None, 3), group, unit=0.3),
              cube(x + 0.15, 9.9, z + 0.15, 0.3, 0.55, 0.3, solid((140, 196, 252)), group, unit=0.3)]
build('extra-cloud', cloud)
