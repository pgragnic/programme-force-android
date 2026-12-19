# Superman lesté (Philippe, 19 décembre 2026 17 h 53 : « Est-ce que les exercices au poids du corps ont encore un intérêt ? » ;
# 17 h 55 : « Conseil! » puis « Option B ») : variante plus dure du superman, haltère tenu à deux mains, bras tendus devant.
# Pose : celle du superman (buste, jambes, tête), mains rapprochées qui tiennent l'haltère par les deux extrémités
# (paumes contre les disques, comme le crunch lesté, fix10.py) ; haltère en travers devant la tête, jamais sous le sol
# (au départ, posé au sol : centre à la hauteur du rayon des disques).
# Lancer : cd tools/corps && python3 fix23.py
import json, numpy as np
import fix10
from fix10 import P3, PJ, grips, checks, PLATE_X, PLATE_HL, PLATE_R, X
from fix6 import joints, r2, nrm

ID = 'supermanw'

def run():
    fix10.B.skin(fix10.Q_(P3['superman']['k'][0]))   # B.dy (hauteur du corps au-dessus du sol) est posé par skin
    P3[ID] = json.loads(json.dumps(P3['superman'])); p = P3[ID]
    for k in p['k']:
        _, J = joints(k); sh = (J['uarmR'] + J['uarmL']) / 2
        d = nrm(sh - np.array(k['P'], float)); n = nrm(np.cross(X, d))     # n vers le sol (à plat ventre)
        gr, gl = grips(k); C = (gr + gl) / 2
        # un peu plus près des épaules : mains rapprochées sur l'haltère, bras toujours presque tendus
        C = C - d * 2.
        C[1] = max(C[1], PLATE_R + .3)                                      # haltère au-dessus du sol
        g0 = PLATE_X + PLATE_HL
        for g in np.arange(g0, g0 + 6, .25):
            fix10.place(k, C, d, n, (1., -.25), (1., 0., -.6), g)
            pen, hand_in, sym, c = checks(k)
            if hand_in < 150: break                                        # doigts qui débordent à peine sur le bord des disques
    p['db'] = ['W1']; p['two'] = True

if __name__ == '__main__':
    run()
    for k in P3[ID]['k']:
        pen, hand_in, sym, c = checks(k); gr, gl = grips(k)
        print(f"t={k['t']:.2f} charge dans le corps {pen:3d}  main dans la charge {hand_in:3d}  asym {sym:.2f}  "
              f"centre {np.round(c, 1)}  écart des mains {np.linalg.norm(gr - gl):.1f}")
    json.dump(P3, open('poses3.json', 'w'), ensure_ascii=False, separators=(',', ':'))
    D = json.load(open(PJ)); D['POSES3'] = P3; json.dump(D, open(PJ, 'w'), ensure_ascii=False, separators=(',', ':'))
    print('ok')
