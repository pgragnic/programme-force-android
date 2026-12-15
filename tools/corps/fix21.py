# Revue complète du personnage (Philippe, 15 décembre 2026 22 h 17 : « Oui pour revue complète »), lot 2 : poses qui contredisent
# leurs consignes, vues sur la planche des 77 poses.
#  - dips : on voyait un personnage debout entre les barres, jambes tendues vers le sol ; maintenant genoux pliés et pieds en
#    arrière pendant tout le mouvement, le personnage est clairement suspendu aux barres (« Remonte bras tendus »).
#  - pompes sur les genoux (incline) : au départ, fesses en l'air (bassin 19 cm au-dessus de la ligne genoux–épaules) ; maintenant
#    bassin sur la ligne genoux–épaules à chaque image (« Corps gainé des genoux à la tête », « Laisser le bassin s'affaisser »).
#  - pont fessier unilatéral (bridge) : jambe libre levée 20° plus haut que la cuisse d'appui, presque à la verticale vue de face ;
#    maintenant tendue dans le prolongement de la cuisse d'appui (« Bassin bien aligné »).
#  - chaise contre le mur (wallsit) : mains posées sur les cuisses, exactement le « À éviter : Pousser sur les cuisses avec les
#    mains » ; maintenant bras tendus devant soi à hauteur d'épaules, paumes vers le sol (bras le long du corps : mains collées
#    aux cuisses, vu sur la planche).
# Lancer : cd tools/corps && python3 fix21.py
import json, numpy as np
from fix4 import two_bone
from fix6 import P3, PJ, joints, r2, nrm, ARM, LEG, SIDES

def mirror(v): return r2(np.array(v, float) * [-1, 1, 1])

def dips():
    # genoux pliés à 90°, cuisses un peu vers l'avant, tibias vers l'arrière, pieds pointés
    th = nrm([0, -np.cos(np.radians(20)), np.sin(np.radians(20))]); sh = nrm([0, -np.cos(np.radians(75)), -np.sin(np.radians(75))])
    ft = nrm([0, -.55, -.83])
    for k in P3['dips']['k']:
        for _ in range(2):
            _, J = joints(k)
            for s, sd in SIDES:
                h = J['thgh' + sd]; K = h + th * LEG[0]; A = K + sh * LEG[1]
                k['K' + s] = r2(K); k['A' + s] = r2(A); k['T' + s] = r2(A + ft * 12)

def incline():
    ks = P3['incline']['k']; sh0s, poles, dzs = [], [], []
    for k in ks:
        _, J0 = joints(k); sh0 = {sd: J0['uarm' + sd] for _, sd in SIDES}; sh0s.append(sh0)
        poles.append({s: np.array(k['E' + s], float) - (sh0[sd] + np.array(k['W' + s], float)) / 2 for s, sd in SIDES})
        for _ in range(4):
            _, J = joints(k)
            Kj = (J['shinR'] + J['shinL']) / 2; Hj = (J['thghR'] + J['thghL']) / 2; N = np.array(k['N'], float)
            u = nrm(N - Kj); tgt = Kj + u * np.linalg.norm(Hj - Kj) + np.array([0, 1.5, 0])   # léger gainage, pas de creux
            dl = tgt - Hj; dl[0] = 0
            for x in ('P', 'S'):
                if x in k: k[x] = r2(np.array(k[x], float) + dl)
        _, J = joints(k); dzs.append(np.mean([J['uarm' + sd][2] - sh0[sd][2] for _, sd in SIDES]))
    # les épaules ont avancé en redressant le bassin : mains avancées au sol d'un même écart sur tout le mouvement (elles ne
    # glissent pas), coudes recalculés dans la même direction qu'avant
    dz = float(dzs[0])                          # mains sous les épaules en haut du mouvement
    for k, pole in zip(ks, poles):
        _, J = joints(k)
        for s, sd in SIDES:
            for x in ('W', 'F'):
                if x + s in k: k[x + s] = r2(np.array(k[x + s], float) + [0, 0, dz])
            k['E' + s] = r2(two_bone(J['uarm' + sd], np.array(k['W' + s], float), ARM[0], ARM[1], pole[s]))

def bridge():
    for k in P3['bridge']['k']:
        _, J = joints(k); d = nrm(J['shinR'] - J['thghR']); d[0] = 0; d = nrm(d)
        h = J['thghL']; ft = np.array(k['T2'], float) - np.array(k['A2'], float)
        K = h + d * LEG[0]; A = K + d * LEG[1]
        # pied dans le prolongement de la jambe (pointe tendue, comme avant par rapport au tibia)
        f = np.array([0, d[2], -d[1]]); f = f if f[1] > 0 else -f          # pied à angle droit de la jambe, orteils vers le haut
        k['K2'] = r2(K); k['A2'] = r2(A); k['T2'] = r2(A + nrm(f * .8 + d * .2) * np.linalg.norm(ft))

def wallsit():
    for k in P3['wallsit']['k']:
        _, J = joints(k)
        for s, sd in SIDES:
            sgn = 1 if sd == 'R' else -1; sh = J['uarm' + sd]
            W = sh + nrm([-sgn * .12, -.08, 1.]) * (ARM[0] + ARM[1]) * .97; k['W' + s] = r2(W)
            k['E' + s] = r2(two_bone(sh, W, ARM[0], ARM[1], np.array([sgn * 1., -.3, 0])))
            k['U' + s] = [0.0, -1.0, 0.0]
            if 'F' + s in k: k['F' + s] = r2(W + nrm(W - sh) * 9)

if __name__ == '__main__':
    dips(); incline(); bridge(); wallsit()
    json.dump(P3, open('poses3.json', 'w'), ensure_ascii=False, separators=(',', ':'))
    D = json.load(open(PJ)); D['POSES3'] = P3; json.dump(D, open(PJ, 'w'), ensure_ascii=False, separators=(',', ':'))
    print('ok')
