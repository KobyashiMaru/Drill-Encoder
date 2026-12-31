"""The drawn rifle of Taiwanese student drill teams, part by part. The frame is that of rifle_model.py, whose tools it uses.

It has one long stock instead of a lower and an upper one, a short metal part on top, and a metal front end. Drawn after shop pictures
(https://biggo.com.tw/s/儀隊禮槍), about 1% to 2% exact along the rifle. Two stocks: 'straight', and 'pistol' with the grip of an M1.
Two metal parts: 'M1', and 'bolt' with a bolt handle like the 1903.
"""
import math

import numpy as np

import rifle_model as rm
from rifle_model import Parts, between, curve, ring, to_grip

METAL, END = (.335, .470), .973  # the metal part on top, and where the stock ends
BAND = (.785, .798)
# z, top, bottom, half width of the stock
FRONT = [(.3340, .0000, -.0490, .0205), (.3345, -.0040, -.0490, .0206), (.4700, -.0040, -.0450, .0225), (.4705, .0145, -.0450, .0225), (.550, .0150, -.0420, .0225),
         (.745, .0140, -.0340, .0200), (.900, .0130, -.0270, .0180), (END, .0125, -.0230, .0170)]
STOCK = {
    'straight': np.array([(.000, -.0100, -.1040, .0190), (.005, -.0090, -.1050, .0205), (.060, -.0100, -.1000, .0205), (.120, -.0120, -.0900, .0200), (.180, -.0140, -.0740, .0190),
                          (.230, -.0130, -.0600, .0182), (.265, -.0100, -.0510, .0180), (.300, -.0040, -.0480, .0190)] + FRONT),
    'pistol': np.array([(.000, -.0380, -.1480, .0195), (.005, -.0370, -.1500, .0210), (.030, -.0360, -.1490, .0212), (.101, -.0320, -.1280, .0210), (.181, -.0270, -.1000, .0205), (.221, -.0255, -.0890, .0203),
                        (.252, -.0300, -.0935, .0198), (.271, -.0250, -.0830, .0198), (.292, -.0160, -.0660, .0203), (.312, -.0080, -.0570, .0208)] + FRONT)}
for name, table in STOCK.items():  # as a hand feels it, with the metal part, and the metal front end
    rm.SHAPES[name] = np.array([(z, max(t, .012) if METAL[0] <= z <= METAL[1] else t, b, h) for z, t, b, h in table] + [(1.008, .0120, -.0230, .0165), (1.012, .0085, -.0215, .0088), (1.100, .0085, -.0215, .0088)])
    rm.MARKS[name] = ((0, 0, END), (0, 0, sum(METAL) / 2), (0, (table[0, 1] + table[0, 2]) / 2, -.003))
rm.SLINGS['straight'] = (0, -.1120, .118), (0, -.0520, .779)
rm.SLINGS['pistol'] = (0, -.1420, .118), (0, -.0520, .779)


def loop(c, a, b, n=16):
    return [np.asarray(c) + np.asarray(a) * math.cos(w) + np.asarray(b) * math.sin(w) for w in np.linspace(0, 2 * np.pi, n, endpoint=False)]


def action(m, spec):
    """The metal part on top. It lies in a cut of the stock."""
    a, b = METAL
    m.loft([ring(z, .0020, -.0080, w, 7) for z, w in ((a, .0150), (a + .002, .0168), (b - .002, .0168), (b, .0160))], 'metal')
    if spec['bolt'] == 'M1':
        m.loft([ring(z, t, -.0050, w, 6) for z, t, w in ((a, .0100, .0140), (a + .003, .0145, .0162), (.358, .0150, .0165), (.362, .0060, .0165))], 'metal')
        m.loft([ring(z, t, .0100, .0095, 5) for z, t in ((.3370, .0190), (.3400, .0225), (.3520, .0225), (.3560, .0160))], 'metal')
        for s in (-1, 1):
            m.loft([np.stack([np.full(14, s * x), .0085 + r * np.cos(w), .3480 + r * np.sin(w)], 1) for w in (np.linspace(0, 2 * np.pi, 14, endpoint=False),) for x, r in ((.0150, .0080), (.0215, .0084), (.0230, .0072))], 'metal')
        for s in (-1, 1):
            m.loft([ring(z, t, -.0060, .0040, 6) + [s * .0128, 0, 0] for z, t in ((.360, .0110), (.430, .0125), (.462, .0165), (b, .0165))], 'metal')
        m.box((0, .0022, .4120), (.0200, .0020, .0980), 'dark')
        m.rod((.366, .369, .440, .446), (.0060, .0078, .0078, .0060), 'metal2', y=.0030)
        m.loft([ring(z, t, -.0060, w, 5) for z, t, w in ((.4560, .0150, .0160), (.4590, .0175, .0170), (b - .001, .0175, .0170), (b, .0160, .0160))], 'metal')
        m.box((-.0235, -.0020, .4200), (.0140, .0080, .0120), 'metal2')
        return
    m.rod((a, a + .003, .3800, .3830), (.0135, .0158, .0158, .0140), 'metal')
    m.rod((.4440, .4470, b - .003, b), (.0150, .0168, .0168, .0155), 'metal')
    for s in (-1, 1):
        m.box((s * .0122, .0045, .4130), (.0080, .0150, .0680), 'metal')
    if spec['bolt'] == 'none':
        m.box((0, .0022, .4130), (.0150, .0020, .0640), 'dark')
        m.rod((a - .0006, a), (.0095, .0095), 'dark')
        return
    m.rod((.3240, .3260, .3360, .3380, .4440, .4460), (.0060, .0092, .0092, .0078, .0078, .0060), 'metal2', y=.0020)
    lift, back = rm.bolt_place(spec)
    arm = rm.turn([(-.0100, .0020, .3500), (-.0190, -.0010, .3500), (-.0290, -.0080, .3490), (-.0360, -.0180, .3470), (-.0390, -.0260, .3450)], lift) - [0, 0, back]
    m.tube(curve(arm, 1), np.interp(np.linspace(0, 1, 8), np.linspace(0, 1, 5), (.0066, .0062, .0052, .0046, .0048)), 'metal2', 12)
    m.ball(rm.turn([-.0400, -.0310, .3440], lift) - [0, 0, back], .0090, 'metal2')


def front(m, plug):
    """The metal front end: a sleeve on the stock with a lug and a ring below, then two tubes, one above the other, and the front sight."""
    m.loft([ring(z, t, d, w, p) for z, t, d, w, p in ((END - .006, .0130, -.0236, .0174, 2.6), (END - .005, .0145, -.0252, .0188, 2.6), (END + .004, .0145, -.0252, .0186, 3.), (1.0060, .0135, -.0245, .0172, 3.4), (1.0120, .0115, -.0225, .0130, 3.))], 'metal')
    for s in (-1, 1):
        m.tube([(s * .0165, -.0040, .9930), (s * .0192, -.0040, .9930)], .0052, 'metal', 12)
    m.loft([[(x, y, z) for x, y in ((-.0042, -.0230), (.0042, -.0230), (.0042, low), (-.0042, low))] for z, low in ((.9760, -.0340), (.9900, -.0370), (1.0060, -.0390), (1.0180, -.0330), (1.0240, -.0250))], 'metal')
    m.tube(loop((0, -.0410, .9800), (.0070, 0, 0), (0, -.0070, 0)), .0015, 'steel', 6, True)
    m.rod((1.0080, 1.0840, 1.0850), (.0080, .0076, .0070), 'metal')
    m.rod((1.0080, 1.0640, 1.0660), (.0066, .0066, .0050), 'metal', y=-.0150)
    m.loft([ring(z, .0095, -.0215, .0092, 3) for z in (1.0560, 1.0660)], 'metal')
    m.loft([[(x, y, z) for x, y in ((-.0016, .0060), (.0016, .0060), (.0014, .0060 + h), (-.0014, .0060 + h))] for z, h in ((1.0640, .0040), (1.0700, .0130), (1.0780, .0140), (1.0820, .0050))], 'metal')
    m.rod((1.0820, 1.0830, 1.0990, 1.1000), (.0085, .0094, .0094, .0084), 'cap' if plug else 'metal')


def sling(m, spec):
    """'cord': two thin white cords with a knot near the butt. 'tight': a flat strap."""
    a, b = (np.array(q, float) for q in rm.SLINGS[spec['shape']])
    under = -.0935 if spec['shape'] == 'straight' else -.1080
    path = [a, (0, under, .340), (0, under + .001, .385), b]
    if spec['sling'][1] == 'tight':
        m.ribbon(path, .0310, .0034, 'sling')
        for z in (.200, .680):
            y = np.interp(z, [q[2] for q in path], [q[1] for q in path])
            m.ribbon([(0, y - .001, z - .010), (0, y - .001, z + .010)], .0370, .0066, 'buckle')
        return
    for x, sag in ((-.0050, .000), (.0050, -.012)):
        m.tube(curve([np.array(q, float) + [x, sag * k, 0] for q, k in zip(path, (0, 1, 1, 0))], 2), .0024, 'sling', 6)
    for z in (.150, .165):
        m.ball((0, np.interp(z, [q[2] for q in path], [q[1] for q in path]), z), .0085, 'sling', 8)
    m.tube([(.004, a[1] - .006, .160), (.010, a[1] - .030, .170), (.006, a[1] - .050, .165)], .0022, 'sling', 6)


def build(spec):
    """All fixed parts, with the color names of rifle_model.build() and `cap`, the dark end of the barrel."""
    m, table = Parts(), STOCK[spec['shape']]
    zs = np.unique(np.r_[table[:, 0], np.arange(.02, .33, .02), np.arange(.49, .97, .03)])
    m.loft([ring(z, *between(table, z), 2.8 if z < .2 else 2.5) for z in zs], 'stock')
    m.loft([ring(z, *between(table, 0.), 2.8, grow=g) for z, g in ((-.0045, -.0010), (-.0035, .0012), (.0020, .0012))], 'pad')
    t, d, w = between(table, sum(BAND) / 2)
    m.loft([ring(z, t, d, w, 2.5, grow=g) for z, g in ((BAND[0], .0002), (BAND[0] + .001, .0020), (BAND[1] - .001, .0020), (BAND[1], .0002))], 'metal2')
    m.box((0, d - .0040, .7915), (.0120, .0080, .0090), 'metal2')
    m.tube(loop((0, d - .0130, .785), (.0150 if spec.get('sling') else .0100, 0, 0), (0, -.0070, -.0060)), .0017, 'steel', 6, True)
    low = between(table, .115)[1]
    m.box((0, low - .0010, .1150), (.0140, .0060, .0260), 'metal2')
    m.tube(loop((0, low - .0120, .1170), (.0150, 0, 0), (0, -.0085, .0040)), .0017, 'steel', 6, True)
    action(m, spec)
    under = lambda z, more=0.: np.array([0, between(table, z)[1] - more, z])
    m.ribbon([under(z, .0005) for z in (.318, .345, .372, .400)], .0130, .0024, 'metal')
    m.tube(curve([under(.330), (0, -.0660, .3290), (0, -.0800, .3370), (0, -.0850, .3530), (0, -.0800, .3690), (0, -.0660, .3770), under(.376)]), .0024, 'metal', 8)
    m.tube(curve([under(.350), (0, -.0620, .3480), (0, -.0700, .3510)], 1), .0026, 'metal', 8)
    front(m, spec.get('plug'))
    if spec.get('tape'):
        for z0, z1 in ((.500, .538), (.918, .952)):
            m.loft([rm.outline(z, spec['shape'], .0016) for z in np.linspace(z0, z1, 6)], 'tape')
    if spec.get('bayonet'):
        rm.bayonet(m, rm.BAYONET[spec['bayonet']], -.0120, -.0300)
    if spec.get('sling') and spec['sling'][1] != 'loose':
        sling(m, spec)
    V, F, M = m.done()
    return to_grip(V, spec), F, M
