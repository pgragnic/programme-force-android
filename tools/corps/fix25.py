# Développé au sol barre (Philippe, 1er janvier 2027 16 h 23, deux captures de la pause, sans texte) : même défaut que le floor press (fix22.py) :
#  - en bas, bras presque en croix, barre au-dessus du cou ; maintenant coudes à 45° du buste, posés au sol, barre au-dessus du bas de la poitrine ;
#  - en haut, barre au-dessus du visage ; maintenant bras presque tendus, barre au-dessus des épaules.
# Les deux mains gardent le même écart sur la barre du début à la fin, et la barre reste droite (même hauteur, même profondeur des deux côtés).
# Lancer : cd tools/corps && python3 fix25.py
import json, numpy as np
from fix4 import two_bone
from fix6 import P3, PJ, joints, r2, nrm, ARM, SIDES
GRIP = 25.   # demi-écart des mains : un peu plus large que les épaules

def bbfloor():
    for k in P3['bbfloor']['k']:
        _, J = joints(k); A, B = J['uarmR'], J['uarmL']; L = (ARM[0] + ARM[1]) * .97
        sy, sz, sx = (A[1] + B[1]) / 2, (A[2] + B[2]) / 2, (abs(A[0]) + abs(B[0])) / 2
        ey = (k['E1'][1] + k['E2'][1]) / 2
        for s, sd in SIDES:
            g = 1. if sd == 'R' else -1.; sh = J['uarm' + sd]
            if k['t'] < .5:
                h = np.sqrt(max(ARM[0] ** 2 - (sy - ey) ** 2, 1.))
                E = np.array([g * (sx + h * np.sin(np.radians(45))), ey, sz + h * np.cos(np.radians(45))])
                dx = g * GRIP - E[0]; dz = -.15 * ARM[1]
                W = E + np.array([dx, np.sqrt(ARM[1] ** 2 - dx * dx - dz * dz), dz])
            else:
                dx = GRIP - sx; dz = .06 * L
                W = np.array([g * GRIP, sy + np.sqrt(L * L - dx * dx - dz * dz), sz + dz])
                E = two_bone(sh, W, ARM[0], ARM[1], np.array([g, 0., .4]))
            k['E' + s] = r2(E); k['W' + s] = r2(W)
        print(k['t'], 'épaule', sx, sy, sz, {n: k[n] for n in ('E1', 'W1', 'E2', 'W2')})

if __name__ == '__main__':
    bbfloor()
    json.dump(P3, open('poses3.json', 'w'), ensure_ascii=False, separators=(',', ':'))
    D = json.load(open(PJ)); D['POSES3'] = P3; json.dump(D, open(PJ, 'w'), ensure_ascii=False, separators=(',', ':'))
    print('ok')
