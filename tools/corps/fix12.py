# Dead bug lesté (Philippe, 10 décembre 2026 8 h 47, capture du détail « Dead bug lesté » ; 8 h 56 : « Ok pour correction » à
# « les bras sont pliés alors que la consigne dit « Bras tendus », et les mains ne sont pas symétriques »).
# Bras presque tendus (coude à 170° environ) à la verticale des épaules, haltère en travers tenu par les deux extrémités,
# paumes contre les disques, gauche = miroir de droite, immobile pendant tout l'exercice (seules les jambes bougent).
# Contrôles : haltère hors du corps, mains hors de l'haltère, symétrie, angle du coude.
# Lancer : cd tools/corps && python3 fix12.py
import json, numpy as np
from fix4 import B, NM, Q_
from fix6 import P3, PJ, joints, nrm, ARM
from fix10 import frame, place, checks, PLATE_X, PLATE_HL, HANDV, in_bell, X

ID = 'dbugw'

def coude(k):
    _, J = joints(k); a = J['uarmR'] - J['farmR']; b = J['handR'] - J['farmR']
    return float(np.degrees(np.arccos(a @ b / np.linalg.norm(a) / np.linalg.norm(b))))

def run(cible=170., fing=(.0, 1.), pole=(1., -.3, 0.)):
    B.skin(Q_(P3[ID]['k'][0]))   # prépare B (décalage vertical) avant le calcul des prises
    for k in P3[ID]['k']:
        sh, d, n = frame(k); best = None
        for h in np.arange(30, 60, .5):
            C = sh + n * h
            for g in np.arange(PLATE_X + PLATE_HL, PLATE_X + PLATE_HL + 8, .25):
                place(k, C, d, n, fing, pole, g)
                out, _, _ = B.skin(Q_(k))
                if not in_bell(out[0][0][HANDV], C).any(): break
            a = coude(k)
            if best is None or abs(a - cible) < abs(best[0] - cible): best = (a, h, g)
        a, h, g = best; place(k, sh + n * h, d, n, fing, pole, g)
    P3[ID]['db'] = ['W1']; P3[ID]['two'] = True

if __name__ == '__main__':
    run()
    for k in P3[ID]['k']:
        pen, hand_in, sym, c = checks(k)
        print(f"t={k['t']:.3f} haltère dans le corps {pen}  main dans l'haltère {hand_in}  asym {sym:.2f}  coude {coude(k):.0f}°")
    json.dump(P3, open('poses3.json', 'w'), ensure_ascii=False, separators=(',', ':'))
    D = json.load(open(PJ)); D['POSES3'] = P3; json.dump(D, open(PJ, 'w'), ensure_ascii=False, separators=(',', ':'))
    print('ok')
