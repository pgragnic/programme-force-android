# Crunch medicine ball (Philippe, 15 décembre 2026 18 h 26, à « le crunch medicine ball a peut-être le même défaut que le crunch
# lesté (ballon tenu bas sur le sternum) » : « Peux-tu vérifier ? » ; 18 h 39 : « Ok pour envoyer sur dépôt »). Défaut confirmé :
# ballon tenu 12 cm sous les épaules (bas du sternum), qui semblait posé sur le ventre puis filer vers les genoux vu depuis la tête.
# Maintenant : ballon contre le haut de la poitrine, 6 cm sous les épaules (1 cm plus bas que l'haltère du crunch lesté, fix18.py,
# pour ne pas frôler le menton en haut), toujours lié au buste ; mains et coudes replacés par fix10.run. Buste et jambes inchangés.
# Lancer : cd tools/corps && python3 fix19.py
import json
import fix10
from fix10 import P3, PJ

if __name__ == '__main__':
    lift = fix10.run('medcrunch', True, back=6.)
    print('hauteur du ballon au-dessus des épaules', lift)
    json.dump(P3, open('poses3.json', 'w'), ensure_ascii=False, separators=(',', ':'))
    D = json.load(open(PJ)); D['POSES3'] = P3; json.dump(D, open(PJ, 'w'), ensure_ascii=False, separators=(',', ':'))
    print('ok')
