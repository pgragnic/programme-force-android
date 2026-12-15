# Crunch lesté (Philippe, 14 décembre 2026 12 h 29, deux captures du lecteur : « Crunch lesté ? » ; 15 décembre 18 h 10 :
# « Crunch lesté à corriger »). Défaut : l'haltère était tenu au bas du sternum (12 cm sous les épaules), et vu depuis la tête
# il semblait posé sur le ventre au départ puis filer vers les genoux pendant la montée.
# Maintenant : haltère en travers sur le haut de la poitrine (5 cm sous les épaules), toujours lié au buste ; mains et coudes
# replacés par fix10.run. Le buste et les jambes ne changent pas ; « medcrunch » (médecine-ball) n'est pas modifié.
# Lancer : cd tools/corps && python3 fix18.py
import json
import fix10
from fix10 import P3, PJ

if __name__ == '__main__':
    lift = fix10.run('crunch', False, back=5.)
    print('hauteur de la charge au-dessus des épaules', lift)
    json.dump(P3, open('poses3.json', 'w'), ensure_ascii=False, separators=(',', ':'))
    D = json.load(open(PJ)); D['POSES3'] = P3; json.dump(D, open(PJ, 'w'), ensure_ascii=False, separators=(',', ':'))
    print('ok')
