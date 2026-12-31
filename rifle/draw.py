"""Runs inside Blender: draws the pictures of a job file of drawn_jobs.py, with detailed rifles and sabers, and writes the 3 points of each rifle and the 2 of each saber.

People and places come from simulation/wrender.py in the drill library, which is read and not changed. The rifles come from rifle_model.py,
m1_model.py and student_model.py, the sabers from saber_model.py.

usage: Blender -b --factory-startup -P draw.py -- JOB OUTPUT PART PARTS
"""
import json
import math
import os
import pathlib
import pickle
import sys
import time

import bpy
import numpy as np
from mathutils import Matrix, Vector

HERE = pathlib.Path(__file__).resolve().parent
sys.path.insert(0, str(HERE))
sys.dont_write_bytecode = True
import m1_model  # noqa: E402
import rifle_model as rm  # noqa: E402
import saber_model  # noqa: E402
import student_model  # noqa: E402
from paths import LIB  # noqa: E402

JOB, OUT, PART, PARTS = sys.argv[sys.argv.index('--') + 1:][:4]
PART, PARTS = int(PART), int(PARTS)
# the bodies and places: everything in wrender.py above its part that makes the pictures
exec((LIB / 'simulation' / 'wrender.py').read_text().split('# ' + '-' * 64 + ' pictures')[0])  # noqa: S102

LOOK.update({  # noqa: F821
    'olive uniform': dict(shirt=(.060, .052, .030), sleeve=1.95, trousers=(.050, .044, .026), hat='beret', hatc=(.012, .014, .012), stripe=(.45, .03, .02), belt=(.6, .6, .55), width=1.08),
    'navy uniform': dict(shirt=(.012, .018, .050), sleeve=1.95, trousers=(.014, .020, .055), hat='beret', hatc=(.01, .012, .03), stripe=(.55, .55, .5), belt=(.75, .75, .75), width=1.08),
    'white uniform': dict(shirt=(.74, .74, .72), sleeve=1.95, trousers=(.72, .72, .70), hat='beret', hatc=(.7, .7, .68), belt=(.75, .75, .75), width=1.05),
    'black tee': dict(shirt=(.016, .016, .018), sleeve=.62, trousers=(.016, .016, .018), hat=None, width=1.0)})

STOCKS = {  # color, roughness, kind of surface
    'white': ((.72, .72, .69), .48, 'dirt'), 'black': ((.018, .018, .020), .50, 'plain'), 'brown': ((.105, .048, .022), .50, 'plain'),
    'walnut': ((.155, .055, .020), .24, 'grain'), 'honey': ((.330, .135, .042), .26, 'grain'), 'dark walnut': ((.060, .022, .010), .22, 'grain'), 'pink': ((.80, .42, .50), .48, 'dirt'), 'sky blue': ((.33, .58, .78), .48, 'dirt'),
    'grey swirl': ((.115, .150, .185), .42, 'swirl'), 'red': ((.42, .022, .022), .40, 'plain'), 'navy': ((.018, .035, .150), .42, 'plain'), 'purple': ((.16, .05, .30), .42, 'plain'),
    'mint': ((.38, .70, .55), .48, 'dirt'), 'green': ((.030, .110, .050), .46, 'plain'), 'yellow': ((.78, .52, .05), .44, 'plain'), 'red swirl': ((.30, .040, .040), .40, 'swirl'),
    'blue': ((.012, .045, .42), .30, 'plain'), 'copper': ((.62, .20, .07), .42, 'swirl'), 'teal': ((.020, .10, .16), .42, 'swirl'), 'silver': ((.50, .50, .50), .46, 'swirl'), 'peridot': ((.42, .40, .06), .44, 'swirl'), 'bubblegum': ((.75, .16, .16), .44, 'swirl')}
STRAPS = {'white': (.74, .74, .71), 'tan': (.36, .31, .24), 'black': (.018, .018, .020), 'olive': (.085, .085, .045), 'red': (.45, .03, .03), 'blue': (.03, .08, .36)}
TASSELS = {'yellow': (.78, .47, .03), 'gold': (.55, .30, .03), 'white': (.76, .76, .73), 'red': (.55, .02, .02), 'blue': (.03, .08, .45), 'green': (.03, .25, .08), 'black': (.014, .014, .015), 'pink': (.80, .20, .38), 'purple': (.20, .04, .36)}
TAPES = {'clear': (.62, .64, .60), 'white': (.76, .76, .74), 'black': (.014, .014, .015), 'red': (.45, .03, .03), 'blue': (.03, .08, .38)}
CASES = {'black': (.016, .016, .018), 'white': (.74, .74, .72), 'brown': (.075, .028, .014), 'red': (.40, .02, .02)}
METALS = {'chrome': ((.86, .87, .88), .12, 1.), 'black': ((.022, .022, .024), .36, .35), 'grey': ((.075, .078, .080), .46, .75), 'gold': ((.80, .52, .16), .16, 1.)}


def mirror(m, n, l, b, color):
    """Polished metal shows dark ground below, a bright edge and the sky above. Without this it reflects one flat color and vanishes."""
    at = n.new('ShaderNodeTexCoord')
    split = n.new('ShaderNodeSeparateXYZ')
    noise = n.new('ShaderNodeTexNoise')
    noise.inputs['Scale'].default_value = 2.2
    l.new(at.outputs['Reflection'], split.inputs[0])
    l.new(at.outputs['Reflection'], noise.inputs['Vector'])
    add = n.new('ShaderNodeMath')
    add.operation = 'MULTIPLY_ADD'
    add.inputs[1].default_value = .9
    l.new(noise.outputs[0], add.inputs[0])
    l.new(split.outputs['Z'], add.inputs[2])
    ramp = n.new('ShaderNodeValToRGB')
    half = n.new('ShaderNodeMath')
    half.operation = 'MULTIPLY_ADD'
    half.inputs[1].default_value, half.inputs[2].default_value = .4, .32
    l.new(add.outputs[0], half.inputs[0])
    l.new(half.outputs[0], ramp.inputs[0])
    c, e = np.array(color), ramp.color_ramp.elements
    e[0].position, e[1].position = .18, .98
    e[0].color, e[1].color = (*c * .10, 1), (*c * .80, 1)
    for at_, share in ((.42, .16), (.50, 1.), (.62, .95), (.78, .55)):
        q = e.new(at_)
        q.color = (*np.clip(c * share, 0, 1), 1)
    l.new(ramp.outputs[0], b.inputs['Base Color'])


def surface(name, color, rough, metal=0., kind='plain', bump=0.):
    m = bpy.data.materials.get(name)
    if m:
        return m
    m = bpy.data.materials.new(name)
    m.use_nodes = True
    n, l = m.node_tree.nodes, m.node_tree.links
    b = next(x for x in n if x.type == 'BSDF_PRINCIPLED')
    b.inputs['Metallic'].default_value = metal
    b.inputs['Roughness'].default_value = rough
    b.inputs['Base Color'].default_value = (*color, 1)
    if metal > .9:
        mirror(m, n, l, b, color)
        return m
    if kind == 'plain' and not bump:
        return m
    at = n.new('ShaderNodeAttribute')
    at.attribute_name = 'loc'
    size = n.new('ShaderNodeVectorMath')
    size.operation = 'MULTIPLY'
    size.inputs[1].default_value = {'grain': (60, 60, 5), 'swirl': (9, 9, 5), 'dirt': (22, 22, 14), 'cloth': (420, 420, 420), 'plain': (40, 40, 40)}[kind]
    l.new(at.outputs['Vector'], size.inputs[0])
    noise = n.new('ShaderNodeTexNoise')
    noise.inputs['Detail'].default_value = 6
    noise.inputs['Scale'].default_value = 1
    noise.inputs['Distortion'].default_value = {'grain': .8, 'swirl': 2.6}.get(kind, .2)
    l.new(size.outputs[0], noise.inputs['Vector'])
    ramp = n.new('ShaderNodeValToRGB')
    c = np.array(color)
    low, high, at0, at1 = {'grain': (.45, 1.5, .35, .65), 'swirl': (.35, 2.6, .42, .60), 'dirt': (.62, 1.03, .24, .44), 'cloth': (.86, 1.04, .35, .65), 'plain': (.8, 1.15, .3, .7)}[kind]
    e = ramp.color_ramp.elements
    e[0].position, e[1].position = at0, at1
    e[0].color, e[1].color = (*np.clip(c * low, 0, 1), 1), (*np.clip(c * high, 0, 1), 1)
    l.new(noise.outputs[0], ramp.inputs[0])
    l.new(ramp.outputs[0], b.inputs['Base Color'])
    if bump:
        u = n.new('ShaderNodeBump')
        u.inputs['Strength'].default_value = bump
        u.inputs['Distance'].default_value = .001
        l.new(noise.outputs[0], u.inputs['Height'])
        l.new(u.outputs[0], b.inputs['Normal'])
    return m


def rifle_colors(spec):
    def stock(name):
        c, r, k = STOCKS[name]
        return surface('stock ' + name, c, r, 0., k)

    def metal(name):
        c, r, k = METALS[name]
        return surface('metal ' + name, c, r, k)
    strap = lambda c: surface('strap ' + c, STRAPS[c], .8, 0., 'cloth', .3)
    return {'stock': stock(spec['stock']), 'guard': stock(spec.get('guard') or spec['stock']), 'metal': metal(spec['metal']), 'metal2': metal(spec.get('metal2') or spec['metal']),
            'cap': surface('cap', (.020, .020, .022), .35), 'dark': surface('dark hole', (.004, .004, .004), .9), 'steel': metal('chrome'), 'pad': surface('rubber', (.014, .014, .015), .7) if spec.get('pad') == 'rubber' else metal(spec['metal']),
            'plug': surface('plug', (.85, .16, .015), .45), 'tape': surface('tape ' + (spec.get('tape') or 'clear'), TAPES[spec.get('tape') or 'clear'], .42), 'grip': surface('grip ' + spec.get('grip', 'black'), {'black': (.016, .016, .017), 'white': (.70, .70, .67), 'wood': (.13, .05, .02)}[spec.get('grip', 'black')], .4),
            'sling': strap((spec.get('sling') or ('white',))[0]), 'buckle': metal('chrome')}


def saber_colors(spec):
    def metal(name):
        c, r, k = METALS[name]
        return surface('metal ' + name, c, r, k)
    case = spec.get('case') or 'black'
    return {'blade': metal('chrome'), 'groove': surface('groove', (.30, .31, .32), .3, .8), 'hilt': metal(spec['metal']), 'fitting': metal(spec['metal']),
            'grip': surface('saber grip ' + spec['grip'], {'black': (.016, .016, .017), 'white': (.70, .70, .67)}[spec['grip']], .4),
            'case': metal('chrome') if case == 'steel' else surface('case ' + case, CASES[case], .45)}


def mesh(name, parts, colors, smooth=35):
    V, F, M = parts
    me = bpy.data.meshes.new(name)
    me.from_pydata(V.tolist(), [], F)
    used = sorted(set(M))
    for u in used:
        me.materials.append(colors[u])
    me.polygons.foreach_set('material_index', np.array([used.index(q) for q in M], np.int32))
    me.polygons.foreach_set('use_smooth', np.ones(len(M), bool))
    a = me.attributes.new('loc', 'FLOAT_VECTOR', 'POINT')
    a.data.foreach_set('vector', V.astype(np.float32).ravel())
    # rings can be built either way round: let Blender turn all faces outwards
    import bmesh
    b = bmesh.new()
    b.from_mesh(me)
    bmesh.ops.recalc_face_normals(b, faces=b.faces)
    b.to_mesh(me)
    b.free()
    me.set_sharp_from_angle(angle=math.radians(smooth))
    me.update()
    return me


# ---------------------------------------------------------------- one picture
sc = bpy.context.scene
sc.render.engine = 'BLENDER_EEVEE'
sc.render.image_settings.file_format = 'JPEG'
sc.render.image_settings.quality = 92
sc.render.resolution_percentage = 100
sc.eevee.taa_render_samples = int(os.environ.get('SAMP', '16'))
sc.eevee.use_shadows, sc.eevee.shadow_ray_count, sc.eevee.use_raytracing, sc.eevee.shadow_pool_size = True, 1, False, '1024'
cd = bpy.data.cameras.new('c')
cam = bpy.data.objects.new('c', cd)
sc.collection.objects.link(cam)
sc.camera = cam
cd.clip_start, cd.clip_end, cd.sensor_fit, cd.sensor_width = .05, 200, 'HORIZONTAL', 36
RIFLES, POOL, TEMP = {}, [], []


def rifle_matrix(butt, muzzle, up):
    """The rifle has its handle on its right side and its sights towards `up`."""
    z = nrm(muzzle - butt)  # noqa: F821
    y = up - z * (up @ z)
    if np.linalg.norm(y) < 1e-3:
        y = np.cross(z, [.3, .5, .8])
    y = nrm(y)  # noqa: F821
    return np.vstack([np.c_[np.stack([np.cross(y, z), y, z], 1), butt], [0, 0, 0, 1]])


def put(me, matrix, keep=False):
    """An object that lives for one picture. keep: its mesh is used again."""
    free = next((o for o in POOL if o.hide_render), None)
    if free is None:
        free = bpy.data.objects.new('thing%d' % len(POOL), me)
        sc.collection.objects.link(free)
        POOL.append(free)
    free.data, free.hide_render, free.hide_viewport = me, False, False
    free.matrix_world = Matrix(np.asarray(matrix).tolist())
    if not keep:
        TEMP.append(me)
    return free


def clear():
    for o in POOL:
        o.hide_render = o.hide_viewport = True
        o.animation_data_clear()
        o.data = EMPTY
    for me in TEMP:
        bpy.data.meshes.remove(me)
    TEMP.clear()
    if len(RIFLES) > 40:
        for me in RIFLES.values():
            bpy.data.meshes.remove(me)
        RIFLES.clear()


EMPTY = bpy.data.meshes.new('empty')


def smear(o, before, after):
    """Lets Blender blur a moving thing: where it is when the shutter opens, and when it closes."""
    o.rotation_mode = 'QUATERNION'
    last = None
    for f, m in ((0, before), (2, after)):
        at, q, _ = Matrix(np.asarray(m).tolist()).decompose()
        if last is not None:
            q.make_compatible(last)
        last = q
        o.location, o.rotation_quaternion = at, q
        o.keyframe_insert('location', frame=f)
        o.keyframe_insert('rotation_quaternion', frame=f)
    curves = [c for layer in o.animation_data.action.layers for strip in layer.strips for bag in strip.channelbags for c in bag.fcurves]
    for c in curves:
        for k in c.keyframe_points:
            k.interpolation = 'LINEAR'


def marks(spec):
    return saber_model.points(spec) if spec['kind'] == 'SABER' else rm.points(spec)


def saber_things(r, owner):
    """The saber of the job, its tassel, and the hand that holds it."""
    spec, colors = r['spec'], saber_colors(r['spec'])
    key = json.dumps({k: v for k, v in spec.items() if k not in ('tassel', 'case', 'tie')}, sort_keys=True)
    if key not in RIFLES:
        RIFLES[key] = mesh('saber', saber_model.build(spec), colors)
    now = rifle_matrix(r['butt'], r['muzzle'], r['up'])
    things = [put(RIFLES[key], now, True)]
    if spec.get('tassel'):
        t = saber_model.tassel(np.asarray(r['fly']) @ now[:3, :3], r['seed'], r.get('spread', 1.), spec.get('tie', 'end'))
        things.append(put(mesh('tassel', t, {'tassel': surface('tassel ' + spec['tassel'], TASSELS[spec['tassel']], .6)}), now))
    for o in things:
        owner[o.name] = r['id']
    return held(r, owner, now, [(o, np.eye(4)) for o in things], lambda h: saber_model.hand(now[:3, :3].T @ h['toward']))


def rifle_things(r, owner):
    """The rifle of the job, its strap and tassel, and the hands that hold it."""
    if r['spec']['kind'] == 'SABER':
        return saber_things(r, owner)
    spec, key = r['spec'], json.dumps({k: v for k, v in r['spec'].items() if k != 'tassel'}, sort_keys=True)
    colors = rifle_colors(spec)
    loose = spec.get('sling') and spec['sling'][1] == 'loose'
    if key not in RIFLES:
        RIFLES[key] = mesh('rifle', {'M1': m1_model, 'STUDENT': student_model}.get(spec['kind'], rm).build(dict(spec, sling=None) if loose else spec), colors)
    now = rifle_matrix(r['butt'], r['muzzle'], r['up'])
    things = [(put(RIFLES[key], now, True), np.eye(4))]
    down = now[:3, :3].T @ nrm(np.array([0, 0, -1.]) + np.array(r.get('swing', (0, 0, 0))))  # noqa: F821
    if loose:
        things.append((put(mesh('strap', rm.loose_sling(down, r['sag'], spec), colors), now), np.eye(4)))
    if spec.get('tassel'):
        ring = rm.tassel_ring(spec)
        hang = np.array([0, 0, -1.]) + np.array(r.get('swing', (0, 0, 0))) * 1.6
        z = -now[:3, :3].T @ nrm(hang)  # noqa: F821
        x = nrm(np.cross([0, 1., .1], z))  # noqa: F821
        local = np.vstack([np.c_[np.stack([x, np.cross(z, x), z], 1), ring], [0, 0, 0, 1]])
        t = mesh('tassel', rm.tassel(r['seed'], r.get('spread', 1.)), {'tassel': surface('tassel ' + spec['tassel'], TASSELS[spec['tassel']], .6)})
        things.append((put(t, now @ local), local))
    for o, _ in things:
        owner[o.name] = r['id']
    return held(r, owner, now, things, lambda h: rm.hand(h['z'], now[:3, :3].T @ h['toward'], spec))


def held(r, owner, now, things, hand):
    """Adds the hands, and lets everything move while the shutter is open."""
    for h in r['hands']:
        color = surface('glove', (.74, .74, .72), .8, 0., 'cloth', .3) if h['glove'] else surface('hand %d' % h['skin'], SKIN[h['skin']], .5)  # noqa: F821
        o = put(mesh('hand', hand(h), {'hand': color}), now)
        things.append((o, np.eye(4)))
        owner[o.name] = 'hand'
        if h['glove']:  # the back of the hand that belongs to the body
            m = Mesh()  # noqa: F821
            d = nrm(h['hand'] - h['wrist'])  # noqa: F821
            a = nrm(np.cross(d, [.2, .3, .9]))  # noqa: F821
            m.ball(h['wrist'] + (h['hand'] - h['wrist']) * .70, np.stack([a, np.cross(d, a), d], 1), (.044, .028, .092), color)
            m.limb([h['wrist'] - d * .035, h['wrist'] + d * .02], [.036, .037], color, 0)
            owner[put(m.make('glove'), np.eye(4)).name] = 'hand'
    if r.get('before') is not None:
        a, b = (rifle_matrix(*r[k], r['up']) for k in ('before', 'after'))
        for o, local in things:
            smear(o, a @ local, b @ local)
    return now


def look_at(points, eye, R, f, W, H):
    v = (np.asarray(points) - eye) @ R * [1, -1, -1]
    z = np.where(v[:, 2] > .05, v[:, 2], np.nan)
    return np.stack([W / 2 + f * v[:, 0] / z, H / 2 + f * v[:, 1] / z], 1)


def in_front(p, eye, dg):
    """How far in front of a point the first thing is that the camera sees there."""
    d = p - eye
    far = np.linalg.norm(d)
    hit, loc, _, _, ob, _ = sc.ray_cast(dg, Vector(eye), Vector(d / far), distance=far)
    return (far - np.linalg.norm(np.array(loc) - eye), ob.name) if hit else (0., '')


def main():
    jobs = pickle.load(open(JOB, 'rb'))
    os.makedirs(OUT, exist_ok=True)
    only_points = os.environ.get('POINTS')  # work out the points of pictures that are drawn already, after a change of the marking rules
    frames = [f for f in jobs['frames'][PART::PARTS] if bool(only_points) == os.path.exists('%s/%s.json' % (OUT, f['id']))]
    limit = int(os.environ.get('LIMIT', '0'))
    frames = frames[:limit] if limit else frames
    setting(jobs['env'])  # noqa: F821
    for o in sc.objects:  # the street lamps shine from the top of their poles, which would keep all of their light
        if o.type == 'MESH' and o.data.materials and o.data.materials[0].name in ('pole', 'bulb'):
            o.visible_shadow = False
    bright = sc.view_settings.exposure
    start = time.time()
    for n, f in enumerate(frames):
        clear()
        c, owner = f['cam'], {}
        W, H = c['size']
        sc.render.resolution_x, sc.render.resolution_y = W, H
        cd.lens = c['f'] * 36 / W
        R, eye = np.array(c['R']), np.array(c['eye'])
        cam.matrix_world = Matrix(np.vstack([np.c_[R, eye], [0, 0, 0, 1]]).tolist())
        for p in f['people']:
            s = p['scale']
            m = np.array(Matrix.Translation((*p['at'], 0)) @ Matrix.Rotation(math.radians(p['heading']), 4, 'Z') @ Matrix.Scale(s, 4))
            put(body(p['J'], p['look'], p['build'], p['skin']), m)  # noqa: F821
            for q in p.get('gloves', ''):  # the hand that holds nothing
                g, w, h = Mesh(), p['J']['wrist_' + q], p['J']['hand_' + q]  # noqa: F821
                d = nrm(h - w)  # noqa: F821
                a = nrm(np.cross(d, [.2, .3, .9]))  # noqa: F821
                g.ball(w + d * .060, np.stack([a, np.cross(d, a), d], 1), (.049, .037, .100), surface('glove', (.74, .74, .72), .8, 0., 'cloth', .3))
                put(g.make('glove'), m)
            if p.get('scabbard'):
                q = p['scabbard']
                put(mesh('scabbard', saber_model.scabbard(q), saber_colors(q)), m @ rifle_matrix(q['at'], q['at'] + q['to'], np.array([0, 1., .3])))
        places = [rifle_things(r, owner) for r in f['rifles']]
        moving = any(r.get('before') is not None for r in f['rifles'])
        sc.render.use_motion_blur, sc.render.motion_blur_shutter = moving, 2.
        if moving:
            sc.eevee.motion_blur_steps = 5
        sc.view_settings.exposure = bright + f.get('light', 0.)
        sc.frame_set(1)
        bpy.context.view_layer.update()
        dg = bpy.context.evaluated_depsgraph_get()
        sc.render.filepath = '%s/%s.jpg' % (OUT, f['id'])
        if not only_points:
            bpy.ops.render.render(write_still=True)
        dg = bpy.context.evaluated_depsgraph_get()
        out = []
        for r, now in zip(f['rifles'], places):
            world = lambda p, m=now: (np.c_[np.atleast_2d(p), np.ones(len(np.atleast_2d(p)))] @ m.T)[:, :3]
            pts = world(marks(r['spec']))
            px = look_at(pts, eye, R, c['f'], W, H)
            hidden = []
            for q in pts:
                front, who = in_front(q, eye, dg)
                hidden.append(bool(front > .01 and owner.get(who) != r['id']))  # behind a hand, a body or another rifle. Its own far side is not hidden
            # how much of the rifle can be seen at all
            line = world(saber_model.line(r['spec']) if r['spec']['kind'] == 'SABER' else
                         np.stack([np.zeros(18), np.interp(np.linspace(0, 1, 18), [0, .5, 1], [-.03, 0, 0]), np.linspace(.03, r['spec'].get('long', rm.LENGTH) - .03, 18)], 1))
            lx = look_at(line, eye, R, c['f'], W, H)
            seen = 0
            for q, u in zip(line, lx):
                if np.isnan(u[0]) or not (0 <= u[0] < W and 0 <= u[1] < H):
                    continue
                front, who = in_front(q, eye, dg)
                seen += front < .06 or owner.get(who) == r['id']
            smeared = 0.
            if r.get('before') is not None:
                ends = [look_at((np.c_[marks(r['spec']), np.ones(len(pts))] @ rifle_matrix(*r[k], r['up']).T)[:, :3], eye, R, c['f'], W, H) for k in ('before', 'after')]
                smeared = np.linalg.norm(ends[0] - ends[1], axis=1).tolist()
            out.append(dict(id=r['id'], spec=r['spec'], points=[[None if np.isnan(v) else round(float(v), 2) for v in q] for q in px], hidden=hidden, seen=round(seen / 18, 3), smear=smeared, tags=r['tags']))
        with open('%s/%s.json' % (OUT, f['id']), 'w') as o:
            json.dump(dict(id=f['id'], env=jobs['env'], name=f['name'], size=[W, H], tags=f['tags'], rifles=out), o)
        if n % 50 == 0:
            print('PROGRESS %d of %d, %.0f s' % (n, len(frames), time.time() - start), flush=True)
    print('DONE %d pictures in %.0f s' % (len(frames), time.time() - start), flush=True)


if __name__ == '__main__' and not os.environ.get('SHOW'):
    main()
