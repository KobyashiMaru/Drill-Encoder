"""The drawn M1 drill rifle, part by part. The frame is that of rifle_model.py, whose tools it uses.

Two makes: 'replica' is measured on the pictures of the DrillAmerica M1 (https://www.glendale.com/drillamerica-m1-garand-replica-rifle/),
43 inches long. 'real' has the same stock with the gas cylinder and front sight of a real M1, as the drill team of the US Air Force
carries it (https://www.youtube.com/watch?v=MmME--2RpbY). Its front end is drawn from sight, not measured.
"""
import math

import numpy as np

import rifle_model as rm
from rifle_model import Parts, between, curve, ring, to_grip

SEAM, METAL = -.0172, (.320, .537)  # the metal part lies on the stock here
BAND, END_BAND = (.754, .765), (.938, .949)
# z, top, bottom, half width of the stock
STOCK = np.array([
    (.000, -.0425, -.1610, .0205), (.004, -.0418, -.1625, .0218), (.030, -.0396, -.1608, .0220), (.060, -.0377, -.1530, .0220), (.101, -.0359, -.1380, .0218), (.141, -.0332, -.1243, .0216),
    (.181, -.0304, -.1079, .0214), (.205, -.0292, -.0980, .0213), (.221, -.0286, -.0961, .0212), (.232, -.0288, -.0979, .0210), (.243, -.0318, -.1002, .0208), (.252, -.0341, -.1015, .0206),
    (.262, -.0330, -.1010, .0205), (.271, -.0286, -.0897, .0206), (.282, -.0240, -.0778, .0209), (.292, -.0186, -.0696, .0213), (.302, -.0140, -.0642, .0220), (.312, -.0106, -.0605, .0230),
    (.3190, -.0092, -.0585, .0238), (.3195, SEAM, -.0584, .0239), (.340, SEAM, -.0570, .0255), (.400, SEAM, -.0565, .0268), (.460, SEAM, -.0560, .0275), (.500, SEAM, -.0552, .0275),
    (.513, SEAM, -.0523, .0270), (.523, SEAM, -.0496, .0265), (.5365, SEAM, -.0474, .0260), (.5375, -.0135, -.0472, .0260), (.553, -.0132, -.0450, .0256), (.603, -.0122, -.0414, .0246),
    (.644, -.0114, -.0386, .0237), (.704, -.0102, -.0341, .0224), (.754, -.0090, -.0306, .0212)])
# z, top of the wood above it
GUARD = np.array([(.5375, .0222), (.603, .0215), (.644, .0197), (.694, .0188), (.734, .0170), (.754, .0166)])
FRONT = np.array([(.765, .0162, -.0252, .0198), (.814, .0151, -.0250, .0194), (.885, .0133, -.0250, .0186), (.938, .0124, -.0250, .0180)])


def slant(rings):
    """The butt is not cut square: its toe is 24 mm further forward than its heel."""
    out = []
    for r in rings:
        r = r.copy()
        r[:, 2] += .024 * np.clip((-r[:, 1] - .050) / .105, 0, 1) * np.clip(1 - r[:, 2] / .075, 0, 1.3)
        out.append(r)
    return out


def loop(c, a, b, n=16):
    return [np.asarray(c) + np.asarray(a) * math.cos(w) + np.asarray(b) * math.sin(w) for w in np.linspace(0, 2 * np.pi, n, endpoint=False)]


def swivel(m, z, low, half=.0190, long=.0200):
    """A plate under the stock with a hanging ring."""
    m.box((0, low - .0010, z), (.0150, .0044, .0200), 'metal2')
    m.tube(loop((0, low - .0035 - long / 2, z - .004), (half, 0, 0), (0, -long / 2, -.0060)), .0018, 'steel', 6, True)


def action(m):
    """The metal part on top: rear block, sight with its two knobs, bolt, operating rod with its handle, front ring."""
    z0, z1 = METAL
    m.loft([ring(z, t, SEAM - .0006, w, 7) for z, t, w in ((z0, .0020, .0155), (z0 + .003, .0048, .0170), (.356, .0056, .0170), (.362, .0100, .0172), (.386, .0105, .0180))], 'metal')
    m.loft([ring(z, t, -.0050, w, 6) for z, t, w in ((.376, .0170, .0095), (.386, .0210, .0140), (.409, .0195, .0155), (.421, .0140, .0165), (.424, .0060, .0165))], 'metal')
    m.loft([ring(z, .0060, SEAM - .0006, .0182, 7) for z in (.386, .421)], 'metal')
    for s in (-1, 1):
        n, w = 16, np.linspace(0, 2 * np.pi, 16, endpoint=False)
        m.loft([np.stack([np.full(n, s * x), .0125 + r * np.cos(w), .3725 + r * np.sin(w)], 1) for x, r in ((.0120, .0070), (.0165, .0072), (.0170, .0105), (.0265, .0105), (.0275, .0092))], 'metal')
    m.tube(loop((0, .0215, .3700), (.0048, 0, 0), (0, .0048, 0), 12), .0022, 'metal', 6, True)
    m.box((0, -.0090, .4690), (.0300, .0150, .0960), 'metal')  # the ground of the opening
    m.box((0, -.0006, .4690), (.0240, .0030, .0940), 'dark')
    m.rod((.420, .424, .492, .500), (.0070, .0088, .0088, .0070), 'metal2', y=.0030)
    m.loft([ring(z, t, SEAM - .0006, .0050, 7) + [.0165, 0, 0] for z, t in ((.420, .0135), (.470, .0135), (.490, .0170), (.508, .0205))], 'metal')
    m.loft([ring(z, t, -.0062, .0046, 6) - [.0180, 0, 0] for z, t in ((.418, .0118), (.470, .0118), (.490, .0135), (.508, .0170))], 'metal2')  # operating rod
    m.box((-.0165, -.0118, .4470), (.0110, .0106, .0500), 'dark')
    m.box((-.0180, -.0122, .4960), (.0090, .0110, .0260), 'metal')
    m.box((-.0275, -.0105, .4830), (.0150, .0085, .0130), 'metal2')  # its handle
    m.box((-.0350, -.0140, .4770), (.0060, .0165, .0050), 'metal2')
    m.loft([ring(z, t, SEAM - .0006, w, 4) for z, t, w in ((.5040, .0190, .0205), (.5070, .0215, .0222), (.5340, .0228, .0228), (z1, .0222, .0222))], 'metal')
    m.box((-.0195, .0060, .5190), (.0070, .0340, .0320), 'metal')


def under(m, real):
    """Trigger, its guard, and the plate in front of it."""
    low = lambda z, d=0.: (0, between(STOCK, z)[1] - .0006 - d, z)
    m.ribbon([low(z) for z in ((.318, .340, .370, .400, .440) if real else (.322, .340, .370, .400, .438))], .0200 if real else .0105, .0030, 'metal')
    m.ribbon(curve([low(.331), (0, -.0700, .3330), (0, -.0800, .3400), (0, -.0850, .3580), (0, -.0830, .3740), (0, -.0720, .3815), (0, -.0650, .3835), low(.387)]), .0120, .0026, 'metal')
    m.tube(curve([(0, -.055, .3560), (0, -.0640, .3515), (0, -.0720, .3505), (0, -.0770, .3535)], 1), (.0036, .0036, .0034, .0031, .0027, .0021), 'metal', 8)


def front(m, real, plug):
    """Barrel above, gas cylinder below, front sight."""
    if real:
        m.rod((.945, 1.060, 1.101, 1.105), (.0082, .0080, .0078, .0068), 'metal')
        m.rod((1.1046, 1.1053), (.0040, .0040), 'dark')
        m.rod((.945, .952, 1.050, 1.054), (.0088, .0093, .0093, .0088), 'metal', y=-.0178)
        for a, b, t, d, w in ((.949, .956, .0112, -.0282, .0122), (1.032, 1.053, .0112, -.0280, .0120), (1.0545, 1.067, .0106, -.0262, .0114)):
            m.loft([ring(z, t - g, d + g, w - g, 3) for z, g in ((a, .0010), (a + .001, 0), (b - .001, 0), (b, .0010))], 'metal')
        m.rod((1.066, 1.075), (.0085, .0080), 'metal', y=-.0170, n=6)
        m.box((0, .0130, 1.0430), (.0150, .0060, .0200), 'metal')
        m.box((0, .0205, 1.0430), (.0020, .0120, .0090), 'metal')
        for s in (-1, 1):
            m.loft([[(s * x, y, z) for x, y, z in ((.0060, .0140, a), (.0078, .0140, a), (.0100, .0140 + h, a), (.0084, .0140 + h, a))] for a, h in ((1.0340, .0080), (1.0390, .0170), (1.0480, .0170), (1.0530, .0080))], 'metal')
        return
    m.rod((.945, 1.0745, 1.0750), (.0069, .0069, .0060), 'metal')
    m.rod((.945, 1.0695, 1.0705), (.0063, .0063, .0054), 'metal', y=-.0141)
    m.loft([ring(z, t, -.0222, .0088, 3) for z, t in ((1.0410, .0086), (1.0655, .0086))], 'metal')
    m.loft([[(x, y, z) for x, y in ((-.0012, .0080), (.0012, .0080), (.0012, .0080 + h), (-.0012, .0080 + h))] for z, h in ((1.0420, .0030), (1.0425, .0070), (1.0465, .0105), (1.0600, .0105), (1.0640, .0070), (1.0645, .0030))], 'metal')
    m.rod((1.0725, 1.0730, 1.0910, 1.0920), (.0088, .0096, .0096, .0086) if plug else (.0060, .0069, .0069, .0060), 'plug' if plug else 'metal')


def build(spec):
    """All fixed parts, with the color names of rifle_model.build() and `plug`, the orange end of a new replica."""
    m, real = Parts(), spec['make'] == 'real'
    thick = .019 if spec.get('pad') == 'rubber' else .004
    zs = np.unique(np.r_[STOCK[1:, 0], np.arange(.02, .754, .02), thick])
    zs = zs[zs >= thick]
    m.loft(slant([ring(z, *between(STOCK, z), 2.9 if z < .2 else 2.6) for z in zs]), 'stock')
    top, bottom, half = between(STOCK, thick)
    m.loft(slant([ring(z, top, bottom, half, 2.9, grow=g) for z, g in ((0., -.0015), (thick * .3, .0010), (thick * .92, .0010))]), 'pad')
    m.loft(slant([ring(z, top, bottom, half, 2.9, grow=.0007) for z in (thick * .92, thick + .0015)]), 'steel')
    upper = []
    for z in np.r_[GUARD[0, 0], np.arange(.56, .75, .02), BAND[0]]:
        seam, low, w = between(STOCK, z)
        r = ring(z, np.interp(z, *GUARD.T), low, w, 2.4, grow=.0003)
        r[:, 1] = np.maximum(r[:, 1], seam)
        upper.append(r)
    m.loft(upper, 'guard')
    for s in (-1, 1):  # the dark line between stock and handguard
        m.ribbon([(s * (between(STOCK, z)[2] * .992), between(STOCK, z)[0] - .0004, z) for z in np.linspace(.541, .750, 8)], .0014, .0012, 'dark', (0, 1., 0))
    m.loft([ring(z, *between(FRONT, z), 2.4) for z in np.linspace(BAND[1] - .001, END_BAND[0] + .001, 10)], 'guard')
    for (a, b), g in ((BAND, .0016), (END_BAND, .0012)):
        t, d, w = between(FRONT, b if a < .9 else a)
        if a < .9:
            t, d, w = max(t, .0170), min(d, -.0300), .0212
        m.loft([ring(z, t, d, w, 2.5, grow=q) for z, q in ((a, 0.), (a + .001, g), (b - .001, g), (b, 0.))], 'metal2')
    action(m)
    under(m, real)
    front(m, real, spec.get('plug'))
    swivel(m, .166, between(STOCK, .166)[1])
    swivel(m, .722, between(STOCK, .722)[1])
    swivel(m, .899, between(FRONT, .899)[1], .0110, .0170)
    if spec.get('tape'):
        for z0, z1 in ((.575, .613), (.850, .886)):
            m.loft([rm.outline(z, 'M1', .0016) for z in np.linspace(z0, z1, 8)], 'tape')
    if spec.get('bayonet'):
        rm.bayonet(m, rm.BAYONET[spec['bayonet']], *((-.0105, -.0145) if real else (-.0050, -.0145)))
    if spec.get('sling'):
        rm.sling(m, spec['sling'][1] == 'tight', kind='M1')
    V, F, M = m.done()
    return to_grip(V, spec), F, M
