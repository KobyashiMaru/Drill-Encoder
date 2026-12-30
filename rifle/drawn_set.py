"""A set of drawn pictures with detailed rifles for training: which pictures, drawing them, and their labels.

Every picture is made up on its own: place and light, movement and moment, direction, distance, and the setup and colors of the rifle.
Positions and movements come from simulation/ in the drill library, which is read and not changed.

usage: python drawn_set.py jobs NAME [--each 300] [--seed 1]     what to draw, in each of the 27 places
       python drawn_set.py draw NAME [--at-once 2]               draw it with Blender, goes on where it stopped
       python drawn_set.py labels NAME [--val 0.08]              YOLO pose data set: muzzle, bolt, butt. Prints what is in it
"""
import argparse
import collections
import json
import math
import os
import pathlib
import pickle
import random
import subprocess
import sys
from concurrent.futures import ThreadPoolExecutor

import numpy as np

from paths import LIB, WORK

SIM = LIB / 'simulation'
sys.path.insert(0, str(SIM))
sys.dont_write_bytecode = True
HERE = pathlib.Path(__file__).resolve().parent
BLENDER = os.environ.get('BLENDER', '/Applications/Blender.app/Contents/MacOS/Blender')
SPINS = ('front spin', 'overhead spin', 'toss and catch', 'spin while walking', 'whirl', 'side spin', 'behind the back', 'toss', 'low catch')
MUZZLE, BOLT, BUTT = 0, 1, 2
# How the rifle is rolled at the shoulder. There is no standard. Most people turn the trigger guard towards the neck (the owner, 2026-12-30);
# the shares are a guess.
SHOULDER = {'guard inwards': 62, 'guard outwards': 18, 'guard to the front': 10, 'guard to the back': 10}


def nrm(v):
    return v / max(np.linalg.norm(v), 1e-9)


# ---------------------------------------------------------------- the rifle
def setup(r):
    """One rifle: its maker, setup and colors, about as often as the owner's article names them."""
    pick = lambda **k: r.choices(list(k), list(k.values()))[0].replace('_', ' ')
    kind = pick(NGA=40, DA=30, DEMIL=30)
    stock = {'NGA': lambda: pick(white=30, black=22, brown=12, pink=6, sky_blue=6, mint=4, red=4, navy=4, purple=4, grey_swirl=4, green=2, yellow=2),
             'DA': lambda: pick(black=40, white=35, brown=25),
             'DEMIL': lambda: pick(walnut=34, dark_walnut=12, black=16, white=16, grey_swirl=12, red_swirl=4, red=3, navy=3)}[kind]()
    metal = pick(chrome=52, black=34, grey=11, gold=3) if kind == 'DEMIL' else pick(chrome=56, black=42, gold=2)
    s = dict(kind=kind, stock=stock, metal=metal, metal2=metal, sights=r.random() < {'NGA': .15, 'DA': .6, 'DEMIL': .55}[kind])
    if r.random() < .14:  # bands and bolt in another finish than the rest
        s['metal2'] = 'chrome' if metal != 'chrome' else 'black'
    if r.random() < .05:
        s['guard'] = r.choice(['white', 'black', 'pink', 'sky blue', 'navy'])
    s['bayonet'] = pick(long=30, short=9, none=61)
    if s['bayonet'] == 'none':
        s['bayonet'] = None
    s['grip'] = pick(black=55, white=25, wood=20)
    s['bolt'] = pick(none=52, closed=46, up=2) if s['bayonet'] else pick(closed=80, none=12, up=5, back=3)
    how = pick(tight=62, loose=16, none=22)
    s['sling'] = None if how == 'none' else (pick(white=64, tan=10, black=16, olive=5, red=3, blue=2), how)
    s['tassel'] = pick(yellow=17, gold=6, white=5, red=5, blue=3, green=1, none=63)
    s['tassel'] = None if s['tassel'] == 'none' else s['tassel']
    s['tape'] = pick(clear=24, black=20, white=8, red=3, blue=2, none=43)
    s['tape'] = None if s['tape'] == 'none' else s['tape']
    s['pad'] = 'rubber' if kind == 'DEMIL' and r.random() < .4 else 'metal'
    return s


# ---------------------------------------------------------------- how it is held
def holds():
    """The usual holds and where the sights point in them, in the frame of a person (x left, y back, z up).

    At the shoulder it is a table: one direction for each way of SHOULDER."""
    from moves import joints, stand
    back, up = np.array([0, 1., 0]), np.array([0, 0, 1.])
    left = np.array([1., 0, 0])
    at_right = {'guard inwards': -left, 'guard outwards': left, 'guard to the front': back, 'guard to the back': -back}
    at_left = dict(at_right, **{'guard inwards': left, 'guard outwards': -left})
    table = {'order': back, 'rest': back, 'present': back, 'port': np.array([-.78, 0, .62]), 'right': at_right, 'left': at_left, 'aim': up, 'rifle salute': at_right}
    return [(joints(stand(n)), v) for n, v in table.items()]


def sights(J, name, table, r, way):
    """Where the sights point: as in the nearest usual hold, give or take, and any way in a spin. And the way at the shoulder, if it is there."""
    z = nrm(J['muzzle'] - J['butt'])
    spin = name in SPINS
    if not spin:
        cost = [math.degrees(math.acos(np.clip(nrm(q['muzzle'] - q['butt']) @ z, -1, 1))) / 30 + np.linalg.norm((q['butt'] - q['pelvis']) - (J['butt'] - J['pelvis'])) / .3 for q, _ in table]
        i = int(np.argmin(cost))
        spin = cost[i] > 2.2
    up = np.array([r.gauss(0, 1) for _ in range(3)]) if spin else table[i][1]
    shoulder = isinstance(up, dict)
    up = up[way] if shoulder else up
    up = up - z * (up @ z)
    if np.linalg.norm(up) < .2:
        up = np.cross(z, [.3, .5, .8])
    up = nrm(up)
    a = math.radians(r.gauss(0, 9))
    return nrm(up * math.cos(a) + np.cross(z, up) * math.sin(a)), way if shoulder else None


def world(v, person, turn_only=False):
    a, s = math.radians(person['heading']), person['scale']
    R = np.array([[math.cos(a), -math.sin(a), 0], [math.sin(a), math.cos(a), 0], [0, 0, 1.]])
    return R @ v if turn_only else R @ (v * s) + [*person['at'], 0]


def ends(J, person, slide=0.):
    """Butt and muzzle in the place. The rifle keeps its length, people differ in size."""
    a, b = world(J['butt'], person), world(J['muzzle'], person)
    z, mid = nrm(b - a), (a + b) / 2
    return mid - z * (.55 + slide), mid + z * (.55 - slide)


def rifle_of(person, name, table, r, spec, glove, way, before=None, after=None):
    J, tags = person['J'], []
    a, b = ends(J, person)
    z, hands = nrm(b - a), []
    for s in 'lr':
        wrist, hand = world(J['wrist_' + s], person), world(J['hand_' + s], person)
        q = wrist + (hand - wrist) * .8
        along = (q - a) @ z
        off = np.linalg.norm(q - a - z * along)
        if off < .095 and .06 < along < 1.0:
            t = wrist - a - z * ((wrist - a) @ z)
            hands.append(dict(z=along, side=s, palm=q - a - z * along, toward=nrm(t if np.linalg.norm(t) > .015 else a + z * along - q), wrist=wrist, hand=hand, glove=glove, skin=person['skin']))
    slide, move = 0., np.zeros(3)
    if hands:  # the positions carry the rifle at the wrists: move it into the palms, and close the flat hands of the body
        move = np.mean([h['palm'] for h in hands], 0)
        J = person['J'] = dict(J)
        for h in hands:
            w = J['wrist_' + h['side']]
            J['hand_' + h['side']] = w - nrm(J['hand_' + h['side']] - w) * .02
            h['hand'], h['toward'] = world(J['hand_' + h['side']], person), nrm(h['wrist'] - (a + move + z * h['z']))
    near = [h for h in hands if abs(h['z'] - .384) < .17]
    if near and r.random() < .30:  # a hand on the bolt
        slide = near[0]['z'] - .384 - r.uniform(-.02, .02)
        slide = -slide
        tags.append('hand on bolt')
    a, b = (q + move for q in ends(J, person, slide))
    for h in hands:
        h['z'] = float(np.clip(h['z'] + slide, .05, 1.03))
    up, way = sights(J, name, table, r, way)
    if way:
        tags.append(way)
    out = dict(spec=spec, butt=a, muzzle=b, up=world(up, person, True), hands=hands, seed=r.randrange(10 ** 6), sag=r.uniform(.03, .11), spread=r.uniform(.7, 1.5), tags=tags)
    w = np.array([r.gauss(0, .12), r.gauss(0, .12), 0])
    if name in SPINS:
        grip = a + z * (hands[0]['z'] if hands else .5)
        ring = a + z * .98 - grip
        w = w + nrm(ring) * r.uniform(.5, 4.)
    out['swing'] = w
    if before is not None:
        p, q = ([e + move for e in ends(k, person, slide)] for k in (before, after))
        if max(np.linalg.norm(p[0] - q[0]), np.linalg.norm(p[1] - q[1])) > .006:
            out['before'], out['after'] = p, q
    return out


# ---------------------------------------------------------------- the picture
def frames(scene, env, count, seed):
    from groups import GROUPS
    from jobs import LOOKS, camera
    from moves import MOVES, STILL, joints, stand
    r, table, night = random.Random('%s %s' % (seed, scene)), holds(), 'night' in env
    looks = LOOKS + ['olive uniform', 'olive uniform', 'navy uniform', 'white uniform', 'black tee']
    with_rifle = [n for n in MOVES if 'butt' in joints(MOVES[n](.3)[0])]
    without = [n for n in MOVES if n not in with_rifle]
    stills = [n for n in STILL if 'butt' in joints(STILL[n]())]
    groups = [n for n in GROUPS]
    weight = [2.2 if n in SPINS else 2. if n == 'manual of arms' else 1. for n in with_rifle]

    def person(J, at=(0, 0), heading=0., look=None, s=None):
        return dict(J=J, at=at, heading=heading, look=look or r.choice(looks), scale=s or r.uniform(.93, 1.07), build=r.uniform(.9, 1.2), skin=r.randrange(4))

    def glove(p):
        return 'uniform' in p['look'] and r.random() < .6
    out = []
    for n in range(count):
        kind = r.choices(['move', 'still', 'group', 'exchange', 'ground', 'none'], [56, 15, 14, 5, 5, 5])[0]
        people, rifles, tags, name = [], [], [], kind
        hold = random.Random('hold %s %s %d' % (seed, scene, n))  # of its own, so that the rest of the picture does not depend on it
        way = lambda: hold.choices(list(SHOULDER), list(SHOULDER.values()))[0]
        team = way()  # a group does it the same way
        shutter = math.exp(r.uniform(math.log(1 / 100), math.log(1 / 24))) if night else math.exp(r.uniform(math.log(1 / 600), math.log(1 / 40)))
        far, high, shape, spec = math.exp(r.uniform(math.log(1.8), math.log(8.5))), r.choice([r.uniform(.3, .8), r.uniform(1., 1.7), r.uniform(1., 1.7), r.uniform(1.7, 2.8)]), r.choice(['tall', 'tall', 'wide']), setup(r)
        if kind in ('move', 'still'):
            if kind == 'move':
                name, t = r.choices(with_rifle, weight)[0], r.uniform(0, 3.3)
                J, b, a = (joints(MOVES[name](max(t + d, 0))[0]) for d in (0, -shutter / 2, shutter / 2))
                extra = MOVES[name](t)[1][2]
            else:
                name, extra = r.choice(stills), 0
                J, b, a = joints(STILL[name]()), None, None
            p = person(J, (r.uniform(-.4, .4), r.uniform(-.3, .3)), r.uniform(0, 360) + extra)
            if r.random() < .08:  # the rifle points at the camera, so that it looks short
                turns = np.arange(0, 360, 15)
                z = nrm(J['muzzle'] - J['butt'])
                best = max(turns, key=lambda q: abs(world(z, dict(p, heading=q), True)[1]))
                p['heading'] = float(best) + r.uniform(-8, 8)
                tags.append('towards the camera')
            people.append(p)
            if 'butt' in J:
                rifles.append(rifle_of(p, name, table, r, spec, glove(p), team, b if b and 'butt' in b else None, a if a and 'butt' in a else None))
            if r.random() < .15:  # one more behind
                m = r.choice(with_rifle)
                q = person(joints(MOVES[m](r.uniform(0, 3))[0]), (r.choice([-1, 1]) * r.uniform(.6, 1.8), r.uniform(.9, 2.2)), r.uniform(0, 360))
                people.append(q)
                rifles.append(rifle_of(q, m, table, r, setup(r), glove(q), way()))
        elif kind == 'group':
            name = r.choice(groups)
            g, T, shape, dist, high, _ = GROUPS[name]
            t, look, far, same = r.uniform(0, T), r.choice(looks), dist * r.uniform(.6, 1.15), r.random() < .8
            az, gl = r.uniform(-35, 35), r.random() < .6
            now, b, a = (g(max(t + d, 0)) for d in (0, -shutter / 2, shutter / 2))
            c, s = math.cos(math.radians(az)), math.sin(math.radians(az))
            for (q, at, hd), (qb, *_), (qa, *_) in zip(now, b, a):
                p = person(joints(q), (at[0] * c - at[1] * s, at[0] * s + at[1] * c), hd + az, look)
                people.append(p)
                if 'butt' in p['J']:
                    jb, ja = joints(qb), joints(qa)
                    rifles.append(rifle_of(p, name if 'spin' in name else 'hold', table, r, spec if same else setup(r), 'uniform' in look and gl, team if same else way(), jb if 'butt' in jb else None, ja if 'butt' in ja else None))
        elif kind == 'exchange':
            half, far = r.uniform(1., 1.9), max(far, 3.2)
            turn = r.choice([0, 0, 25, -25, 60])
            for s in (-1, 1):
                x, y = s * half * math.cos(math.radians(turn)), s * half * math.sin(math.radians(turn))
                people.append(person(joints(stand(r.choice(['forward', 'guard', 'forward']))), (x, y), (90 if s < 0 else -90) + turn + r.uniform(-8, 8)))
            for k in range(r.choice([1, 1, 2])):
                z = nrm(np.array([r.gauss(0, 1), r.gauss(0, .5), r.gauss(0, 1)]))
                mid = np.array([r.uniform(-.7, .7) * half, r.uniform(-.2, .2) + .5 * k, r.uniform(1.2, 2.2)])
                turn_by = math.radians(r.uniform(200, 720)) * shutter / 2
                side = nrm(np.cross(z, [0, 1., .1]))
                pair = [(mid - (z * math.cos(q) + side * math.sin(q)) * .55, mid + (z * math.cos(q) + side * math.sin(q)) * .55) for q in (0, -turn_by, turn_by)]
                rifles.append(dict(spec=spec if k == 0 or r.random() < .7 else setup(r), butt=pair[0][0], muzzle=pair[0][1], before=pair[1], after=pair[2], up=nrm(np.cross(z, [r.gauss(0, 1) for _ in range(3)])), hands=[], seed=r.randrange(10 ** 6), sag=r.uniform(.04, .12), spread=1.2, swing=z * r.uniform(.5, 3), tags=['nobody holds it']))
        elif kind == 'ground':
            name = r.choice(['on the floor', 'on the floor', 'stacked'])
            J = joints(stand(r.choice(['none', 'hips', 'guard'])))
            people.append(person(J, (r.uniform(-.9, .9), r.uniform(.5, 1.4)), r.uniform(0, 360)))
            far = min(far, 5.)
            if name == 'stacked':
                w0, lean = r.uniform(0, 360), r.uniform(.30, .42)
                for k in range(3):
                    w = math.radians(w0 + 120 * k)
                    out_ = np.array([math.cos(w), math.sin(w), 0])
                    foot, side = out_ * lean + [0, 0, .035], np.array([-math.sin(w), math.cos(w), 0]) * .03
                    z = nrm(np.array([0, 0, .98]) + side - foot)
                    rifles.append(dict(spec=spec, butt=foot, muzzle=foot + z * 1.1, up=out_, hands=[], tags=['nobody holds it']))
            else:
                for k in range(r.choice([1, 2, 3, 4])):
                    w = math.radians(r.gauss(0, 12) + (90 if r.random() < .3 else 0)) + (math.pi if r.random() < .5 else 0)
                    z = np.array([math.cos(w), math.sin(w), .012])
                    mid, side = np.array([r.uniform(-.3, .3), -.35 + .28 * k, .034]), r.choice([-1, 1])
                    rifles.append(dict(spec=spec if r.random() < .6 else setup(r), butt=mid - z * .55, muzzle=mid + z * .55, up=side * np.array([-z[1], z[0], .06]), hands=[], tags=['nobody holds it']))
            for q in rifles:
                q.update(seed=r.randrange(10 ** 6), sag=.02, spread=1., swing=np.zeros(3))
                q['spec'] = dict(q['spec'], tassel=None if name != 'stacked' else q['spec']['tassel'], sling=q['spec']['sling'] and (q['spec']['sling'][0], 'tight'))
        else:
            name = r.choice(without)
            people.append(person(joints(MOVES[name](r.uniform(0, 3))[0]), (r.uniform(-.5, .5), r.uniform(-.3, .3)), r.uniform(0, 360)))
        if env.startswith('room'):
            far = min(far, 4.2)
        yaw, low = r.gauss(0, 3.5), .95 if kind != 'ground' else r.uniform(.3, .7)
        if kind in ('move', 'still') and r.random() < .13:  # an end of the rifle leaves the picture
            yaw = r.choice([-1, 1]) * r.uniform(13, 24)
            tags.append('cut off')
        c = camera(0, far, high, low + r.uniform(-.2, .2), 'tall', roll=r.gauss(0, 2.5), yaw=yaw, pitch=r.gauss(0, 2.), f=960)
        c['size'] = (960, 1280) if shape == 'tall' else (1280, 960)
        for i, q in enumerate(rifles):
            q['id'] = i
        out.append(dict(light=r.gauss(-1.7, .8) if night else r.gauss(0, .45), id='r%s_%02d_%04d' % (seed, scene, n), name=name, people=people, rifles=rifles, cam=c, tags=tags + [kind]))
    return out


def jobs(args):
    from jobs import crowd
    from wjobs import SC
    folder = WORK / 'drawn' / args.name
    folder.mkdir(parents=True, exist_ok=True)
    for i, (place, light) in enumerate(SC):
        env = ' '.join(x for x in (place, light) if x)
        f = frames(i, env, args.each, args.seed)
        pickle.dump(dict(env=env, frames=f, crowd=crowd()), open(folder / ('job_%02d.pkl' % i), 'wb'))
    print('%d places, %d pictures each, in %s' % (len(SC), args.each, folder))


def draw(args):
    folder = WORK / 'drawn' / args.name

    def one(job):
        log = job.with_suffix('.log')
        with open(log, 'w') as o:
            subprocess.run([BLENDER, '-b', '--factory-startup', '-P', str(HERE / 'draw.py'), '--', str(job), str(folder / 'pictures'), '0', '1'], stdout=o, stderr=subprocess.STDOUT)
        text = log.read_text()
        print(job.stem, next((q for q in reversed(text.splitlines()) if q.startswith('DONE')), 'FAILED, see %s' % log), flush=True)
    with ThreadPoolExecutor(args.at_once) as ex:
        list(ex.map(one, sorted(folder.glob('job_*.pkl'))))


# ---------------------------------------------------------------- labels
def lines_of(p):
    """YOLO pose lines by the marking rules of the plan: 2 = seen, 1 = hidden or smeared but known, 0 = outside the picture."""
    (w, h), lines, kept = p['size'], [], []
    for q in p['rifles']:
        pts = q['points']
        inside = [None not in u and 0 <= u[0] < w and 0 <= u[1] < h for u in pts]
        if not (inside[MUZZLE] or inside[BOLT]) or q['seen'] < .12:
            continue
        known = [u for u in pts if None not in u]
        pad = .015 * max(w, h)
        x0, x1 = max(min(u[0] for u in known) - pad, 0), min(max(u[0] for u in known) + pad, w)
        y0, y1 = max(min(u[1] for u in known) - pad, 0), min(max(u[1] for u in known) + pad, h)
        smear = q['smear'] or [0, 0, 0]
        row = ['0'] + ['%.6f' % v for v in ((x0 + x1) / 2 / w, (y0 + y1) / 2 / h, (x1 - x0) / w, (y1 - y0) / h)]
        for u, ok, hid, sm in zip(pts, inside, q['hidden'], smear):
            row += ['%.6f' % (u[0] / w), '%.6f' % (u[1] / h), '1' if hid or sm > 12 else '2'] if ok else ['0', '0', '0']
        lines.append(' '.join(row))
        kept.append(dict(q, inside=inside, smear=smear))
    return lines, kept


def labels(args):
    folder = WORK / 'drawn' / args.name
    pictures, count, n = folder / 'pictures', collections.defaultdict(collections.Counter), collections.Counter()
    for part in ('train', 'val'):
        for sub in ('images', 'labels'):
            (folder / sub / part).mkdir(parents=True, exist_ok=True)
            for old in (folder / sub / part).iterdir():  # links and labels of an earlier run, never a picture
                if old.is_symlink() or old.suffix == '.txt':
                    old.unlink()
    for f in sorted(pictures.glob('*.json')):
        p = json.loads(f.read_text())
        part = 'val' if random.Random(f.stem).random() < args.val else 'train'  # by name, so it stays when pictures are added
        lines, kept = lines_of(p)
        n[part, 'pictures'] += 1
        n[part, 'rifles'] += len(lines)
        n[part, 'without a rifle'] += not lines
        link = folder / 'images' / part / (f.stem + '.jpg')
        link.symlink_to(os.path.relpath(f.with_suffix('.jpg'), link.parent))
        (folder / 'labels' / part / (f.stem + '.txt')).write_text(''.join(q + '\n' for q in lines))
        for q in kept:
            s = q['spec']
            count['rifle'][s['kind']] += 1
            count['setup'][('bayonet' if s['bayonet'] else 'no bayonet') + (', boltless' if s['bolt'] == 'none' else ', bolt')] += 1
            count['stock'][s['stock']] += 1
            count['metal'][s['metal']] += 1
            count['sling'][' '.join(s['sling']) if s['sling'] else 'none'] += 1
            count['tassel'][s['tassel'] or 'none'] += 1
            for i, point in enumerate(('muzzle', 'bolt', 'butt')):
                count[point]['outside' if not q['inside'][i] else 'hidden' if q['hidden'][i] else 'smeared' if q['smear'][i] > 12 else 'seen'] += 1
            for t in q['tags'] + p['tags']:
                count['case'][t] += 1
            count['case']['bolt open'] += s['bolt'] in ('up', 'back')
    # without a path, Ultralytics looks next to this file, so the folder can move to another computer
    (folder / 'data.yaml').write_text('train: images/train\nval: images/val\nkpt_shape: [3, 3]\nflip_idx: [0, 1, 2]\nnames:\n  0: rifle\n')
    print({' '.join(k): v for k, v in n.items()})
    for k, v in count.items():
        print('%-7s' % k, ', '.join('%s %d' % q for q in v.most_common()))


def main():
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument('do', choices=('jobs', 'draw', 'labels'))
    ap.add_argument('name')
    ap.add_argument('--each', type=int, default=300)
    ap.add_argument('--seed', type=int, default=1)
    ap.add_argument('--at-once', type=int, default=2)
    ap.add_argument('--val', type=float, default=.08)
    args = ap.parse_args()
    {'jobs': jobs, 'draw': draw, 'labels': labels}[args.do](args)


if __name__ == '__main__':
    main()
