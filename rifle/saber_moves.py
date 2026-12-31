"""How a saber is held, spun and marched with, and how its tassel hangs or flies. Used by drawn_set.py.

The holds follow public videos of student teams in Taiwan (the saber leaders of a rifle team, and saber groups): at the shoulder, point to
the ground, hilt at the face, straight up, two people crossing blades, and spins of one hand. Only a few frames were looked at, so the
shares are a guess.
"""
import math

import numpy as np

from moves import FEET, HANG, arms_mix, frame, joints, march, smooth, v3

HIP = ('ik', (.21, .03, .05), (1, -.6, .1))
CASE = ('ik', (.23, .02, -.06), (1, -.5, -.2))  # the left hand holds the scabbard
BACK = ('ik', (.05, -.17, .02), (1, -.8, 0))
DOWN = (.35, -.35, -1)
# right hand (left, forward, up from the hips), its elbow, direction of the blade, direction of the back of the blade, how often
HOLDS = {
    'saber at the shoulder': ((-.25, .15, .03), (.4, -.8, -.4), (.02, -.14, 1), (0, -1, -.14), 22),
    'saber down': ((-.25, .12, -.03), (.5, -1, 0), (-.06, .62, -.78), (0, .78, .62), 16),
    'saber down to the side': ((-.36, .14, .00), (.6, -1, 0), (-.45, .35, -.82), (-.5, .6, .5), 8),
    'hilt at the face': ((-.04, .23, .56), (.8, .1, -.8), (0, .06, 1), (0, -1, .06), 14),
    'saber forward': ((-.16, .52, .46), (.3, -.2, -1), (.02, .96, .22), (0, -.22, .96), 9),
    'saber up': ((-.22, .14, 1.02), (1, -.3, 0), (.14, .16, 1), (0, -1, .16), 10),
    'saber high in front': ((-.15, .42, .80), (.8, 0, -.6), (.10, .62, .78), (0, -.78, .62), 8),
    'saber to the side': ((-.68, .10, .50), (.3, -.5, -1), (-.55, .05, .85), (.85, 0, .55), 6),
    'point on the floor': ((-.02, .30, -.02), (.7, -.5, -.3), (0, .03, -1), (0, 1, .03), 7)}
SPINS = {'saber spin in front': 30, 'saber spin at the side': 26, 'saber spin overhead': 16, 'saber figure eight': 20, 'saber toss': 8}


def nrm(v):
    return np.asarray(v, float) / max(np.linalg.norm(v), 1e-9)


def spin(name, t, fast):
    """Right hand, elbow, blade, back of the blade."""
    w = 2 * math.pi * t * fast
    c, s = math.cos(w), math.sin(w)
    if name == 'saber spin in front':
        return (-.14, .46, .40), (1, -.2, -.35), (c, .12, s), (-s, 0, c)
    if name == 'saber spin at the side':
        return (-.40, .26, .26), DOWN, (-.10, c, s), (0, -s, c)
    if name == 'saber spin overhead':
        return (-.14, .10, 1.02), (1, -.3, 0), (c, s, .10), (-s, c, 0)
    if name == 'saber figure eight':  # from one side of the body to the other
        side = math.sin(w / 2)
        yaw = .55 * side
        f = np.array([math.sin(yaw), math.cos(yaw), 0])
        return (-.16 + .20 * side, .40, .30 + .06 * math.sin(w)), (1, -.2, -.6), f * c + [0, 0, s], -f * s + [0, 0, c]
    return (-.14, .36, .92), (1, -.2, -.35), (c, .1, s), (-s, 0, c)  # toss


def pose(name, t, legs, fast=1., left=None, blade_long=.71):
    """The person at the moment t, with where the saber is in the frame of the trunk."""
    if legs == 'march':
        p, way = march(t, 'none')
    elif legs == 'in place':
        p, way = march(t, 'none', S=0, lift=.15)
    else:
        p, way = dict(pel=(0, 0, .905), feet=[(.15, 0, .10, 14, 0), (-.15, 0, .10, 14, 0)] if legs == 'apart' else FEET, arms=[HANG, HANG]), (0, 0, 0)
        if legs == 'step':
            p.update(pel=(0, .05, .87), feet=[(.11, .36, .10, 8, 0), (-.11, -.30, .12, 25, 20)])
        if legs == 'kneel':
            p.update(pel=(0, 0, .50), feet=[(.10, .36, .10, 8, 0), (-.10, -.42, .13, 0, 70)], knees=((.1, 1, .5), (-.02, 1, -.6)))
    if isinstance(name, tuple):  # on the way from one hold to another
        (a, b, start), k = name, 0.
        k = smooth((t - start) / .45)
        A, B = HOLDS[a], HOLDS[b]
        hand = arms_mix([('ik', A[0], A[1])], [('ik', B[0], B[1])], k)[0]
        m, n = np.array(A[2], float), np.array(B[2], float)
        blade = nrm(nrm(m) * (1 - k) + nrm(n) * k + np.array([0, .25, 0]) * k * (1 - k) * 4)
        back = nrm(A[3]) * (1 - k) + nrm(B[3]) * k + np.array([0, 0, .02])
    elif name in SPINS:
        where, elbow, blade, back = spin(name, t, fast)
        hand = ('ik', where, elbow)
    else:
        where, elbow, blade, back, _ = HOLDS[name]
        if name == 'point on the floor':
            where = (*where[:2], blade_long - .815)
        hand = ('ik', where, elbow)
    arm = p['arms'][0] if left is None else left
    if name == 'point on the floor':
        arm = ('ik', (.03, .29, blade_long - .775), (.7, -.5, -.3))
    p['arms'] = [arm, hand]
    return p, way, (blade, back)


def body(p, saber):
    """Joints of the person, and the directions of the saber in the frame of the person."""
    J, A = joints(p), frame(p)
    return J, *(A @ v3(*nrm(v)) for v in saber)


def other_hand(J, *vectors):
    """The same person with the saber in the left hand."""
    flip = np.array([-1., 1, 1])
    swap = {'_l': '_r', '_r': '_l'}
    return {k[:-2] + swap[k[-2:]] if k[-2:] in swap else k: v * flip for k, v in J.items()}, *(v * flip for v in vectors)


def tassel_way(r, blade, back, axis, speed, style, tie='end', n=16):
    """Directions of the tassel from where it is tied to the ends of its threads, in the world. It hangs, or it flies behind the turning saber.

    axis, speed: how the saber turns, in degrees a second. style: 'hang', or 'fly' for the moves in which it is thrown along with the saber."""
    down = np.array([0, 0, -1.])
    s = np.linspace(0, 1, n)[:, None]
    if axis is None or abs(speed) < 150:
        if style == 'fly':  # thrown by the move just before
            side = nrm([r.gauss(0, 1), r.gauss(0, 1), r.gauss(.4, .6)])
            return down * (.25 + .9 * s) + side * r.uniform(.9, 1.8) * (1 - .35 * s)
        side = np.array([r.gauss(0, .10), r.gauss(0, .10), 0])
        if tie == 'bow':
            return down + side * (1 + s) + nrm(-np.asarray(back) + [0, 0, .2]) * np.exp(-9 * s) * r.uniform(.4, 1.1)
        over = max(0., float(nrm(blade) @ down))  # a blade that points down: the tassel falls over the end of the handle and hangs beside the hand
        start = nrm(-np.asarray(blade) * (1 - .8 * over) + np.cross(back, blade) * r.choice((-1, 1)) * over)
        return down * (1 - .9 * over * np.exp(-7 * s)) + side * (1 + s) + start * np.exp(-7 * s) * (r.uniform(.4, .9) + 1.4 * over)
    axis = nrm(axis) * math.copysign(1, speed)
    if tie == 'bow':
        out = nrm(-np.asarray(back) * .064 - np.asarray(blade) * r.uniform(-.02, .05))  # from the hand to the bow
    else:
        out = nrm(-np.asarray(blade) * .084 + np.asarray(back) * r.uniform(-.02, .02))  # from the hand to the end of the handle
    lag, bend = math.radians(r.uniform(5, 60)), math.radians(r.uniform(20, 130))
    a = -(lag + bend * s)
    out = out - axis * (out @ axis)
    way = out * np.cos(a) + np.cross(axis, out) * np.sin(a)
    heavy = np.clip(420 / abs(speed), .10, .8) * r.uniform(.5, 1.2)
    return way + down * heavy + axis * r.gauss(0, .16) + 0 * s
