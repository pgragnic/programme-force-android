# Crunch au poids du corps (Philippe, 6 décembre 2026 22 h 14, à « Veux-tu que je donne au crunch au poids du corps sa propre
# animation, mains croisées sur la poitrine ? » : « Oui »). Il utilisait la pose du crunch lesté (mains écartées comme pour tenir
# l'haltère). Nouvelle pose « crunchbw » : même buste et mêmes jambes que « crunch », avant-bras croisés sur la poitrine,
# main droite sur le pectoral gauche, main gauche sur le pectoral droit (dessous), paumes à plat, mains liées au buste.
# Contrôles : mains et avant-bras hors du buste, mains posées (à moins de 1,5 cm de la peau), avant-bras qui ne se traversent pas.
# Lancer après fix10.py : cd tools/corps && python3 fix11.py
import json, numpy as np
from scipy.spatial import cKDTree
from fix4 import B, NM, PB, two_bone, Q_
from fix6 import P3, PJ, joints, r2, nrm, SIDES, ARM
from fix10 import frame, X

ID = 'crunchbw'
HV = {sd: np.isin(PB, [NM.index(n + sd) for n in ('hand', 'finA', 'finB', 'thmb')]) for sd in 'RL'}
FV = {sd: np.isin(PB, [NM.index(n + sd) for n in ('farm', 'twst')]) for sd in 'RL'}
ARMV = np.isin(PB, [NM.index(n + s) for n in ('hand', 'finA', 'finB', 'thmb', 'twst', 'farm', 'uarm', 'clav') for s in 'RL'])

def inside(P, V, N, tr):
    d, j = tr.query(P); return (((P - V[j]) * N[j]).sum(1) < 0) & (d < 4), d

def checks(k):
    out, _, _ = B.skin(Q_(k)); V, N = out[0][0], out[0][1]; Vb, Nb = V[~ARMV], N[~ARMV]; tr = cKDTree(Vb)
    res = {}
    for sd in 'RL':
        ih, dh = inside(V[HV[sd]], Vb, Nb, tr); i_f, _ = inside(V[FV[sd]], Vb, Nb, tr)
        res[sd] = (int(ih.sum()), int(i_f.sum()), float(dh.min()))
    # avant-bras croisés : points de l'avant-bras droit dans le gauche
    trL = cKDTree(V[FV['L']]); x, _ = inside(V[FV['R']], V[FV['L']], N[FV['L']], trL)
    return res, int(x.sum())

def place(k, back, side, up, stag, fing, pole, dip=0.):
    """main droite (s=1) sur le pectoral gauche, main gauche sur le pectoral droit ; stag : la main droite passe au-dessus"""
    sh, d, n = frame(k)
    for s, sd in SIDES:
        sx = 1 if sd == 'R' else -1
        C = sh - d * (back + (0 if sd == 'R' else 3)) - X * sx * side + n * (up + (stag if sd == 'R' else 0))   # paume
        dp = dip if sd == 'R' else 0.                                                  # main du dessus : doigts qui redescendent
        hd = nrm(-X * sx * fing[0] + d * fing[1] - n * dp)                            # doigts vers l'épaule opposée
        k['U' + s] = r2(nrm(-n - hd * (hd @ -n))); k['W' + s] = r2(C - hd * 5); k['F' + s] = r2(C + hd * 4); k['c' + s] = 0.15
        pv = pole[0] * X * sx + pole[1] * d + (pole[2] + (.6 if sd == 'R' else 0)) * n   # coude droit plus haut : avant-bras dessus
        for _ in range(3):
            _, J = joints(k)
            k['E' + s] = r2(two_bone(J['uarm' + sd], np.array(k['W' + s], float), ARM[0], ARM[1], pv))

def score(k):
    res, cross = checks(k)
    pen = sum(a + b for a, b, _ in res.values())
    gap = max(0, res['L'][2] - 1.) * 20 + max(0, res['R'][2] - 1.) * 20
    sh, d, n = frame(k)
    high = sum(max(0., (np.array(k['E' + s], float) - sh) @ n - 6.) for s in '12')   # coudes bas, le long du buste
    return pen * 10 + cross + gap + high, res, cross

def run(back=6., side=9., stag=3., fing=(.85, .5)):
    P3[ID] = json.loads(json.dumps(P3['crunch'])); p = P3[ID]
    best = None
    k0 = p['k'][0]
    for pole in ((.3, -1., .8), (.6, -1., .5), (.5, -.4, .8), (1., -.6, .2), (1., -.3, 0.), (.8, -1., -.2), (1., -1., .3)):
        for up in np.arange(12.5, 17, .5):
            for stg in (3., 4., 5., 6.):
                for dip in (0., .3, .6, .9):
                    place(k0, back, side, up, stg, fing, pole, dip); sc, _, _ = score(k0)
                    if best is None or sc < best[0]: best = (sc, pole, up, stg, dip)
    print('réglage retenu', best)
    _, pole, up, stg, dip = best
    for k in p['k']: place(k, back, side, up, stg, fing, pole, dip)
    p.pop('db', None); p.pop('two', None); p['tool'] = ''

if __name__ == '__main__':
    run()
    for k in P3[ID]['k']:
        res, cross = checks(k)
        print(f"t={k['t']:.3f} " + '  '.join(f"{sd}: main dans le buste {a:3d}, avant-bras {b:3d}, peau à {c:.1f} cm" for sd, (a, b, c) in res.items())
              + f"  avant-bras croisés qui se traversent {cross}")
    D = json.load(open(PJ))
    D['EX']['crunchbw']['pose'] = 'crunchbw'
    D['POSES']['crunchbw'] = D['POSES']['crunch']
    json.dump(P3, open('poses3.json', 'w'), ensure_ascii=False, separators=(',', ':'))
    D['POSES3'] = P3; json.dump(D, open(PJ, 'w'), ensure_ascii=False, separators=(',', ':'))
    print('ok')
