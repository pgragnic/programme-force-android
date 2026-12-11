# Exercices allongés sur le dos, bassin, omoplates et tête au sol (Philippe, 11 décembre 2026 22 h 55 : « Oui » à la correction des
# autres exercices allongés, après celle des dead bugs, fix13.py).
# Avant : le corps flottait au-dessus du sol (pieds seuls posés) : bassin 2 à 6 cm, omoplates 5 à 7 cm, tête 11 à 13 cm.
# Maintenant : position de départ avec bassin, omoplates et arrière de la tête posés ; pieds inchangés, genoux recalculés ;
# bras déplacés avec les épaules (même geste) ; crunchs : le haut du dos s'enroule depuis cette position, comme avant (même angle).
# Lancer : cd tools/corps && python3 fix16.py
import json, numpy as np
from scipy.optimize import minimize
from fix4 import B, NM, PB, Q_, knee
from fix6 import P3, PJ, joints, r2, SIDES
from fix13 import bas

FIXES = ('floor', 'bbfloor', 'pull', 'skull')            # buste immobile
CRUNCH = ('crunch',)    # le haut du dos s'enroule ; « medcrunch » et « crunchbw » repartent de « crunch » (fix10.py, fix11.py)
IDS = FIXES + CRUNCH
ARMB = [NM.index(n + sd) for n in ('uarm', 'farm', 'hand', 'finA', 'finB', 'thmb', 'twst') if n + 'R' in NM for sd in 'RL']
FOOTB = [NM.index(n + sd) for n in ('foot', 'toes') for sd in 'RL']
K_LOMBES, K_DOS = .5, 1.6   # crunchs : part de l'enroulement prise par le bas et le haut du dos

def ang(v): v = np.asarray(v, float); return np.degrees(np.arctan2(v[1], -v[2]))
u = lambda d: np.array([0, np.sin(np.radians(d)), -np.cos(np.radians(d))])

def pose(k, k0, x, db=0., dc=0.):
    """x = (descente du bassin, pente bas du dos, haut du dos, tête) ; db, dc : enroulement ajouté (crunchs)"""
    dy, a, b, c = x; _, J0 = joints(k0)
    P = np.array(k0['P'], float) - [0, dy, 0]; S = P + u(a + K_LOMBES * db) * 37; N = S + u(b + K_DOS * db) * 13; H = N + u(c + dc) * 16
    k['P'], k['S'], k['N'], k['H'] = r2(P), r2(S), r2(N), r2(H)
    for s in '12': knee(k, s)
    _, J = joints(k)
    for s, sd in SIDES:   # bras : même geste, déplacés avec l'épaule
        d = J['uarm' + sd] - J0['uarm' + sd]
        for n in ('E', 'W', 'F'):
            if n + s in k0: k[n + s] = r2(np.array(k0[n + s]) + d)
    for _ in range(3):   # coudes posés : jamais sous le sol (avant, le corps entier remontait pour les laisser au sol)
        out, _, _ = B.skin(Q_(k)); V = out[0][0]; m = np.isin(PB, ARMB)
        e = float(V[~m, 1].min() - V[m, 1].min())
        f = float(V[np.isin(PB, FOOTB), 1].min() - V[~np.isin(PB, FOOTB), 1].min())   # pieds posés comme le reste du corps
        if e < .2 and abs(f) < .2: break
        for s in '12':
            if e >= .2:
                for n in ('E', 'W', 'F'):
                    if n + s in k: k[n + s] = r2(np.array(k[n + s]) + [0, e, 0])
            if abs(f) >= .2:
                for n in ('A', 'T', 'TT'):
                    if n + s in k: k[n + s] = r2(np.array(k[n + s]) - [0, f, 0])
                knee(k, s)

def cout(x, ks):
    e = 0
    for k0 in ks:
        k = json.loads(json.dumps(k0)); pose(k, k0, x); q = bas(k)
        e += q['bassin'] ** 2 + q['omoplates'] ** 2 + q['tete'] ** 2 + .15 * q['epaules'] ** 2
    return e + .02 * (x[2] - x[1]) ** 2 + .01 * (x[3] - x[2]) ** 2

def run():
    res = {}
    for id in IDS:
        ks0 = [json.loads(json.dumps(k)) for k in P3[id]['k']]
        ref = ks0 if id in FIXES else ks0[:1]
        x = minimize(cout, [3., 0., 0., 0.], args=(ref,), method='Nelder-Mead',
                     options=dict(xatol=.05, fatol=.01, initial_simplex=[[3, 0, 0, 0], [6, 0, 0, 0], [3, -4, 0, 0], [3, 0, -6, 0], [3, 0, 0, -12]])).x
        b0 = ang(np.array(ks0[0]['N']) - ks0[0]['P']); c0 = ang(np.array(ks0[0]['H']) - ks0[0]['N'])
        for k, k0 in zip(P3[id]['k'], ks0):
            db = dc = 0.
            if id in CRUNCH:   # enroulement d'origine, mesuré depuis l'image de départ
                db = ang(np.array(k0['N']) - k0['P']) - b0; dc = ang(np.array(k0['H']) - k0['N']) - c0
            pose(k, k0, x, db, dc)
        res[id] = x.round(1)
    # crunchs : charge et mains replacées sur le nouveau buste (mêmes réglages que fix10.py et fix11.py)
    import fix10, fix11
    fix10.run('crunch'); fix10.run('medcrunch', True); fix11.run()
    return res

if __name__ == '__main__':
    VUS = IDS + ('medcrunch', 'crunchbw')
    avant = {id: [bas(k) for k in P3[id]['k']] for id in VUS}
    print(run())
    for id in VUS:
        for t, (q0, k) in enumerate(zip(avant[id], P3[id]['k'])):
            q = bas(k)
            if t in (0, len(avant[id]) - 1):
                print(id, t, ' '.join(f"{n} {q0[n]:.1f}→{q[n]:.1f}" for n in ('bassin', 'lombes', 'omoplates', 'epaules', 'tete')))
    json.dump(P3, open('poses3.json', 'w'), ensure_ascii=False, separators=(',', ':'))
    D = json.load(open(PJ)); D['POSES3'] = P3
    json.dump(D, open(PJ, 'w'), ensure_ascii=False, separators=(',', ':'))
    print('ok')
