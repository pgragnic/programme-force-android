# Extension triceps couché (Philippe, 2 décembre 2026 12 h 37, capture du lecteur : « Comment tu fais cet exercice ? » ;
# 12 h 38 : « Oui » à la correction du personnage). Le haut des bras partait en arrière de la tête et les haltères passaient
# au-delà, presque au sol (mouvement de pull-over) alors que la consigne est « Coudes fixes pointés vers le plafond ».
# Maintenant : épaules fixes, haut des bras vertical (légèrement incliné vers la tête) et immobile, seuls les avant-bras
# tournent autour du coude, haltères qui descendent jusqu'à côté du front.
# Lancer : cd tools/corps && python3 fix9.py
import json, numpy as np
from fix6 import P3, PJ, joints, r2, nrm, SIDES, ARM

TILT = np.radians(8)      # haut des bras penché vers la tête
BEND = np.radians(105)    # pli du coude en bas (haltères à côté du front, sans toucher la tête)

def skull():
    p = P3['skull']; k0 = json.loads(json.dumps(p['k'][0])); _, J = joints(k0)
    U0 = {s: [np.array(k['U' + s], float) for k in p['k']] for s, _ in SIDES}
    up = np.array([0, np.cos(TILT), -np.sin(TILT)])             # vers le plafond, un peu vers la tête (-z)
    head = np.array([0, -np.sin(TILT), -np.cos(TILT)])          # perpendiculaire, vers la tête
    ks = []
    for i in range(9):
        t = i / 8; k = json.loads(json.dumps(k0)); k['t'] = t
        a = BEND * t; fore = np.cos(a) * up + np.sin(a) * head
        for s, sd in SIDES:
            sh = J['uarm' + sd]; E = sh + up * ARM[0]; W = E + fore * ARM[1]
            k['E' + s] = r2(E); k['W' + s] = r2(W)
            # orientation de la main : celle d'origine, interpolée (0 ; 0,5 ; 1)
            u = U0[s][0] * (1 - 2 * t) + U0[s][1] * 2 * t if t <= .5 else U0[s][1] * (2 - 2 * t) + U0[s][2] * (2 * t - 1)
            k['U' + s] = r2(nrm(u))
        ks.append(k)
    p['k'] = ks

if __name__ == '__main__':
    skull()
    for k in P3['skull']['k']:
        _, J = joints(k)
        print(round(k['t'], 3), 'coude', [round(float(x), 1) for x in J['farmR']], 'poignet', [round(float(x), 1) for x in J['handR']], 'tête', [round(float(x), 1) for x in J['headR' if 'headR' in J else 'head']] if ('head' in J or 'headR' in J) else '')
    json.dump(P3, open('poses3.json', 'w'), ensure_ascii=False, separators=(',', ':'))
    D = json.load(open(PJ)); D['POSES3'] = P3; json.dump(D, open(PJ, 'w'), ensure_ascii=False, separators=(',', ':'))
    print('ok')
