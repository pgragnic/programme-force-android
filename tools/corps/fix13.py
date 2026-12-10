# Dead bugs, tête et épaules au sol (Philippe, 10 décembre 2026 10 h 51 : « Pour le dead big lesté, quel doit être là position de le tête
# et des épaules ? » ; 10 h 52 : « Oui » à la correction des deux dead bugs et à la consigne « Tête et épaules au sol »).
# Avant : le buste montait du bassin vers les épaules (omoplates 2 à 3 cm, épaules 6 à 7 cm, tête 8 cm au-dessus du sol).
# Maintenant : bassin, omoplates et arrière de la tête posés, buste immobile pendant tout l'exercice ; bras recalculés depuis les
# épaules (haltère à la verticale des épaules pour le dead bug lesté) ; les jambes ne changent pas.
# Lancer : cd tools/corps && python3 fix13.py
import json, numpy as np
from scipy.optimize import minimize
import fix12
from fix4 import B, NM, PB, Q_, two_bone
from fix6 import P3, PJ, joints, r2, SIDES, ARM

def bas(k):
    """point le plus bas de chaque partie (cm au-dessus du sol)"""
    out, _, _ = B.skin(Q_(k)); V = out[0][0]
    f = lambda *n: float(V[np.isin(PB, [NM.index(x) for x in n]), 1].min())
    return dict(bassin=f('hips'), lombes=f('spine'), omoplates=f('chest'), epaules=f('clavR', 'clavL'), tete=f('head'))

def buste(k, a, b, c):
    """a, b, c : pente (degrés) du bas du dos, du haut du dos et de la tête"""
    P = np.array(k['P'], float); u = lambda d: np.array([0, np.sin(np.radians(d)), -np.cos(np.radians(d))])
    S = P + u(a) * 37; N = S + u(b) * 13; H = N + u(c) * 16
    k['S'], k['N'], k['H'] = r2(S), r2(N), r2(H)

def cout(x, ks):
    e = 0
    for k in ks:
        buste(k, *x); q = bas(k)
        e += q['bassin'] ** 2 + q['omoplates'] ** 2 + q['tete'] ** 2 + .15 * q['epaules'] ** 2
    return e + .02 * (x[1] - x[0]) ** 2 + .01 * (x[2] - x[1]) ** 2

def run():
    avant = {id: [joints(k)[1] for k in P3[id]['k']] for id in ('deadbug', 'dbugw')}
    ks = [json.loads(json.dumps(k)) for k in P3['dbugw']['k']]
    x = minimize(cout, [0., 0., 0.], args=(ks,), method='Nelder-Mead',
                 options=dict(xatol=.05, fatol=.01, initial_simplex=[[0, 0, 0], [-4, 0, 0], [0, -6, 0], [0, 0, -12]])).x
    for id in avant:
        for k, J0 in zip(P3[id]['k'], avant[id]):
            buste(k, *x)
            if id == 'deadbug':   # bras : même geste, épaules plus basses
                _, J = joints(k)
                for s, sd in SIDES:
                    d = J['uarm' + sd] - J0['uarm' + sd]; o = np.array(k['E' + s]) - (J0['uarm' + sd] + k['W' + s]) / 2
                    for n in ('E', 'W', 'F'):
                        if n + s in k: k[n + s] = r2(np.array(k[n + s]) + d)
    for id in avant:   # pied droit très légèrement détendu : la cheville reste sous la limite du contrôle (32°)
        for k in P3[id]['k']: k['T1'] = r2(np.array(k['T1']) + [0, 0, .6])
    # haltère à la verticale des épaules
    def droit(k):
        _, J = joints(k); return (J['uarmR'] + J['uarmL']) / 2, np.array([0, 0, -1.]), np.array([0, 1., 0])
    fix12.frame = droit; fix12.run()
    return x

if __name__ == '__main__':
    for id in ('deadbug', 'dbugw'): print('avant', id, [{n: round(v, 1) for n, v in bas(k).items()} for k in P3[id]['k']])
    print('pentes', run().round(1))
    for id in ('deadbug', 'dbugw'): print('après', id, [{n: round(v, 1) for n, v in bas(k).items()} for k in P3[id]['k']])
    for k in P3['dbugw']['k']:
        pen, hand_in, sym, c = fix12.checks(k); print(f"t={k['t']} haltère dans le corps {pen}  main dans l'haltère {hand_in}  asym {sym:.2f}  coude {fix12.coude(k):.0f}°")
    for k in P3['deadbug']['k']:
        out, _, _ = B.skin(Q_(k)); V = out[0][0]; print('mains, point bas', [round(float(V[np.isin(PB, [NM.index(n + s) for n in ('hand', 'finA', 'finB')]), 1].min()), 1) for s in 'RL'])
    json.dump(P3, open('poses3.json', 'w'), ensure_ascii=False, separators=(',', ':'))
    D = json.load(open(PJ)); D['POSES3'] = P3
    for id in ('deadbug', 'dbugw'):
        for c in (D['EX'][id]['cues'], D['CUEX'].get(id, {}).get('t', [])):
            if c and 'Tête et épaules au sol' not in c: c.insert(1, 'Tête et épaules au sol')
    D['EN']['Tête et épaules au sol'] = 'Head and shoulders on the floor'
    json.dump(D, open(PJ, 'w'), ensure_ascii=False, separators=(',', ':'))
    print('ok')
