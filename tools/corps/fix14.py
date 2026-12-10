# Avant-bras, 12e muscle (Philippe, 10 décembre 2026 22 h 03 : « Je ne vois pas d'exercices pour les avant-bras ? » ; 22 h 04 : « C »,
# muscle complet, avec une finition de deux exercices). Deux poses :
#  - revcurl : curl inversé, le geste du curl biceps, paumes vers le bas ;
#  - wristcurl : curl de poignets, assis, avant-bras posés sur les cuisses, seules les mains bougent.
# Lancer : cd tools/corps && python3 fix14.py
import json, numpy as np
from fix4 import B, NM, PB, Q_
from fix6 import P3, PJ, joints, r2

SIEGE = 41.0   # dessus de l'assise, à la hauteur des genoux du personnage (prop y, gl/BodyView.kt)

def revcurl():
    p = json.loads(json.dumps(P3['curl']))
    for k in p['k']:
        for s in '12': k['U' + s] = [round(-v, 3) + 0. for v in k['U' + s]]
    P3['revcurl'] = p

def sk(k): return B.skin(Q_(k))[0][0][0]
def part(*n): return np.isin(PB, [NM.index(x) for x in n])

def assis(phi, py, pente, haut):
    """phi : angle du poignet (degrés, + = main relevée) ; py : hauteur du bassin ; pente : buste vers l'avant ; haut : avant-bras au-dessus de l'axe de la cuisse"""
    P = np.array([0., py, 0.]); u = lambda d: np.array([0, np.cos(np.radians(d)), np.sin(np.radians(d))])
    S = P + u(pente - 6) * 35.5; N = S + u(pente + 12) * 12.5; H = N + u(pente - 14) * 18
    k = dict(P=r2(P), S=r2(S), N=r2(N), H=r2(H))
    for s, sg in (('1', 1.), ('2', -1.)):
        K = np.array([sg * 20, 38.5, 32.5]); A = np.array([sg * 19, 0., 32.])
        k['K' + s], k['A' + s], k['T' + s] = r2(K), r2(A), r2(A + [sg * 2, -4, 14.5])
        hip = np.array([sg * 9, py, 0.]); d = (K - hip) / np.linalg.norm(K - hip)
        W = K + d * 5 + [0, haut, 0]; E = W - d * 24 + [sg * 3, 1., 0]
        f = (W - E) / np.linalg.norm(W - E); a = np.arctan2(f[1], np.hypot(f[0], f[2])) + np.radians(phi)
        h = np.array([0, np.sin(a), np.cos(a)]); k['E' + s], k['W' + s] = r2(E), r2(W)
        k['F' + s], k['U' + s] = r2(W + h * 8), [0, round(float(np.cos(a)), 3), round(float(-np.sin(a)), 3)]; k['c' + s] = .85
    return k

def mesures(k):
    V = sk(k); fes = V[part('hips', 'thghR', 'thghL') & (V[:, 2] < 8)]
    r = dict(fesses=round(float(fes[:, 1].min()), 1))
    av = V[part('farmR', 'twstR')]; cu = V[part('thghR')]
    # avant-bras sur la cuisse : écart vertical le plus petit entre les deux surfaces
    e = []
    for p in av[::3]:
        m = np.hypot(cu[:, 0] - p[0], cu[:, 2] - p[2]) < 1.5
        if m.any(): e.append(p[1] - cu[m, 1].max())
    r['avant_bras_cuisse'] = round(float(min(e)), 1) if e else None
    _, J = joints(k); r['epaule_coude'] = round(float(np.linalg.norm(J['uarmR'] - np.array(k['E1']) )), 1)
    return r

if __name__ == '__main__':
    import itertools
    best = None
    for py, pente, haut in itertools.product((44, 45, 46, 47, 48, 49, 50, 51), (36, 40, 44, 48, 52), (7, 9, 11, 13)):
        m = mesures(assis(0, py, pente, haut))
        if m['avant_bras_cuisse'] is None: continue
        c = abs(m['fesses'] - SIEGE) + 1.5 * abs(m['avant_bras_cuisse'] + .4) + abs(m['epaule_coude'] - 24)
        if best is None or c < best[0]: best = (c, py, pente, haut, m)
    print(best)
    _, py, pente, haut, _ = best
    revcurl()
    # chaise avancée le plus possible sous les cuisses, sans qu'elles entrent dans l'assise
    V = sk(assis(0, py, pente, haut)); cu = V[part('thghR', 'thghL', 'hips')]
    bord = max(z for z in np.arange(2, 20, .5) if (cu[(cu[:, 2] < z) & (cu[:, 2] > z - 40), 1] < SIEGE - 1).sum() <= 3)
    x = round(100 + float(bord) - 20, 1); print('chaise x', x, 'fesses z', cu[cu[:, 1] < SIEGE + 1.5][:, 2].min().round(1), cu[cu[:, 1] < SIEGE + 1.5][:, 2].max().round(1))
    P3['wristcurl'] = dict(k=[dict(t=t, **assis(phi, py, pente, haut)) for t, phi in ((0., -50), (.5, 0), (1., 48))],
                           cam=1.2, prop=dict(t='chair', x=x, y=SIEGE), db=['W1', 'W2'], __d=1)
    json.dump(P3, open('poses3.json', 'w'), ensure_ascii=False, separators=(',', ':'))
    D = json.load(open(PJ)); D['POSES3'] = P3; json.dump(D, open(PJ, 'w'), ensure_ascii=False, separators=(',', ':'))
