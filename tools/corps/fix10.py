# Crunch lesté (Philippe, 5 décembre 2026 21 h 15, deux captures du lecteur, position basse et position haute ; reprise le
# 6 décembre : « corrige l'animation du crunch lesté »). Défauts : l'haltère ne suivait pas le buste (tenu au-dessus de la
# poitrine en bas, posé sur le ventre en haut, à travers les mains et les avant-bras) et les bras n'étaient pas symétriques
# (coudes et mains décalés d'un côté, d'où des épaules qui semblaient tourner en haut).
# Maintenant : haltère en travers sur le haut de la poitrine, tenu par les deux extrémités, paumes contre les disques,
# coudes ouverts vers le bas des côtes ; bras symétriques ; mains et haltère liés au buste (même position par rapport à
# la poitrine du début à la fin de la montée). Le buste et les jambes ne changent pas.
# Contrôles : haltère hors du corps, mains hors de l'haltère, mains et coudes symétriques, haltère fixe par rapport au buste.
# Lancer : cd tools/corps && python3 fix10.py
import json, numpy as np
from scipy.spatial import cKDTree
import fix4
from fix4 import B, NM, PB, two_bone, Q_
from fix6 import P3, PJ, joints, r2, nrm, SIDES, ARM

ID = 'crunch'
X = np.array([1., 0, 0])
PLATE_X, PLATE_HL, PLATE_R, HANDLE_R, HANDLE_HL = 8., 2.25, 6.5, 1.6, 6.   # haltère de l'appli (BodyView.dumbbell)
HANDV = np.isin(PB, [NM.index(n + s) for n in ('hand', 'finA', 'finB', 'thmb') for s in 'RL'])
ARMV = np.isin(PB, [NM.index(n + s) for n in ('hand', 'finA', 'finB', 'thmb', 'twst', 'farm', 'uarm') for s in 'RL'])

def frame(k):
    """repère du buste : d du bassin vers le milieu des épaules, n perpendiculaire vers le plafond, x vers la droite"""
    _, J = joints(k); sh = (J['uarmR'] + J['uarmL']) / 2; d = nrm(sh - np.array(k['P'], float)); n = nrm(np.cross(X, d))
    return sh, d, n

def grips(k):
    R, T = B.solve(Q_(k))
    def g(sd): i = NM.index('hand' + sd); return T[i] + R[i] @ B.grip0[sd] + [0, B.dy, 0]
    return g('R'), g('L')

def bell_pts(c):
    """points de surface de l'haltère (disques et poignée), axe selon x comme dans l'appli"""
    a = np.linspace(0, 2 * np.pi, 24, endpoint=False); pts = []
    for ox, hl, r in ((PLATE_X, PLATE_HL, PLATE_R), (-PLATE_X, PLATE_HL, PLATE_R), (0, HANDLE_HL, HANDLE_R)):
        for xx in np.linspace(ox - hl, ox + hl, 5):
            for rr in (r, r * .5):
                pts += [c + [xx, rr * np.cos(t), rr * np.sin(t)] for t in a]
    return np.array(pts)

BALL_R = 11.                                                                # médecine-ball de l'appli
SPH = np.random.default_rng(0).normal(size=(400, 3)); SPH /= np.linalg.norm(SPH, axis=1, keepdims=True)

def shape_pts(c, ball): return c + SPH * BALL_R if ball else bell_pts(c)
def in_shape(P, c, ball): return np.linalg.norm(P - c, axis=1) < BALL_R if ball else in_bell(P, c)

def in_bell(P, c):
    """points P à l'intérieur de l'haltère centré en c"""
    q = P - c; rad = np.hypot(q[:, 1], q[:, 2]); ins = np.zeros(len(P), bool)
    for ox, hl, r in ((PLATE_X, PLATE_HL, PLATE_R), (-PLATE_X, PLATE_HL, PLATE_R), (0, HANDLE_HL, HANDLE_R)):
        ins |= (np.abs(q[:, 0] - ox) < hl) & (rad < r)
    return ins

def checks(k, ball=False):
    out, R, T = B.skin(Q_(k)); V, N = out[0][0], out[0][1]
    gr, gl = grips(k); c = (gr + gl) / 2
    body = ~ARMV; tr = cKDTree(V[body]); pts = shape_pts(c, ball); dd, j = tr.query(pts)
    pen = int(((((pts - V[body][j]) * N[body][j]).sum(1) < 0) & (dd < 6)).sum())
    hand_in = int(in_shape(V[HANDV], c, ball).sum())
    E1, E2, W1, W2 = (np.array(k[n], float) for n in ('E1', 'E2', 'W1', 'W2'))
    sym = max(np.abs(E1 * [-1, 1, 1] - E2).max(), np.abs(W1 * [-1, 1, 1] - W2).max())
    return pen, hand_in, sym, c

def place(k, C, d, n, fing, pole, gx):
    """mains : prise sur l'axe de l'haltère, à gx de son centre (paumes contre la face extérieure des disques),
    doigts vers fing (repère du buste) ; coudes vers pole ; gauche = miroir de droite"""
    hd = nrm(fing[0] * d + fing[1] * n)
    k['U1'] = r2(-X); k['W1'] = r2(C + X * (gx + 3) - hd * 4); k['F1'] = r2(np.array(k['W1']) + hd * 9); k['c1'] = 0.45
    def mirror():
        for a in ('E', 'W', 'F', 'U'): k[a + '2'] = r2(np.array(k[a + '1'], float) * [-1, 1, 1])
        k['c2'] = k['c1']
    mirror()
    for _ in range(20):
        _, J = joints(k); sh = J['uarmR']; pv = pole[0] * X + pole[1] * d + pole[2] * n
        k['E1'] = r2(two_bone(sh, np.array(k['W1'], float), ARM[0], ARM[1], pv)); mirror()
        gr, _ = grips(k); dv = (C + X * gx) - gr
        if np.abs(dv).max() < .05: break
        k['W1'] = r2(np.array(k['W1']) + dv); k['F1'] = r2(np.array(k['F1']) + dv); mirror()

def run(id=ID, ball=False, back=12., fing=(.6, .8), pole=(1., -.8, -.4)):
    """id : pose à refaire (le buste et les jambes de « crunch » sont gardés) ; ball : médecine-ball au lieu de l'haltère"""
    if id != ID: P3[id] = json.loads(json.dumps(P3[ID]))
    p = P3[id]; ks = p['k']
    sh, d, n = frame(ks[0])
    # hauteur de la charge : la plus petite qui ne rentre pas dans la poitrine, au départ
    out, _, _ = B.skin(Q_(ks[0])); V, N = out[0][0][~ARMV], out[0][1][~ARMV]; tr = cKDTree(V)
    for h in np.arange(4, 30, .25):
        c = sh - d * back + n * h; pts = shape_pts(c, ball); dd, j = tr.query(pts)
        inside = (((pts - V[j]) * N[j]).sum(1) < 0) & (dd < 6)
        if not inside.any() and not in_shape(V, c, ball).any() and dd.min() > .8: lift = h + 1.5; break
    gx = BALL_R - 2 if ball else PLATE_X + PLATE_HL   # prise écartée tant que la main touche la charge
    for k in ks:
        sh, d, n = frame(k); C = sh - d * back + n * lift
        for g in np.arange(gx, gx + 10, .25):
            place(k, C, d, n, fing, pole, g)
            out, _, _ = B.skin(Q_(k))
            if not in_shape(out[0][0][HANDV], C, ball).any(): break
    p['db'] = ['W1']; p['two'] = True
    return lift

if __name__ == '__main__':
    D = json.load(open(PJ))
    for id, ball in ((ID, False), ('medcrunch', True)):
        lift = run(id, ball)
        print(id, 'hauteur de la charge au-dessus des épaules', lift)
        for k in P3[id]['k']:
            pen, hand_in, sym, c = checks(k, ball); sh, d, n = frame(k); rel = c - sh
            print(f"  t={k['t']:.3f} charge dans le corps {pen:3d}  main dans la charge {hand_in:3d}  asym {sym:.2f}  "
                  f"charge / épaules (x, buste, normale) {rel[0]:.2f} {rel @ d:.2f} {rel @ n:.2f}")
    # crunch au médecine-ball : pose à part (le ballon, plus gros, est tenu plus haut et plus écarté que l'haltère)
    D['EX']['medcrunch']['pose'] = 'medcrunch'
    D['POSES']['medcrunch'] = D['POSES']['crunch']
    if 'medcrunch' not in D['TWOHAND']: D['TWOHAND'].append('medcrunch')
    json.dump(P3, open('poses3.json', 'w'), ensure_ascii=False, separators=(',', ':'))
    D['POSES3'] = P3; json.dump(D, open(PJ, 'w'), ensure_ascii=False, separators=(',', ':'))
    print('ok')
