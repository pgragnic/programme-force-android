# Soulevé de terre jambes tendues aux haltères (Philippe, 13 décembre 2026 10 h 20 : « L'animation contredit les consignes affichées
# juste en dessous : • Haltères collés aux cuisses : sur le personnage, ils pendent loin devant, presque au-dessus des orteils. C'est
# exactement le « À éviter : éloigner la charge du corps » • Dos plat : le haut du dos paraît arrondi, avec la tête qui tombe vers le
# bas … d'autant que cet exercice sollicite les lombaires et que ton bas du dos est sensible : l'image doit montrer le bon geste. »).
# Avant : haltères tenus sur les côtés (mains écartées de 52 cm, bras écartés du corps), puis 24 cm devant les chevilles en bas ;
# hanches peu reculées (18 cm) avec un buste très penché, haut du dos arrondi, tête dans le prolongement du haut du dos qui tombe.
# Maintenant : poses refaites à partir de mesures sur le maillage :
#  - haltères en pronation devant les cuisses (mains devant les cuisses, paumes vers les jambes), qui frôlent les cuisses puis les
#    tibias pendant toute la descente : bras tendus, le moins en avant possible sans que l'haltère entre dans les jambes ;
#  - hanches poussées vers l'arrière, genoux légèrement fléchis (de 14° debout à 18° en bas), pieds fixes ;
#  - dos plat du bassin à la nuque : le haut du dos est redressé par rapport au bas du dos pour effacer l'arrondi du personnage ;
#  - nuque dans le prolongement du dos, regard au sol environ 1 m devant ;
#  - descente jusqu'à ce que les haltères passent juste sous les genoux ; même rythme qu'avant (profil de descente gardé).
# Contrôles : mesures avant / après (écart haltère–jambes, haltère par rapport aux orteils, bras, flèche du dos, tête, regard, genoux).
# Lancer : cd tools/corps && python3 fix17.py [image avant / après .png]
import sys, json, numpy as np
from scipy.spatial import cKDTree
from fix4 import B, NM, PB, Q_, two_bone
from fix6 import P3, PJ, joints, r2, nrm, ARM, LEG, SIDES

ID = 'rdl'
HL = np.array(B.hdr['hand']['R']['l'])
ARMV = np.isin(PB, [NM.index(n + s) for n in ('hand', 'finA', 'finB', 'thmb', 'twst', 'farm', 'uarm') for s in 'RL'])
LEGV = np.isin(PB, [NM.index(n + s) for n in ('thgh', 'shin') for s in 'RL'])
TOE = 17.06            # bout des orteils (z du maillage, pieds fixes)
GX = 12.               # prise à 12 cm de l'axe du corps : mains devant les cuisses
CLEAR = .8             # haltère au ras des jambes : 0,8 cm au moins entre l'haltère et le corps
AMIN = -8.             # bras ramenés au plus de 8° en arrière de la verticale (haltères tirés contre les jambes)
L1, L2 = 35.52, 12.48  # bassin → milieu du dos → base du cou (longueurs d'origine)
LH = 18.               # base du cou → tête

def rot(d, a):
    """direction d du plan de profil (y, z) tournée de a degrés vers l'avant (a > 0 : vers l'avant et le bas)"""
    a = np.radians(a); c, s = np.cos(a), np.sin(a); return np.array([0, d[1] * c - d[2] * s, d[1] * s + d[2] * c])

def bell(k, sd):
    """centre, axe et points de surface de l'haltère tenu par la main sd (comme BodyView.dumbbell : poignée dans l'axe des jointures)"""
    R, T = B.solve(Q_(k)); i = NM.index('hand' + sd)
    g = T[i] + R[i] @ B.grip0[sd]; ax = nrm(R[i] @ np.array(B.hdr['hand'][sd]['l']))
    u = nrm(np.cross(ax, [0, 1, 0])) if abs(ax[1]) < .9 else nrm(np.cross(ax, [1, 0, 0])); w = np.cross(ax, u)
    a = np.linspace(0, 2 * np.pi, 24, endpoint=False); pts = []
    for ox, hl, r in ((8., 2.25, 6.5), (-8., 2.25, 6.5), (0., 6., 1.6)):
        for o in np.linspace(ox - hl, ox + hl, 4):
            pts += [g + ax * o + (u * np.cos(t) + w * np.sin(t)) * r for t in a]
    return g, ax, np.array(pts)

def body(k):
    out, R, T = B.skin(Q_(k)); dy = B.dy
    return out[0][0] - [0, dy, 0], out[0][1]   # repère de la pose (pieds à y = 0)

def gap(k, V=None, N=None):
    """écart le plus petit entre les haltères et le corps (bras exclus), négatif si un haltère entre dans le corps ;
    même écart avec les jambes seules (cuisses, tibias)"""
    if V is None: V, N = body(k)
    m = ~ARMV; tr = cKDTree(V[m]); tl = cKDTree(V[LEGV]); res, rl = [], []
    for sd in 'RL':
        _, _, pts = bell(k, sd); d, j = tr.query(pts); ins = (((pts - V[m][j]) * N[m][j]).sum(1) < 0) & (d < 6)
        res.append(-d[ins].max() if ins.any() else d.min()); rl.append(tl.query(pts)[0].min())
    return min(res), min(rl)

def sag(v): return np.degrees(np.arctan2(v[2], v[1]))   # inclinaison vers l'avant par rapport à la verticale (profil)

def mesures(k):
    V, N = body(k); R, T = B.solve(Q_(k)); J = {n: T[NM.index(n)] for n in NM}
    r = {}
    g, _, _ = bell(k, 'R'); r['haltère–corps'], r['haltère–jambes'] = gap(k, V, N)
    r['haltère / orteils'] = g[2] - TOE                                       # négatif : en arrière du bout des orteils
    r['haltère / cheville'] = g[2] - J['footR'][2]
    r['haltère / genou'] = g[1] - J['shinR'][1]                               # négatif : sous le genou
    r['bras / verticale'] = np.degrees(np.arctan2(g[2] - J['uarmR'][2], J['uarmR'][1] - g[1]))   # positif : main devant l'épaule
    r['prise x'] = g[0]
    for sd in 'RL':
        a, b = J['thgh' + sd] - J['shin' + sd], J['foot' + sd] - J['shin' + sd]
        r['genou ' + sd] = 180 - np.degrees(np.arccos(a @ b / np.linalg.norm(a) / np.linalg.norm(b)))
    r['hanches / cheville'] = (J['thghR'][2] + J['thghL'][2]) / 2 - J['footR'][2]
    r['buste / verticale'] = sag(J['neck'] - J['hips'])
    # flèche du dos : profil du dos (milieu du corps) comparé à la droite sacrum → base du cou ; positif = dos rond
    d = nrm(J['neck'] - J['hips']); n = np.array([0, d[2], -d[1]]); L = np.linalg.norm(J['neck'] - J['hips'])
    m = np.isin(PB, [NM.index(x) for x in ('hips', 'spine', 'chest')]) & (np.abs(V[:, 0]) < 3)
    q = V[m] - J['hips']; u, v = q @ d, q @ n; us = np.arange(4, L - 1, 2.); prof = []
    for x in us:
        s = v[np.abs(u - x) < 1.2]; prof.append(s.max() if len(s) else np.nan)
    prof = np.array(prof); line = prof[0] + (prof[-1] - prof[0]) * (us - us[0]) / (us[-1] - us[0])
    r['flèche du dos'] = np.nanmax(prof - line)
    r['haut / bas du dos'] = sag(J['neck'] - J['chest']) - sag(J['chest'] - J['hips'])   # positif : haut du dos plus penché (arrondi)
    r['tête / dos'] = sag(J['head'] - J['neck']) - sag(J['neck'] - J['hips'])           # positif : tête qui tombe
    # regard : axe du visage (vers l'avant au repos), depuis les yeux, jusqu'au sol
    Rh = R[NM.index('head')]; eye = J['head'] + Rh @ np.array([0, 8.5, 9.]); f = Rh @ np.array([0, 0, 1.])
    r['regard au sol devant les orteils'] = (eye[2] + f[2] * eye[1] / -f[1] - TOE) if f[1] < -.02 else np.inf
    return r

# ------------------------------------------------------------------------------------------------------------------------------
K0 = json.loads(json.dumps(P3[ID]['k']))
PROF = [-k['P'][2] / -K0[-1]['P'][2] for k in K0]          # profil de descente d'origine (recul du bassin), gardé

def legs(k, flex):
    """bassin monté ou descendu jusqu'à ce que les genoux soient fléchis de flex degrés, genoux vers l'avant, pieds fixes"""
    D = np.sqrt(LEG[0] ** 2 + LEG[1] ** 2 + 2 * LEG[0] * LEG[1] * np.cos(np.radians(flex)))
    lo, hi = 40., 80.
    for _ in range(30):
        y = (lo + hi) / 2; dl = y - k['P'][1]
        for x in ('P', 'S', 'N', 'H'): k[x] = r2(np.array(k[x]) + [0, dl, 0])
        _, J = joints(k); h = np.linalg.norm(J['thghR'] - k['A1'])
        if h > D: hi = y
        else: lo = y
    _, J = joints(k)
    for s, sd in SIDES:
        k['K' + s] = r2(two_bone(J['thgh' + sd], np.array(k['A' + s], float), LEG[0], LEG[1], np.array([0, 0, 1.])))

def arms(k):
    """bras tendus, le moins en avant possible sans que l'haltère touche le corps (il le frôle) ; prise à GX de l'axe, paumes vers
    les jambes, coudes légèrement vers l'arrière ; gauche = miroir de droite"""
    _, J = joints(k); sh = J['uarmR']; Lw = (ARM[0] + ARM[1]) * .985
    def put(a, xw):
        dr = nrm(np.array([(xw - sh[0]) / Lw, -np.cos(np.radians(a)), np.sin(np.radians(a))]))
        W = sh + dr * Lw; U = nrm(np.array([0, 0, -1.]) - dr * dr[2])
        k['W1'] = r2(W); k['F1'] = r2(W + dr * 9); k['U1'] = r2(U); k['c1'] = .85
        k['E1'] = r2(two_bone(sh, W, ARM[0], ARM[1], np.array([.3, 0, -1.])))
        for x in ('E', 'W', 'F', 'U'): k[x + '2'] = r2(np.array(k[x + '1'], float) * [-1, 1, 1])
        k['c2'] = k['c1']
    xw = GX
    for a in np.arange(-8, 40, .5):
        for _ in range(3):   # prise réelle à GX de l'axe
            put(a, xw); g, _, _ = bell(k, 'R'); xw += GX - g[0]
        if np.degrees(np.arctan2(g[2] - sh[2], sh[1] - g[1])) < AMIN: continue
        e, _ = gap(k)
        if e >= CLEAR: return np.degrees(np.arctan2(g[2] - sh[2], sh[1] - g[1]))
    return a

def pose(k, e, th, hz, f0, f1, dx, hd):
    """e : avancement (0 debout, 1 en bas) ; th : buste penché (°) en bas ; hz : recul du bassin (cm) en bas ; f0, f1 : genoux
    fléchis debout et en bas ; dx : haut du dos redressé par rapport au bas du dos (°) en bas ; hd : tête relevée par rapport au dos (°)"""
    for x in ('A', 'T'): k[x + '2'] = r2(np.array(k[x + '1'], float) * [-1, 1, 1])   # pieds symétriques (le gauche était 2 cm en arrière)
    r = e ** .6   # dos redressé et tête dans l'axe dès le début de la descente
    d = rot(np.array([0, 1., 0]), th * e); du = rot(d, -dx * r); dh = rot(du, -hd * r)
    P = np.array([0., k['P'][1], -hz * e]); S = P + d * L1; N = S + du * L2; H = N + dh * LH
    k['P'], k['S'], k['N'], k['H'] = r2(P), r2(S), r2(N), r2(H)
    legs(k, f0 + (f1 - f0) * e); return arms(k)

PRM = dict(th=66., hz=24., f0=14., f1=18., dx=16., hd=8.)

def run(prm=PRM):
    for k, k0, e in zip(P3[ID]['k'], K0, PROF): pose(k, e, **prm)

def planche(path, avant, apres):
    """image avant / après : profil et trois quarts, départ, milieu, bas (haltères comme dans l'appli)"""
    import rt, render, matplotlib; matplotlib.use('Agg'); import matplotlib.pyplot as plt
    def cyl(c, ax, L, r, n=18):
        u = nrm(np.cross(ax, [0, 1, 0])) if abs(ax[1]) < .9 else nrm(np.cross(ax, [1, 0, 0])); w = np.cross(ax, u)
        a = np.linspace(0, 2 * np.pi, n, endpoint=False); P, Nn, I = [], [], []
        for s in (-1, 1):
            for t in a: P.append(c + ax * s * L / 2 + (u * np.cos(t) + w * np.sin(t)) * r); Nn.append(u * np.cos(t) + w * np.sin(t))
        for i in range(n): j = (i + 1) % n; I += [i, j, n + i, j, n + j, n + i]
        for s, o in ((-1, 0), (1, n)):
            c0 = len(P); P.append(c + ax * s * L / 2); Nn.append(ax * s); I += [x for i in range(n) for x in (c0, o + i, o + (i + 1) % n)]
        return np.array(P), np.array(Nn), np.array(I)
    def draw(p, t, ax, az, title=None):
        Q = {kk: np.asarray(v) for kk, v in rt.at(p, t).items()}; out, R, T = B.skin(Q); ex = []
        for w in p.get('db', []):
            sd = 'R' if w == 'W1' else 'L'; i = NM.index('hand' + sd); g = T[i] + R[i] @ B.grip0[sd] + [0, B.dy, 0]
            a = nrm(R[i] @ np.array(B.hdr['hand'][sd]['l']))
            ex += [cyl(g + a * ox, a, L, r) for ox, L, r in ((0, 12, 1.6), (8, 4.5, 6.5), (-8, 4.5, 6.5))]
        render.G_idx = [g['idx'] for g in B.G] + [I for _, _, I in ex]
        render.view(list(out) + [(P_, N_) for P_, N_, _ in ex], az=az, el=8, ax=ax, title=title)
        ax.set_xlim(-75, 75); ax.set_ylim(-5, 160)
        if az == -90: ax.axvline(0, color='#c0392b', lw=.4, ls=':')
    fig, axs = plt.subplots(2, 6, figsize=(18, 7.2))
    for r_, (nom, p) in enumerate((('Avant', avant), ('Après', apres))):
        for c_, t in enumerate((0, .5, 1)):
            draw(p, t, axs[r_, c_], -90, f"{nom} — {('départ', 'milieu', 'bas')[c_]} (profil)")
            draw(p, t, axs[r_, c_ + 3], -40, f"{nom} — {('départ', 'milieu', 'bas')[c_]} (trois quarts)")
    plt.tight_layout(); plt.savefig(path, dpi=80)

if __name__ == '__main__':
    avant = json.loads(json.dumps(P3[ID])); T_ = (0, 4, 8)
    m0 = [mesures(K0[i]) for i in T_]
    run()
    m1 = [mesures(P3[ID]['k'][i]) for i in T_]
    for n in m0[0]:
        print(f"{n:34s}", '  '.join(f"{a[n]:7.1f} → {b[n]:7.1f}" for a, b in zip(m0, m1)))
    for k in P3[ID]['k']: print(f"t={k['t']:.3f}", ' '.join(f"{n} {v:.1f}" for n, v in mesures(k).items() if n in ('haltère–jambes', 'bras / verticale', 'flèche du dos', 'tête / dos')))
    json.dump(P3, open('poses3.json', 'w'), ensure_ascii=False, separators=(',', ':'))
    D = json.load(open(PJ)); D['POSES3'] = P3; json.dump(D, open(PJ, 'w'), ensure_ascii=False, separators=(',', ':'))
    if len(sys.argv) > 1: planche(sys.argv[1], avant, P3[ID])
    print('ok')
