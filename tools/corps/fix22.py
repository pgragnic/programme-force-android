# Floor press (Philippe, 18 décembre 2026 19 h 52, deux captures de la pause : « Est-ce que le mouvement est bon? ») :
#  - en bas, coudes presque en croix (environ 75° à 90° du buste, légèrement vers la tête) alors que les consignes disent
#    « Coudes à 45° du corps » ; maintenant bras à 45° du buste vers les pieds, coudes posés au sol, poignets au-dessus des coudes ;
#  - en haut, haltères au-dessus du visage (poignets environ 17 unités vers la tête par rapport aux épaules, bras penchés) ;
#    maintenant bras presque tendus à la verticale, haltères au-dessus des épaules.
# Lancer : cd tools/corps && python3 fix22.py
import json, numpy as np
from fix4 import two_bone
from fix6 import P3, PJ, joints, r2, nrm, ARM, SIDES

def floor():
    ks = P3['floor']['k']
    for k in ks:
        _, J = joints(k)
        for s, sd in SIDES:
            g = 1. if sd == 'R' else -1.; sh = J['uarm' + sd]
            if k['t'] < .5:
                # bas : bras à 45° du buste, coude sur le sol (même hauteur qu'avant), avant-bras vertical
                ey = float(k['E' + s][1]); h = np.sqrt(max(ARM[0] ** 2 - (sh[1] - ey) ** 2, 1.))
                E = np.array([sh[0] + g * h * np.sin(np.radians(45)), ey, sh[2] + h * np.cos(np.radians(45))])
                W = E + nrm([0., 1., -.2]) * ARM[1]          # poignet au-dessus du coude, haltère au niveau du bas de la poitrine
            else:
                # haut : bras presque tendus à la verticale, poignets au-dessus des épaules (un peu vers les pieds)
                W = sh + nrm([g * .04, 1., .06]) * (ARM[0] + ARM[1]) * .97
                E = two_bone(sh, W, ARM[0], ARM[1], np.array([g, 0., .4]))
            k['E' + s] = r2(E); k['W' + s] = r2(W)

if __name__ == '__main__':
    floor()
    json.dump(P3, open('poses3.json', 'w'), ensure_ascii=False, separators=(',', ':'))
    D = json.load(open(PJ)); D['POSES3'] = P3; json.dump(D, open(PJ, 'w'), ensure_ascii=False, separators=(',', ':'))
    print('ok')
