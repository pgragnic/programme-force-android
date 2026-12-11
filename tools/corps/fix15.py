# Développé militaire debout (Philippe, 11 décembre 2026 10 h 32, capture de la pause : « Peux-tu vérifier le mouvement de cet exercice ? »).
# Avant : au départ, mains devant le visage, à peine plus écartées que les épaules (haltères croisés devant le front).
# Maintenant : départ haltères à hauteur du menton, sur les côtés de la tête, coudes sous les poignets, avant-bras verticaux,
# légèrement en avant du buste ; montée verticale jusqu'aux bras tendus, haltères qui se rapprochent au-dessus de la tête sans se toucher.
# Lancer : cd tools/corps && python3 fix15.py
import json, numpy as np
from fix4 import elbow
from fix6 import P3, PJ, joints, r2, SIDES

def cible(k, wx, wy, wz, ex, ez):
    for s, sg in (('1', 1.), ('2', -1.)):
        dz = 0. if s == '1' else -2.   # le côté gauche était 2 cm plus en arrière : gardé pour ne pas figer la pose
        k['W' + s] = r2([sg * wx, wy, wz + dz]); k['E' + s] = r2([sg * ex, wy - 22, ez + dz]); elbow(k, s)

def mains(k):
    _, J = joints(k); return J['handR'], J['handL'], J['head'], J['uarmR']

if __name__ == '__main__':
    p = P3['press']['k']
    for k in p: print('avant', k['t'], [np.round(v, 1).tolist() for v in mains(k)])
    cible(p[0], 28., 130., 5., 27., 7.)    # départ
    cible(p[-1], 21., 168., 2., 22., 3.)   # bras tendus
    for k in p: print('après', k['t'], [np.round(v, 1).tolist() for v in mains(k)])
    json.dump(P3, open('poses3.json', 'w'), ensure_ascii=False, separators=(',', ':'))
    D = json.load(open(PJ)); D['POSES3'] = P3; json.dump(D, open(PJ, 'w'), ensure_ascii=False, separators=(',', ':'))
