# Pull-over et pull-over au banc (Philippe, 2 janvier 2027 15 h 36, deux captures de la fiche du pull-over, sans texte) :
#  - en haut, l'haltère s'arrêtait au-dessus du cou et du visage ; maintenant au-dessus de la poitrine, bras à la verticale ;
#  - le coude gardait mal son angle (148° à 166°) ; maintenant le même léger pli du début à la fin, l'arc part des épaules ;
#  - les deux mains étaient décalées de 2 cm ; maintenant face à face.
# Lancer : cd tools/corps && python3 fix27.py
import json, copy, numpy as np
from fix4 import two_bone
from fix6 import P3, PJ, joints, r2, nrm, ARM, SIDES
PLI = 158.; HAUT = 97.; N = 8

def arc(id, bas):
    ks = P3[id]['k']; base = ks[0]; out = []
    L = np.sqrt(ARM[0] ** 2 + ARM[1] ** 2 - 2 * ARM[0] * ARM[1] * np.cos(np.radians(PLI)))
    for i in range(N + 1):
        t = i / N; k = copy.deepcopy(base); k['t'] = t; _, J = joints(k); a = np.radians(HAUT + (bas - HAUT) * t)
        for s, sd in SIDES:
            g = 1. if sd == 'R' else -1.; sh = J['uarm' + sd]; dx = abs(sh[0]) - 5.; r = np.sqrt(L * L - dx * dx)
            W = np.array([g * 5., sh[1] + r * np.sin(a), sh[2] - r * np.cos(a)])
            E = two_bone(sh, W, ARM[0], ARM[1], np.array([g, 0., 0.]))
            f = nrm(W - E); u = np.array([np.sign(base['U' + s][0]), 0., 0.]); u = nrm(u - f * (u @ f))
            k['E' + s] = r2(E); k['W' + s] = r2(W); k['U' + s] = [round(float(x), 3) for x in u]
        out.append(k)
    P3[id]['k'] = out; print(id, out[0]['W1'], out[N // 2]['W1'], out[-1]['W1'])

if __name__ == '__main__':
    arc('pull', 10.); arc('pullbench', 5.)
    json.dump(P3, open('poses3.json', 'w'), ensure_ascii=False, separators=(',', ':'))
    D = json.load(open(PJ)); D['POSES3'] = P3; json.dump(D, open(PJ, 'w'), ensure_ascii=False, separators=(',', ':'))
    print('ok')
