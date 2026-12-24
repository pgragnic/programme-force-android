# Exercices au banc (Philippe, 24 décembre 2026 8 h 34 : « Ajoute les tout de suite dans l'application en préparation ») : 6 poses,
# construites sur le vrai squelette (longueurs des bras et des jambes), appuis posés, banc réglé à la hauteur du corps :
#  hipthrust  haut du dos sur le banc en travers, 1 haltère en travers des hanches, tenu à deux mains ;
#  benchrow   genou et main droits sur le banc plat, l'autre pied au sol, un haltère ;
#  chestrow   poitrine sur le dossier incliné, bras pendants, deux haltères ;
#  pullbench, skullbench  bras du pull-over et de l'extension triceps au sol, corps du développé couché ;
#  seatpress  assis, dossier presque droit, bras du développé militaire.
# Accessoire : « a » angle du dossier (degrés), « f » banc retourné (dossier vers l'avant), « r » banc plat en travers.
# Lancer : cd tools/corps && python3 fix24.py
import json, numpy as np
import fix10
from fix4 import B, NM, PB, two_bone, lowest, skin, Q_
from fix6 import P3, PJ, joints, r2, nrm, ARM, LEG, SIDES, FEET

V3 = lambda *a: np.array(a, float)
BACK = ['hips', 'spine', 'chest']
cp = lambda o: json.loads(json.dumps(o))

def leg(k, s, A, pole, toe):
    """cheville à A, genou vers pole, orteils dans la direction toe"""
    sd = 'R' if s == '1' else 'L'; A = np.array(A, float); _, J = joints(k); h = J['thgh' + sd]; d = A - h; m = sum(LEG) * .995
    if np.linalg.norm(d) > m: A = h + nrm(d) * m
    k['K' + s] = r2(two_bone(h, A, LEG[0], LEG[1], np.array(pole, float))); k['A' + s] = r2(A); k['T' + s] = r2(A + nrm(toe) * 14.5); k.pop('TT' + s, None)

def arm(k, s, W, pole, U=None, F=None, c=.85):
    """poignet à W, coude vers pole, paume vers U, doigts vers F (sinon dans l'axe de l'avant-bras)"""
    sd = 'R' if s == '1' else 'L'; W = np.array(W, float); k.setdefault('U' + s, [0, 0, 1])
    if U is not None: k['U' + s] = r2(U)
    k['c' + s] = c; _, J = joints(k); h = J['uarm' + sd]; d = W - h; m = sum(ARM) * .99
    if np.linalg.norm(d) > m: W = h + nrm(d) * m
    k['E' + s] = r2(two_bone(h, W, ARM[0], ARM[1], np.array(pole, float))); k['W' + s] = r2(W); k.pop('F' + s, None)
    if F is not None: k['F' + s] = r2(W + nrm(F) * 9)

def body(P, d, head=None):
    """buste droit de direction d (bassin → cou), tête dans l'axe ou vers head"""
    P = np.array(P, float); d = nrm(d); k = {'P': r2(P), 'N': r2(P + d * 50), 'H': r2(P + d * 50 + nrm(head if head is not None else d) * 16)}
    for s, x in (('1', 15), ('2', -15)):   # membres provisoires, remplacés ensuite
        k['E' + s] = r2(P + [x, -10, 0]); k['W' + s] = r2(P + [x, -30, 0]); k['K' + s] = r2(P + [x * .6, -30, 0]); k['A' + s] = r2(P + [x * .6, -60, 0]); k['T' + s] = r2(P + [x * .6, -60, 14])
    return k

def verts(k, bones):
    V = B.skin(Q_(k))[0][0][0]; return V[np.isin(PB, [NM.index(b) for b in bones])] + [0, .7, 0]

def hipthrust():
    top = 36.; ks = []; edge = V3(0, top, -27)                   # arête avant du banc : pivot sous les omoplates
    for i in range(9):
        t = i / 8; a = np.radians(33 * (1 - t))                    # inclinaison du buste : 33° en bas, horizontal en haut
        d = V3(0, np.sin(a), -np.cos(a)); n = V3(0, np.cos(a), np.sin(a))
        P = edge + n * 10. - d * 27
        k = body(P, d, d + V3(0, .55 * t + .15, .25 * t)); k['t'] = t
        for s, g in (('1', 1), ('2', -1)): leg(k, s, V3(g * 12, 9, P0z + 33), V3(g * .12, 1, .15), V3(g * .12, -.25, 1))
        # haltère posé sur le pli des hanches, mains sur les disques
        sh, dd, nn = fix10.frame(k)
        C = P + n * (16. + 5. * (1 - t)) + d * (-1. + 6. * (1 - t))
        B.dy = 0.; fix10.place(k, C, dd, nn, (-1., -.15), (1., .1, .3), fix10.PLATE_X + fix10.PLATE_HL + .5); ks.append(k)
    P3['hipthrust'] = {'k': ks, 'db': ['W1'], 'two': True, 'cam': 1.3, 'prop': {'t': 'bench', 'x': 100 - 27 - 14, 'y': top, 'r': 1}, '__d': 1}
P0z = 0.

def benchrow():
    top = 36.; ks = []
    for t in (0., 1.):
        P = V3(0, 72, -14); d = V3(0, .16, 1.); k = body(P, d, V3(0, -.05, 1)); k['t'] = t
        # appui : genou et tibia droits sur le banc, main sous l'épaule
        _, J = joints(k); h = J['thghR']; K = V3(7.5, top + 5.5, 0); dy = h[1] - K[1]; K[2] = h[2] + np.sqrt(max(LEG[0] ** 2 - dy ** 2 - (h[0] - K[0]) ** 2, 0))
        k['K1'] = r2(K); k['A1'] = r2(K + V3(0, 2.5, -LEG[1])); k['T1'] = r2(np.array(k['A1']) + V3(0, -6, -13))
        arm(k, '1', V3(10, top + 3.5, 26), V3(.5, .2, -1), U=V3(0, -1, 0), F=V3(0, -.12, 1), c=.1)
        leg(k, '2', V3(-25, 9, -14), V3(-.1, 0, 1), V3(-.25, -.3, 1))
        sh = joints(k)[1]['uarmL']
        if t == 0: arm(k, '2', sh + V3(-7, -40, 1), V3(-.3, 0, -1), U=V3(1, 0, 0))
        else: arm(k, '2', V3(sh[0] - 13, 61, 5), V3(-.6, 1, -.6), U=V3(1, 0, 0))
        ks.append(k)
    P3['benchrow'] = {'k': ks, 'db': ['W2'], 'cam': -1.05, 'prop': {'t': 'bench', 'x': 100, 'y': top - 4.8}, '__d': 1}

def chestrow():
    ks = []; a = np.radians(42); top = 34.; d = V3(0, np.sin(a), np.cos(a)); n = V3(0, -np.cos(a), np.sin(a))   # n : vers le dossier
    hinge = V3(0, top - 1.5, 0)
    for t in (0., 1.):
        P = hinge + d * 21 - n * 14.5; k = body(P, d, d + V3(0, .1, .1)); k['t'] = t
        for s, g in (('1', 1), ('2', -1)):
            leg(k, s, V3(g * 27, 12, P[2] - 48), V3(g * .25, -1, .4), V3(0, -1, .45))
            sh = joints(k)[1]['uarmR' if g > 0 else 'uarmL']
            if t == 0: arm(k, s, sh + V3(g * 5, -40, 1), V3(g * .4, 0, -1), U=V3(-g, 0, 0))
            else: arm(k, s, sh + V3(g * 11, -18, -19), V3(g * .4, 1, -.8), U=V3(-g, 0, 0))
        ks.append(k)
    P3['chestrow'] = {'k': ks, 'db': ['W1', 'W2'], 'cam': 1.2, 'prop': {'t': 'incbench', 'x': 100, 'y': top, 'a': 42, 'f': 1}, '__d': 1}

def on_bench(src, id, x):
    """haut du corps de la version au sol, posé sur le banc ; jambes du développé couché"""
    b = P3['benchpress']['k'][0]; p = cp(P3[src]); dv = np.array(b['P'], float) - np.array(p['k'][0]['P'], float)
    for k in p['k']:
        for a in list(k):
            if a[0] in 'PNSHEWF': k[a] = r2(np.array(k[a], float) + dv)
        for s in '12':
            for a in 'KAT': k[a + s] = b[a + s]
            k.pop('TT' + s, None)
    p['cam'] = 1.15; p['prop'] = {'t': 'bench', 'x': x, 'y': round(float(verts(p['k'][0], BACK)[:, 1].min()) - .3, 1)}; P3[id] = p

def seatpress():
    top = 36.; p = cp(P3['press']); lean = np.radians(8); d = V3(0, np.cos(lean), -np.sin(lean)); ks = []
    for q in p['k']:
        P = V3(0, top + 10, 15.5); k = body(P, d); k['t'] = q['t']; k['H'] = r2(np.array(k['N']) + V3(0, 18, 0))
        off = P - np.array(q['P'], float)
        for s, g in (('1', 1), ('2', -1)):
            leg(k, s, V3(g * 14, 9, P[2] + 36), V3(g * .1, 1, .4), V3(g * .2, -.25, 1))
            # mêmes bras que debout, à la même place par rapport aux épaules
            sd = 'R' if g > 0 else 'L'; J0 = joints(q)[1]; J = joints(k)[1]; dv = J['uarm' + sd] - J0['uarm' + sd]
            k['E' + s] = r2(J0['farm' + sd] + dv); k['W' + s] = r2(J0['hand' + sd] + dv); k['U' + s] = q['U' + s]; k['c' + s] = q['c' + s]
        ks.append(k)
    P3['seatpress'] = {'k': ks, 'db': ['W1', 'W2'], 'cam': .9, 'prop': {'t': 'incbench', 'x': 100, 'y': top, 'a': 82}, '__d': 1}

def run():
    hipthrust(); benchrow(); chestrow(); on_bench('pull', 'pullbench', 78); on_bench('skull', 'skullbench', 70); seatpress()

IDS = ('hipthrust', 'benchrow', 'chestrow', 'pullbench', 'skullbench', 'seatpress')
if __name__ == '__main__':
    run()
    json.dump(P3, open('poses3.json', 'w'), ensure_ascii=False, separators=(',', ':'))
    D = json.load(open(PJ)); D['POSES3'] = P3; json.dump(D, open(PJ, 'w'), ensure_ascii=False, separators=(',', ':'))
    print('ok')
