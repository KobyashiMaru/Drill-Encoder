"""The drawn 1903 drill rifle, part by part, in its setups and colors, and what it shares with m1_model.py and student_model.py.
Only numpy: draw.py turns the parts into Blender meshes.

Measured from the side views in the owner's article (https://hackmd.io/@Wugur/rJJLPzRNP, figures 2, 3, 6 and 7), 1.10 m long.
How the parts go together: the parts drawing of the DA1903 (https://www.glendale.com/drillamerica-1903-rifle-parts/).

Frame of the rifle in this file, in meters: z runs along the barrel from the butt plate (0) to the muzzle (1.10), y is up
towards the sights with 0 in the middle of the barrel, x is to the LEFT, so the bolt handle is on the -x side.
to_grip() moves it into the frame of the drill positions, where a line from "butt" to "muzzle" carries the hands.

Every rifle is built 1.10 m long. spec['long'] makes it another length: only plain wood gets longer or shorter, the metal keeps its size.
"""
import math

import numpy as np

LENGTH, GRIP_DROP = 1.10, 0.06  # the line of the hands starts this far below the barrel, so that they close around the stock

# z, top, bottom, half width of the stock (top: without the handguard)
STOCK = np.array([
    (.000, -.047, -.175, .0195), (.006, -.045, -.176, .0212), (.050, -.045, -.160, .0212), (.100, -.044, -.143, .0208), (.160, -.043, -.120, .0202),
    (.200, -.042, -.103, .0196), (.232, -.038, -.088, .0190), (.258, -.030, -.076, .0185), (.285, -.021, -.070, .0185), (.312, -.012, -.063, .0198),
    (.336, -.005, -.057, .0222), (.360, -.001, -.053, .0248), (.400, .001, -.050, .0265), (.500, .002, -.0445, .0265), (.540, .007, -.0415, .0262),
    (.600, .007, -.0395, .0250), (.700, .007, -.0350, .0232), (.762, .007, -.0315, .0220), (.860, .007, -.0270, .0200), (.978, .006, -.0212, .0178)])
# z, top of the handguard. DA: the thick bump right in front of the bolt (figure 2)
GUARD = {'DA': ((.541, .032), (.575, .034), (.640, .028), (.762, .019), (.978, .0155)),
         'NGA': ((.541, .023), (.600, .0215), (.762, .0172), (.978, .0150)),
         'DEMIL': ((.541, .020), (.625, .0225), (.762, .0180), (.978, .0155))}
BANDS = ((.756, .769), (.977, .991))
# Where the owner marks (2026-12-31), measured on 33 of the owner's own marks: .990 and .467 in the middle.
MUZZLE_MARK = .990  # the end of the stock with its band. Not the tip of the barrel: next to a bayonet it is hard to tell
BOLT_MARK = .464  # the middle of the metal part, which goes from .386 to .541. The handle is further back, at .384
# The marks of the other rifles: muzzle, bolt, butt. On the M1 the stock ends earlier, and its metal part goes from .320 to .537
MARKS = {'M1': ((0, 0, .948), (0, 0, .4285), (0, -.101, .011))}
BAYONET = {'long': .406, 'short': .254, 'M5': .171}  # blade of the M1905, the M1 and the M5
# The M1 as a hand feels it: z, top, bottom, half width
M1_OUTLINE = np.array([
    (.000, -.0425, -.1610, .0205), (.030, -.0396, -.1608, .0220), (.101, -.0359, -.1380, .0218), (.181, -.0304, -.1079, .0214), (.221, -.0286, -.0961, .0212), (.252, -.0341, -.1015, .0206),
    (.271, -.0286, -.0897, .0206), (.292, -.0186, -.0696, .0213), (.319, -.0092, -.0585, .0238), (.322, .0045, -.0580, .0240), (.362, .0060, -.0567, .0260), (.386, .0150, -.0566, .0266),
    (.420, .0140, -.0565, .0270), (.500, .0190, -.0552, .0275), (.537, .0224, -.0474, .0260), (.603, .0215, -.0414, .0246), (.704, .0186, -.0341, .0224), (.765, .0164, -.0290, .0205),
    (.780, .0160, -.0252, .0197), (.938, .0124, -.0250, .0180), (.950, .0120, -.0250, .0175), (.953, .0075, -.0215, .0085), (1.070, .0075, -.0215, .0085)])
SHAPES = {'M1': M1_OUTLINE}  # other models add theirs, by spec['shape'] or spec['kind']
SLINGS = {'NGA': ((0, -.1719, .086), (0, -.0505, .744)), 'M1': ((0, -.1330, .168), (0, -.0540, .708))}  # where the strap ends
# What may get longer or shorter: plain wood of the butt, and of the front between the metal part and the bands
WOOD = ((.100, .150), (.190, .290)), ((.545, .735), (.775, .910))


def knots(spec):
    """Places along a rifle of 1.10 m, and where they are on one of spec['long']. spec['share']: how much of the change the butt takes."""
    more, share = (spec or {}).get('long', LENGTH) - LENGTH, (spec or {}).get('share', .25)
    a, b, z, extra = [-1., 0.], [0., 0.], 0., 0.
    for part, k in zip(WOOD, (share, 1 - share)):
        whole = sum(q - p for p, q in part)
        for p, q in part:
            a += [p, q]
            b += [extra, extra + more * k * (q - p) / whole]
            extra = b[-1]
    a, b = np.array(a + [3.]), np.array(b + [extra])
    return a, a + b


def stretch(z, spec=None):
    a, b = knots(spec)
    return np.interp(z, a, b)


def native(z, spec=None):
    """The place on a rifle of 1.10 m that is at z on this one."""
    a, b = knots(spec)
    return np.interp(z, b, a)


def between(table, z):
    table = np.asarray(table, float)
    return np.stack([np.interp(z, table[:, 0], table[:, i]) for i in range(1, table.shape[1])], -1)


class Parts:
    """Corners and faces, with one color name for each face."""

    def __init__(self):
        self.V, self.F, self.M, self.n = [], [], [], 0

    def add(self, verts, faces, mat):
        self.V.append(np.asarray(verts, float))
        self.F += [tuple(i + self.n for i in f) for f in faces]
        self.M += [mat] * len(faces)
        self.n += len(verts)

    def loft(self, rings, mat, closed=False):
        """A skin over rings with the same number of corners. closed: the last ring joins the first."""
        rings = np.asarray(rings, float)
        k, n = rings.shape[:2]
        faces = [(r * n + i, r * n + (i + 1) % n, ((r + 1) % k) * n + (i + 1) % n, ((r + 1) % k) * n + i)
                 for r in range(k if closed else k - 1) for i in range(n)]
        if not closed:
            faces += [tuple(range(n))[::-1], tuple((k - 1) * n + i for i in range(n))]
        self.add(rings.reshape(-1, 3), faces, mat)

    def tube(self, path, radius, mat, n=10, closed=False):
        self.loft(sweep(path, radius, n, closed), mat, closed)

    def rod(self, z, radius, mat, y=0., x=0., n=16):
        """Turned parts along the barrel: a radius at each z."""
        w = np.linspace(0, 2 * np.pi, n, endpoint=False)
        self.loft([np.stack([x + r * np.cos(w), y + r * np.sin(w), np.full(n, q)], 1) for q, r in zip(z, radius)], mat)

    def box(self, center, size, mat):
        c, s = np.asarray(center, float), np.asarray(size, float) / 2
        self.loft([[c + s * [a, b, e] for a, b in ((-1, -1), (1, -1), (1, 1), (-1, 1))] for e in (-1, 1)], mat)

    def ball(self, center, radius, mat, n=12):
        t = np.linspace(-np.pi / 2, np.pi / 2, 8)
        self.rod(center[2] + np.sin(t) * radius, np.maximum(np.cos(t), .05) * radius, mat, center[1], center[0], n)

    def ribbon(self, path, width, thick, mat, side=(1., 0, 0)):
        """A strap: flat, `side` is the direction of its width."""
        path = np.asarray(path, float)
        t = tangents(path)
        a = np.asarray(side, float) - t * (t @ np.asarray(side, float))[:, None]
        a /= np.linalg.norm(a, axis=1)[:, None]
        b = np.cross(t, a)
        self.loft([[p + u * i * width / 2 + v * j * thick / 2 for i, j in ((-1, -1), (1, -1), (1, 1), (-1, 1))] for p, u, v in zip(path, a, b)], mat)

    def done(self):
        return np.concatenate(self.V), self.F, self.M


def curve(path, rounds=2):
    """Rounds the corners of a line, its ends stay."""
    p = np.asarray(path, float)
    for _ in range(rounds):
        q = np.empty((2 * len(p) - 2, 3))
        q[0::2], q[1::2] = p[:-1] * .75 + p[1:] * .25, p[:-1] * .25 + p[1:] * .75
        q[0], q[-1] = p[0], p[-1]
        p = q
    return p


def tangents(path):
    d = np.diff(path, axis=0)
    d /= np.maximum(np.linalg.norm(d, axis=1), 1e-9)[:, None]
    t = np.r_[d[:1], d[:-1] + d[1:], d[-1:]]
    return t / np.maximum(np.linalg.norm(t, axis=1), 1e-9)[:, None]


def sweep(path, radius, n, closed=False):
    path = np.asarray(path, float)
    radius = np.broadcast_to(np.asarray(radius, float), len(path))
    if closed:
        t = np.roll(path, -1, 0) - np.roll(path, 1, 0)
        t /= np.linalg.norm(t, axis=1)[:, None]
    else:
        t = tangents(path)
    a = np.cross(t[0], [0.31, 0.95, 0.05])
    w = np.linspace(0, 2 * np.pi, n, endpoint=False)
    out = []
    for p, q, r in zip(path, t, radius):
        a = a - q * (a @ q)
        a /= np.linalg.norm(a)
        out.append(p + r * (np.outer(np.cos(w), a) + np.outer(np.sin(w), np.cross(q, a))))
    return out


def ring(z, top, bottom, half, power=2.5, n=28, grow=0.):
    """Cross section of the stock: an ellipse with flatter sides."""
    w = np.linspace(0, 2 * np.pi, n, endpoint=False)
    f = lambda v: np.sign(v) * np.abs(v) ** (2 / power)
    return np.stack([(half + grow) * f(np.cos(w)), (top + bottom) / 2 + ((top - bottom) / 2 + grow) * f(np.sin(w)), np.full(n, z)], 1)


def outline(z, kind='NGA', grow=0., n=28):
    """The rifle as a hand feels it at z: stock and handguard together."""
    if kind in SHAPES:
        return ring(z, *between(SHAPES[kind], z), n=n, grow=grow)
    top, bottom, half = between(STOCK, min(z, .978))
    if z > .541:
        top = between(GUARD[kind], min(z, .978))[0]
    elif .335 < z:
        top = max(top, .014)
    return ring(z, top, bottom, half, n=n, grow=grow)


def turn(points, degrees):
    """Around the barrel, as the bolt handle is lifted."""
    a = math.radians(degrees)
    p = np.asarray(points, float)
    return np.stack([p[..., 0] * math.cos(a) - p[..., 1] * math.sin(a), p[..., 0] * math.sin(a) + p[..., 1] * math.cos(a), p[..., 2]], -1)


def bolt_place(spec):
    """How far the bolt handle is lifted (degrees) and drawn back (m)."""
    return {'closed': (0, 0.), 'none': (0, 0.), 'no handle': (0, 0.), 'up': (-75, 0.), 'back': (-75, .085)}[spec['bolt']]


def points(spec):
    """Muzzle, bolt and butt in the frame of the drill positions, in the order of the marks. They do not depend on the setup."""
    top, bottom, _ = between(STOCK, 0.)
    return to_grip(np.array(MARKS.get(spec.get('shape') or spec['kind'], ((0, 0, MUZZLE_MARK), (0, 0, BOLT_MARK), (0, (top + bottom) / 2, -.004)))), spec)


def tilt(spec=None):
    """How the drill positions see the rifle: z along the line of the hands."""
    d = np.array([0, GRIP_DROP, (spec or {}).get('long', LENGTH)])
    d /= np.linalg.norm(d)
    return np.array([[1., 0, 0], [0, d[2], -d[1]], d])


def to_grip(p, spec=None):
    """To its length, and into the frame of the drill positions: the muzzle at (0, 0, long)."""
    p, end = np.array(p, float), np.array([0, 0, (spec or {}).get('long', LENGTH)])
    p[..., 2] = stretch(p[..., 2], spec)
    return (p - end) @ tilt(spec).T + end


def build(spec):
    """All fixed parts. Colors: stock, guard, metal, metal2 (bolt and bands), dark, steel, pad, plug, tape, grip, sling, buckle."""
    kind, m = spec['kind'], Parts()
    # ---- stock and handguard
    zs = np.unique(np.r_[STOCK[:, 0], np.arange(.02, .978, .02)])
    zs = zs[(zs <= .540) | (zs >= .5405)]
    rows = between(STOCK, zs)
    m.loft([ring(z, t, b, h, 2.9 if z < .2 else 2.5) for z, (t, b, h) in zip(zs, rows)], 'stock')
    zg = np.r_[.541, np.arange(.555, .97, .02), .977]
    gt, gs = between(GUARD[kind], zg)[:, 0], between(STOCK, zg)
    upper = []
    for z, t, (_, b, h) in zip(zg, gt, gs):
        r = ring(z, t, b, h, grow=.0004)
        r[:, 1] = np.maximum(r[:, 1], .0078)
        upper.append(r)
    m.loft(upper, 'guard')
    for s in (-1, 1):  # the dark line between stock and handguard
        m.ribbon([(s * (between(STOCK, z)[2] * .985), .0074, z) for z in np.linspace(.545, .974, 12)], .0016, .0012, 'dark', (0, 1., 0))
    # ---- butt plate
    thick, grow = (.019, .0012) if spec.get('pad') == 'rubber' else (.004, .0006)
    m.loft([ring(z, -.047, -.1755, .0197, 2.9, grow=grow * g) for z, g in ((-thick, -1.5), (-thick * .7, 1), (.0015, 1))], 'pad')
    # ---- receiver
    m.rod((.506, .508, .539, .541), (.0165, .0178, .0178, .0165), 'metal')
    m.rod((.392, .395, .428, .433), (.0150, .0168, .0168, .0140), 'metal')
    m.box((0, -.0065, .4600), (.036, .013, .150), 'metal')
    m.ribbon([(0, between(STOCK, z)[0] + .0008, z) for z in (.330, .345, .360, .378, .394)], .0180, .0040, 'metal')
    if kind == 'DEMIL':
        rail = ((.0135, .010, .0070), (-.0135, .006, .0070))
    else:  # cast in one piece, so its rails are higher
        rail = ((.0120, .0125, .0100), (-.0120, .0125, .0100))
    for x, top, width in rail:
        m.box((x, top - .010, .470), (width, .020, .078), 'metal')
    if spec['bolt'] == 'none':  # the hollow channel, open at the back
        m.box((0, .0006, .440), (.0150, .0020, .146), 'dark')
        m.rod((.3910, .3916), (.0105, .0105), 'dark')
        m.rod((.5052, .5058), (.0105, .0105), 'dark')
    else:
        lift, back = bolt_place(spec)
        m.rod((.386 - back, .388 - back, .520 - back, .522 - back), (.0070, .0092, .0092, .0080), 'metal2')
        m.rod((.352 - back, .355 - back, .383 - back, .387 - back), (.0085, .0118, .0118, .0095), 'metal2')
        m.rod((.334 - back, .336 - back, .341 - back, .343 - back, .354 - back), (.0070, .0096, .0096, .0060, .0060), 'metal2')
        if kind == 'DEMIL':  # the safety, a small flag on top
            m.box((.004, .0185, .364 - back), (.004, .015, .013), 'metal2')
    if spec['bolt'] not in ('none', 'no handle'):
        arm = turn([(-.008, .002, .384), (-.0165, .000, .384), (-.029, -.0060, .3835), (-.0385, -.0145, .382), (-.0425, -.0215, .381)], lift) - [0, 0, back]
        m.tube(curve(arm, 1), np.interp(np.linspace(0, 1, 8), np.linspace(0, 1, 5), (.0068, .0064, .0052, .0046, .0048)), 'metal2', 12)
        m.ball(turn([-.0440, -.0265, .3805], lift) - [0, 0, back], .0100, 'metal2')
    # ---- trigger, its guard and the floor plate
    under = lambda z, d=0.: (0, between(STOCK, z)[1] - .0006 - d, z)
    m.ribbon([under(z) for z in (.314, .335, .360, .392, .440, .490, .534)], .0215, .0030, 'metal')
    m.ribbon(curve([under(.330), (0, -.0720, .3325), (0, -.0850, .3360), (0, -.0875, .3520), (0, -.0875, .3680), (0, -.0840, .3850), (0, -.0680, .3915), under(.393)]), .0115, .0030, 'metal')
    m.tube(curve([(0, -.052, .3555), (0, -.0630, .3505), (0, -.0715, .3515), (0, -.0785, .3570)], 1), (.0036, .0036, .0034, .0031, .0027, .0021), 'metal', 8)
    for z in (.322, .527):
        m.tube([np.array(under(z, .001)), np.array(under(z, .0032))], .0042, 'steel', 10)
    # ---- barrel, its end with the bore
    m.rod((.985, 1.060, 1.098, LENGTH), (.0092, .0084, .0080, .0070), 'metal')
    m.rod((1.0996, 1.1002), (.0040, .0040), 'dark')
    if spec.get('plug'):  # the orange end of a new replica
        m.rod((1.0700, 1.0705, 1.1000, 1.1005), (.0086, .0092, .0092, .0084), 'plug')
    # ---- lower band with the swivel of the sling, upper band and nose cap with the tassel ring
    for (z0, z1), color in zip(BANDS, ('metal2', 'metal2')):
        mid = (z0 + z1) / 2
        m.loft([outline(z, kind, g) for z, g in ((z0, .0004), (z0 + .001, .0026), (z1 - .001, .0026), (z1, .0004))], color)
        low = between(STOCK, min(mid, .978))[1]
        m.tube([(-.012, low - .0060, mid), (.012, low - .0060, mid)], .0038, color, 10)
        m.box((0, low - .003, mid), (.013, .008, .009), color)
    m.loft([ring(z, t, b, h, 2.6) for z, t, b, h in ((.991, .0135, -.0215, .0168), (1.020, .0125, -.0212, .0160), (1.026, .0115, -.0195, .0145))], 'metal')
    m.box((0, -.0245, 1.004), (.0090, .0080, .0260), 'metal')
    m.tube([(.0168, -.004, 1.006), (.0180, -.004, 1.006)], .0032, 'steel', 8)
    m.tube([(-.0168, -.004, 1.006), (-.0180, -.004, 1.006)], .0032, 'steel', 8)
    loop = lambda c, a, b, n=16: [np.asarray(c) + np.asarray(a) * math.cos(w) + np.asarray(b) * math.sin(w) for w in np.linspace(0, 2 * np.pi, n, endpoint=False)]
    m.tube(loop((0, -.0360, .984), (.0085, 0, 0), (0, -.0085, 0)), .0015, 'steel', 6, True)
    low = between(STOCK, .7625)[1]
    m.tube(loop((0, low - .0125, .752), (.0190, 0, 0), (0, -.0060, -.0085)), .0018, 'steel', 6, True)
    # ---- lower swivel, near the toe of the stock
    low = between(STOCK, .075)[1]
    slope = np.array([0, .35, .94])
    m.ribbon([np.array([0, low - .0012, .075]) + slope * d for d in (-.024, .024)], .0170, .0030, 'metal2')
    m.tube(loop((0, low - .0120, .080), (.0190, 0, 0), (0, -.0080, .0040)), .0018, 'steel', 6, True)
    # ---- sights
    if spec.get('sights'):  # the rear one is screwed onto the back of the receiver (part 5 of the parts drawing)
        m.box((0, .0190, .4130), (.0200, .0070, .0300), 'metal')
        m.box((0, .0265, .4080), (.0180, .0120, .0090), 'metal')
        m.tube([(-.009, .0245, .4080), (-.0165, .0245, .4080)], .0045, 'metal', 10)
        m.rod((1.062, 1.064, 1.090, 1.092), (.0090, .0104, .0104, .0090), 'metal')
        m.loft([[(x, y, z) for x, y, z in ((-.0018, .008, a), (.0018, .008, a), (.0018, .008 + h, a), (-.0018, .008 + h, a))] for a, h in ((1.064, .004), (1.074, .0170), (1.082, .0180), (1.089, .006))], 'metal')
    # ---- tape, one strip in front of the bolt and one behind the tassel ring
    if spec.get('tape'):
        for z0, z1 in ((.560, .598), (.914, .950)):
            m.loft([outline(z, kind, .0016) for z in np.linspace(z0, z1, 8)], 'tape')
    if spec.get('bayonet'):
        bayonet(m, BAYONET[spec['bayonet']])
    if spec.get('sling'):
        sling(m, spec['sling'][1] == 'tight')
    V, F, M = m.done()
    return to_grip(V, spec), F, M


def bayonet(m, blade, dy=0., dz=0.):
    """Under the barrel: its handle from the nose cap to the muzzle, a ring around the barrel, then the blade. dy, dz: the M1 carries it lower and further back."""
    start, y = len(m.V), -.0295
    m.loft([ring(z, y + h, y - h, w, 2.8, 16) for z, h, w in ((.993, .0110, .0095), (1.000, .0145, .0115), (1.020, .0135, .0108), (1.060, .0125, .0105), (1.080, .0138, .0112))], 'grip')
    m.box((0, y, .9925), (.0160, .0270, .0060), 'steel')
    m.box((0, -.020 - dy / 2, 1.0835), (.0120, .0560 - dy, .0060), 'steel')
    m.rod((1.0800, 1.0870), (.0125, .0125), 'steel', y=-dy)
    z0, z1 = 1.086, 1.086 + blade
    rows = [(z0, .0122, .0029), (z1 - .055, .0118, .0026), (z1 - .025, .0085, .0020), (z1 - .008, .0036, .0012), (z1, .0004, .0004)]
    cut = lambda z, h, w, lift: [(0, y + lift - h, z), (w, y + lift - h * .45, z), (w, y + lift + h * .75, z), (0, y + lift + h, z), (-w, y + lift + h * .75, z), (-w, y + lift - h * .45, z)]
    m.loft([cut(z, h, w, .0118 - h if z > z1 - .056 else 0.) for z, h, w in rows], 'steel')
    for q in m.V[start:]:
        q += [0, dy, dz]


def sling(m, tight, drop=(0., -1., 0.), sag=0., kind='NGA'):
    """A strap from the toe of the stock past the trigger guard to the lower band. Loose: it hangs towards `drop`."""
    a, b = (np.array(q, float) for q in SLINGS.get(kind, SLINGS['NGA']))
    if tight and kind == 'M1':
        m.ribbon([a, (0, -.1130, .250), (0, -.0900, .340), (0, -.0890, .384), (0, -.0720, .540), b], .0310, .0034, 'sling')
        m.ribbon([(0, -.0905, .345), (0, -.0903, .365)], .0370, .0066, 'buckle')
        return
    if tight:
        path = [a, (0, -.1290, .220), (0, -.0915, .338), (0, -.0915, .386), (0, -.0720, .560), b]
        m.ribbon(path, .0310, .0034, 'sling')
        m.ribbon([a, (0, -.1275, .200)], .0310, .0070, 'sling')
        for z, y in ((.352, -.0925), (.190, -.1335)):
            m.ribbon([(0, y, z - .010), (0, y, z + .010)], .0370, .0066, 'buckle')
        return
    t = np.linspace(0, 1, 15)
    path = a + (b - a) * t[:, None] + np.asarray(drop, float) * (sag * 4 * t * (1 - t))[:, None]
    m.ribbon(path, .0310, .0034, 'sling')
    m.ribbon(path[7:9] + (path[8] - path[7]) * [[.35], [-.35]], .0370, .0066, 'buckle')


def loose_sling(drop, sag, spec):
    """The strap of its own, because it hangs another way in each picture. `drop` is a direction in the frame of the drill positions."""
    m = Parts()
    drop = np.asarray(drop, float) @ tilt(spec)
    drop[2] = 0
    if drop[1] > -.25:  # it would lie across the stock: it slides off to one side
        drop = np.array([math.copysign(1., drop[0] or 1.), -.45, 0])
    sling(m, False, drop / np.linalg.norm(drop), sag, spec.get('shape') or spec['kind'])
    V, F, M = m.done()
    return to_grip(V, spec), F, M


def tassel(seed=0, spread=1.):
    """A cord, a knot and threads, hanging down along -z from its ring at the origin."""
    r, m = np.random.default_rng(seed), Parts()
    cord = r.uniform(.035, .065)
    m.tube([(0, 0, .004), (.002, .001, -cord * .5), (0, 0, -cord)], .0021, 'tassel', 6)
    m.ball((0, 0, -cord - .006), .0095, 'tassel', 10)
    m.rod((-cord - .022, -cord - .015, -cord - .010), (.0075, .0082, .0060), 'tassel', n=10)
    n, long = 22, r.uniform(.075, .11)
    for i in range(n):
        w, s = 2 * np.pi * i / n + r.uniform(-.1, .1), spread * r.uniform(.4, 1.25)
        out = np.array([math.cos(w), math.sin(w), 0])
        m.tube([out * .005 + [0, 0, -cord - .018], out * (.009 + .008 * s) + [0, 0, -cord - .018 - long * .5], out * (.010 + .020 * s) + [0, 0, -cord - .018 - long * r.uniform(.85, 1.)]],
               (.0028, .0032, .0015), 'tassel', 5)
    return m.done()


def tassel_ring(spec):
    return to_grip(np.array({'M1': [0, -.0455, .895], 'STUDENT': [0, -.0450, .980]}.get(spec['kind'], [0, -.0435, .984])), spec)


def hand(z, toward, spec):
    """A closed hand around the rifle at z. `toward` points from the rifle to the wrist."""
    kind, last = spec.get('shape') or spec['kind'], spec.get('long', LENGTH) - (.05 if spec['kind'] == 'M1' else .124)
    V, F, M = fist(lambda at, grow, n: outline(native(at, spec), kind, grow, n), z, np.asarray(toward, float) @ tilt(spec), .012, last)
    end = np.array([0, 0, spec.get('long', LENGTH)])  # it has its size already: only turn it
    return (V - end) @ tilt(spec).T + end, F, M


def fist(shape, z, toward, first, last):
    """Fingers, thumb and palm around shape(at, grow, corners), a cross section, between `first` and `last`."""
    m = Parts()
    start = math.atan2(toward[1], toward[0])
    mid = np.array([*shape(z, 0., 28)[:, :2].mean(0), z])

    def around(at, w):
        """The surface at z = at, in the direction w as seen from the middle."""
        r = shape(at, .0088, 72)
        q = r[:, :2] - mid[:2]
        k = np.argmax(np.cos(np.arctan2(q[:, 1], q[:, 0]) - w))
        return np.array([*r[k, :2], at])
    for o, long in ((-.031, 205), (-.0105, 225), (.0100, 220), (.0300, 200)):
        at = min(max(z + o, first), last)
        m.tube([around(at, start + math.radians(a)) for a in np.linspace(-25, long, 13)], np.r_[np.full(10, .0100), .0095, .0085, .0060], 'hand', 8)
    at = min(max(z + .036, first), last)
    m.tube([around(at + .006 * k, start - math.radians(a)) for k, a in enumerate((0, 35, 70, 100, 120))], (.0125, .0125, .0112, .0100, .0065), 'hand', 8)
    p = around(z, start) - mid
    n = p / np.linalg.norm(p)
    side = np.cross(n, [0, 0, 1.])
    t = np.linspace(-np.pi / 2, np.pi / 2, 8)
    w = np.linspace(0, 2 * np.pi, 14, endpoint=False)
    c = mid + p + n * .008
    m.loft([c + n * (math.sin(q) * .021) + max(math.cos(q), .05) * (np.outer(np.cos(w), side) * .036 + np.outer(np.sin(w), [0, 0, 1.]) * .047) for q in t], 'hand')
    return m.done()
