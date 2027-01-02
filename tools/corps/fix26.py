# Développé au sol kettlebell (Claude, 1er janvier 2027, même défaut que le développé au sol barre, fix25.py ; Philippe, 2 janvier 2027 11 h 51 :
# « Oui aux 2 questions ») : coude au-dessus de la ligne des épaules, kettlebell au-dessus du visage en haut, buste qui flottait au-dessus du sol.
# Maintenant même corps et même bras droit que le floor press (fix22.py) : coude à 45° posé au sol, poignet au-dessus du coude, puis bras presque
# tendu au-dessus de l'épaule. Bras gauche au repos, à plat sur le sol.
# Lancer : cd tools/corps && python3 fix26.py
import json, copy, numpy as np
from fix6 import P3, PJ, joints, r2, nrm, ARM

def kbfloor():
    old = P3['kbfloor']['k'][0]; ks = copy.deepcopy(P3['floor']['k'])
    for k in ks:
        _, J = joints(k); sh = J['uarmL']; ey = float(ks[0]['E2'][1])
        h = np.sqrt(max(ARM[0] ** 2 - (sh[1] - ey) ** 2, 1.)); a = np.radians(30)
        E = np.array([sh[0] - h * np.sin(a), ey, sh[2] + h * np.cos(a)])
        k['E2'] = r2(E); k['W2'] = r2(E + nrm([-.1, 0., 1.]) * ARM[1]); k['U2'] = old['U2']; k['c2'] = old['c2']
        print(k['t'], {n: k[n] for n in ('E1', 'W1', 'E2', 'W2')})
    P3['kbfloor']['k'] = ks

if __name__ == '__main__':
    kbfloor()
    json.dump(P3, open('poses3.json', 'w'), ensure_ascii=False, separators=(',', ':'))
    D = json.load(open(PJ)); D['POSES3'] = P3; json.dump(D, open(PJ, 'w'), ensure_ascii=False, separators=(',', ':'))
    print('ok')
