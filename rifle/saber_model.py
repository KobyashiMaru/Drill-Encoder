"""The drawn saber of drill teams, part by part, with its tassel and its scabbard. Drawn after shop pictures (https://biggo.com.tw/s/儀隊指揮刀).

Sizes: https://zh.wikipedia.org/wiki/中華民國學生儀隊, blade about 71 cm, handle about 14 cm, scabbard about 78 cm.

Frame, in meters: z runs along the blade from its end at the handguard (0) to its tip, y is up towards the back of the blade, so the
edge and the bow of the handguard are on the -y side, x is to the left. The handle is at negative z.
"""
import math

import numpy as np

import rifle_model as rm
from rifle_model import Parts, curve, ring

BLADE, BEND, GRIP = .71, .015, -.068  # length, how far the middle of the blade is off the straight line, and the middle of the hand
BOW = np.array([(0, -.0300, -.0030), (0, -.0580, -.0080), (0, -.0650, -.0350), (0, -.0620, -.0800), (0, -.0420, -.1180), (0, -.0100, -.1330)])
TIES = {'end': np.array([0, .0060, -.1520]), 'bow': np.array([0, -.0645, -.0600])}  # where the tassel is tied: mostly to the end of the handle (owner)


def middle(z, blade, bend):
    """The blade is a flat arc. Its tip and its end at the guard are on the z axis."""
    k = np.clip(np.asarray(z, float) / blade, 0, 1)
    return -4 * bend * k * (1 - k)


def points(spec):
    """The two marks: tip of the blade, and its end at the handguard."""
    return np.array([[0, 0, spec.get('blade', BLADE)], [0, 0, 0.]])


def line(spec, n=18):
    z = np.linspace(.02, spec.get('blade', BLADE) - .02, n)
    return np.stack([np.zeros(n), middle(z, spec.get('blade', BLADE), spec.get('bend', BEND)), z], 1)


def build(spec):
    """Colors: blade, hilt, grip, dark."""
    m, long, bend = Parts(), spec.get('blade', BLADE), spec.get('bend', BEND)
    # ---- blade: height gets smaller towards the tip, the back is thick and the edge is thin
    rows = []
    for z in np.r_[np.linspace(-.004, long - .09, 14), long - .06, long - .035, long - .015, long - .004, long]:
        k = np.clip(z / long, 0, 1)
        h, w = .0130 - .0030 * k, .0024 - .0010 * k
        near = np.clip((long - z) / .09, 0, 1) ** .6
        h, y = max(h * near, .0004), middle(z, long, bend)
        rows.append([(0, y - h, z), (w * .8, y - h * .3, z), (w, y + h * .6, z), (w * .7, y + h, z), (-w * .7, y + h, z), (-w, y + h * .6, z), (-w * .8, y - h * .3, z)])
    m.loft(rows, 'blade')
    for s in (-1, 1):  # the groove
        zs = np.linspace(.03, long * .72, 10)
        m.ribbon([(s * (.0024 - .0010 * z / long), middle(z, long, bend) + .0040, z) for z in zs], .0036, .0006, 'groove', (0, 1., 0))
    # ---- handguard: a plate, a curled end at the back, and the bow in front of the fingers
    m.loft([ring(z, .0280, -.0420, w, 2.2) for z, w in ((-.0010, .0150), (-.0030, .0185), (-.0060, .0175))], 'hilt')
    m.tube(curve([(0, .0220, -.0035), (0, .0450, -.0060), (0, .0600, -.0020), (0, .0660, .0080), (0, .0600, .0140)], 2), .0036, 'hilt', 8)
    m.ball((0, .0590, .0130), .0060, 'hilt', 8)
    m.tube(curve(BOW, 2), .0036, 'hilt', 8)
    for s in (-1, 1):
        m.tube(curve([(s * .0120, -.0250, -.0030), (s * .0150, -.0480, -.0120), (s * .0060, -.0620, -.0380)], 1), .0024, 'hilt', 6)
    # ---- handle with its wires, the back strap and the head
    grip = lambda z: ring(z, .0135 + .0015 * math.cos(z * 60), -.0150 - .0012 * math.sin(z * 55), .0118, 2.3, 20)
    m.loft([grip(z) for z in np.linspace(-.0060, -.1200, 12)], 'grip')
    for z in np.arange(-.0220, -.1150, -.0105):
        r = grip(z)
        m.tube(r + (r - r.mean(0)) * .02, .0009, 'hilt', 5, True)
    m.loft([[(x, y, z) for x, y in ((-.0085, .0100), (.0085, .0100), (.0060, .0175), (-.0060, .0175))] for z in np.linspace(-.0080, -.1230, 6)], 'hilt')
    m.loft([ring(z, .0155, -.0165, .0132, 2.3, 20) for z in (-.0060, -.0170)], 'hilt')
    m.loft([ring(z, t, d, w, 2.2, 16) for z, t, d, w in ((-.1180, .0165, -.0165, .0130), (-.1280, .0190, -.0150, .0140), (-.1390, .0190, -.0090, .0125), (-.1460, .0140, -.0020, .0070))], 'hilt')
    m.tube([(0, .0060 + .0050 * math.cos(w), -.1490 + .0050 * math.sin(w)) for w in np.linspace(0, 2 * np.pi, 12, endpoint=False)], .0014, 'hilt', 6, True)  # the ring for the tassel
    return m.done()


def hand(toward):
    """The closed hand around the handle, inside the bow."""
    shape = lambda z, grow, n: ring(z, .0140, -.0150, .0118, 2.3, n, grow)
    return rm.fist(shape, GRIP, np.asarray(toward, float), -.1080, -.0220)


def tassel(directions, seed=0, size=1., tie='end'):
    """A long cord with a knot, a woven bead in the shape of a gourd, and threads. It follows `directions`, given in the frame of the saber
    from the place where it is tied, so it can hang or fly."""
    r, m = np.random.default_rng(seed), Parts()
    cord, bead, long = r.uniform(.13, .24) * size, .075, r.uniform(.14, .27) * size
    whole = cord + bead + long
    d = np.asarray(directions, float)
    d = d / np.linalg.norm(d, axis=1)[:, None]
    way = TIES[tie] + np.r_[np.zeros((1, 3)), np.cumsum(d, 0)] * whole / len(d)
    far = np.linspace(0, whole, len(way))
    at = lambda s: np.stack([np.interp(s, far, way[:, i]) for i in range(3)], -1)
    side = np.cross(d[len(d) // 2], [.31, .95, .05])
    side /= np.linalg.norm(side)
    for x in (-.0022, .0022):
        m.tube(at(np.linspace(0, cord, 12)) + side * x, .0019, 'tassel', 6)
    knot = at(cord * .72)
    for q in (side * .008, -side * .008, d[4] * .006, -d[4] * .006):
        m.ball(knot + q, .0065, 'tassel', 8)
    m.tube(at(np.linspace(cord, cord + bead, 9)), (.0060, .0090, .0098, .0092, .0110, .0150, .0165, .0140, .0070), 'tassel', 12)
    for i in range(26):
        a, spread = 2 * np.pi * i / 26 + r.uniform(-.1, .1), r.uniform(.3, 1.2)
        s = np.linspace(cord + bead - .006, whole - long * r.uniform(0, .14), 7)
        c = at(s)
        up = np.cross(side, d[-1])
        k = np.linspace(0, 1, 7)[:, None]
        m.tube(c + (side * math.cos(a) + up * math.sin(a)) * (.0055 + .017 * spread * k ** .8) + r.normal(0, .0020, (7, 3)) * k, (.0026, .0027, .0026, .0025, .0023, .0020, .0012), 'tassel', 5)
    return m.done()


def scabbard(spec):
    """The empty scabbard, from its mouth (0) to its end. Colors: case, fitting."""
    m, long = Parts(), spec.get('blade', BLADE) + .06
    body = lambda z, grow=0.: ring(z, middle(z, long, .016) + .0165, middle(z, long, .016) - .0165, .0085, 2.2, 18, grow)
    m.loft([body(z) for z in np.linspace(0, long, 16)], 'case')
    for a, b in ((-.002, .095), (.200, .262), (long - .165, long + .004)):
        m.loft([body(z, .0022) for z in np.linspace(a, b, 7)], 'fitting')
    m.loft([ring(z, .024, -.024, .0050, 2.2, 14) for z in (long - .030, long + .012)], 'fitting')
    for z in (.070, .232):
        y = float(middle(z, long, .016)) + .0190
        m.tube([(0, y + .010 + .010 * math.cos(w), z + .010 * math.sin(w)) for w in np.linspace(0, 2 * np.pi, 12, endpoint=False)], .0016, 'fitting', 6, True)
    return m.done()
