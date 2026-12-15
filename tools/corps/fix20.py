# Revue complète du personnage (Philippe, 15 décembre 2026 22 h 17 : « Oui pour revue complète »), lot 1 : dos plat sur les exercices
# penchés. La revue des 77 poses contre leurs consignes (« Dos plat », « Dos plat, parallèle au sol ») a montré le même défaut que
# celui corrigé au soulevé de terre jambes tendues (fix17.py) : haut du dos arrondi de 25° par rapport au bas du dos sur tous les
# exercices penchés (soulevé de terre roumain barre et kettlebell, rowing barre, rowing un bras et deux bras, oiseau, swing kettlebell,
# soulevé de terre sur une jambe).
# Correction, pour chaque image clé : bassin fixe, inclinaison globale du buste (bassin → base du cou) gardée, haut du dos redressé
# par rapport au bas du dos de 16° quand le buste est penché à 60° ou plus (proportionnellement entre 10° et 60°), tête qui suit le
# haut du dos ; bras déplacés avec les épaules (la charge suit les mains), sauf la main d'appui du rowing un bras, qui reste sur le
# genou (coude recalculé). Contrôle : python3 check.py (aucune régression) et mesures avant / après.
# Lancer : cd tools/corps && python3 fix20.py
import json, numpy as np
from fix4 import two_bone
from fix6 import P3, PJ, joints, r2, nrm, ARM, SIDES

IDS = ('bbrdl', 'bbrow', 'kbrdl', 'kbswing', 'revfly', 'row1', 'row2', 'sldl')
FIXE = {'row1': '1'}      # main d'appui posée, qui ne bouge pas
DX = 16.                  # redressement du haut du dos en bas du mouvement (fix17 : 25° → 9°)

def rotx(v, a):
    a = np.radians(a); c, s = np.cos(a), np.sin(a); v = np.asarray(v, float)
    return np.array([v[0], v[1] * c - v[2] * s, v[1] * s + v[2] * c])

def sag(v): return np.degrees(np.arctan2(v[2], v[1]))

def dos_plat(k, s_fixe=None):
    P, N, H = (np.array(k[x], float) for x in ('P', 'N', 'H'))
    S = np.array(k['S'], float) if 'S' in k else P + (N - P) * .74
    L1, L2, LH = np.linalg.norm(S - P), np.linalg.norm(N - S), np.linalg.norm(H - N)
    d0, du0, dh0 = nrm(S - P), nrm(N - S), nrm(H - N)
    lean = sag(N - P); r = float(np.clip((lean - 10) / 50, 0, 1)); dx = DX * r
    if dx < .5: return 0.
    def build(a):
        d, du, dh = rotx(d0, a), rotx(du0, a - dx), rotx(dh0, a - dx)
        S2 = P + d * L1; N2 = S2 + du * L2; return S2, N2, N2 + dh * LH
    lo, hi = -dx, dx                                       # inclinaison globale gardée
    for _ in range(40):
        a = (lo + hi) / 2
        if sag(build(a)[1] - P) > lean: hi = a
        else: lo = a
    _, J0 = joints(k); sh0 = {s: J0['uarm' + sd] for s, sd in SIDES}
    S2, N2, H2 = build(a); k['S'], k['N'], k['H'] = r2(S2), r2(N2), r2(H2)
    _, J1 = joints(k)
    for s, sd in SIDES:
        dl = J1['uarm' + sd] - sh0[s]
        if s == s_fixe:                                    # main posée : coude recalculé, main fixe
            k['E' + s] = r2(two_bone(J1['uarm' + sd], np.array(k['W' + s], float), ARM[0], ARM[1],
                                     np.array(k['E' + s], float) - np.array(k['W' + s], float)))
            continue
        for x in ('E', 'W', 'F'):
            if x + s in k: k[x + s] = r2(np.array(k[x + s], float) + dl)
    return dx

if __name__ == '__main__':
    for id in IDS:
        dxs = [dos_plat(k, FIXE.get(id)) for k in P3[id]['k']]
        print(id, 'redressement max', round(max(dxs), 1))
    json.dump(P3, open('poses3.json', 'w'), ensure_ascii=False, separators=(',', ':'))
    D = json.load(open(PJ)); D['POSES3'] = P3; json.dump(D, open(PJ, 'w'), ensure_ascii=False, separators=(',', ':'))
    print('ok')
