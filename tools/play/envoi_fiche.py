"""Envoi de la fiche Google Play (textes FR / EN, captures en option) par l'API Google Play Developer.
Demande de Philippe, 3 décembre 2026 8 h 16 : « Peux-tu mettre à jour Play Console ? » ; fiche B retenue (8 h 15 : « On part sur la fiche B »).
Lancé par le workflow « Fiche Play » (.github/workflows/fiche.yml). La clé du compte de service arrive par la variable PLAY_JSON
(secret GitHub) et n'est jamais affichée.

Usage : python3 tools/play/envoi_fiche.py <textes oui|non> <captures oui|non> [essai]
  essai : prépare la modification puis l'abandonne sans rien enregistrer (vérification des droits)."""
import json, os, re, sys
from google.oauth2 import service_account
from google.auth.transport.requests import AuthorizedSession

PKG = 'fr.pgragnic.force'
API = f'https://androidpublisher.googleapis.com/androidpublisher/v3/applications/{PKG}'
UP = f'https://androidpublisher.googleapis.com/upload/androidpublisher/v3/applications/{PKG}'
ROOT = os.path.join(os.path.dirname(__file__), '../..')
LANGS = {'fr-FR': 'fr', 'en-US': 'en'}  # langue Play → suffixe des fichiers de distribution/play
if os.environ.get('LANGUES'): LANGS = {k: v for k, v in LANGS.items() if k in os.environ['LANGUES'].split(',')}


def lire_fiche(suffixe):
    """fiche-fr.txt / fiche-en.txt : TITRE, DESCRIPTION COURTE, DESCRIPTION LONGUE (ou TITLE, SHORT…, FULL…)."""
    txt = open(os.path.join(ROOT, f'distribution/play/fiche-{suffixe}.txt'), encoding='utf-8').read()
    parts = re.split(r'^(TITRE|TITLE|DESCRIPTION COURTE|SHORT DESCRIPTION|DESCRIPTION LONGUE|FULL DESCRIPTION)\b.*$', txt, flags=re.M)
    champs = {}
    for i in range(1, len(parts), 2):
        cle = {'TITRE': 'title', 'TITLE': 'title', 'DESCRIPTION COURTE': 'shortDescription', 'SHORT DESCRIPTION': 'shortDescription',
               'DESCRIPTION LONGUE': 'fullDescription', 'FULL DESCRIPTION': 'fullDescription'}[parts[i]]
        champs[cle] = parts[i + 1].strip()
    for cle, maxi in (('title', 30), ('shortDescription', 80), ('fullDescription', 4000)):
        if cle not in champs or not champs[cle]: sys.exit(f'fiche-{suffixe}.txt : {cle} manquant')
        if len(champs[cle]) > maxi: sys.exit(f'fiche-{suffixe}.txt : {cle} trop long ({len(champs[cle])} > {maxi})')
    return champs


def ok(r, quoi):
    if r.status_code >= 300:
        try: msg = r.json().get('error', {}).get('message', '')
        except ValueError: msg = r.text[:300]
        sys.exit(f'{quoi} : HTTP {r.status_code} - ' + msg.replace('{', '(').replace('}', ')'))
    return r.json() if r.content else {}


def main():
    textes, captures = sys.argv[1] == 'oui', sys.argv[2] == 'oui'
    essai = len(sys.argv) > 3 and sys.argv[3] == 'essai'
    fiches = {lang: lire_fiche(s) for lang, s in LANGS.items()}  # contrôle des longueurs avant tout envoi
    for lang, f in fiches.items():
        print(f'{lang} : titre {len(f["title"])}, courte {len(f["shortDescription"])}, longue {len(f["fullDescription"])} caractères')

    cred = service_account.Credentials.from_service_account_info(
        json.loads(os.environ['PLAY_JSON']), scopes=['https://www.googleapis.com/auth/androidpublisher'])
    s = AuthorizedSession(cred)
    edit = ok(s.post(f'{API}/edits'), 'Ouverture de la modification')['id']
    print('Modification ouverte')
    existantes = [l.get('language') for l in ok(s.get(f'{API}/edits/{edit}/listings'), 'Liste des fiches').get('listings', [])]
    print('Fiches déjà dans la Play Console :', ', '.join(existantes) or 'aucune')
    try:
        if textes:
            for lang, f in fiches.items():
                ok(s.put(f'{API}/edits/{edit}/listings/{lang}', json={'language': lang, **f}), f'Fiche {lang}')
                print(f'Textes {lang} envoyés')
        if captures:
            for lang, suf in LANGS.items():
                imgs = sorted(p for p in os.listdir(os.path.join(ROOT, 'distribution/play'))
                              if re.fullmatch(rf'uprep-play-{suf}-\d+\.png', p))
                if not imgs: sys.exit(f'Aucune capture uprep-play-{suf}-N.png')
                ok(s.delete(f'{API}/edits/{edit}/listings/{lang}/phoneScreenshots'), f'Anciennes captures {lang}')
                for p in sorted(imgs, key=lambda n: int(re.search(r'-(\d+)\.png$', n).group(1))):
                    data = open(os.path.join(ROOT, 'distribution/play', p), 'rb').read()
                    ok(s.post(f'{UP}/edits/{edit}/listings/{lang}/phoneScreenshots?uploadType=media',
                              data=data, headers={'Content-Type': 'image/png'}), f'Capture {p}')
                print(f'{len(imgs)} captures {lang} envoyées')
        if os.environ.get('VISUELS') == 'oui':
            import io
            from PIL import Image
            for lang, suf in LANGS.items():
                # icône 512 px en PNG 32 bits (avec transparence), bannière 1024 x 500 de la langue
                for kind, fichier, rgba in (('icon', 'uprep-icone-512.png', True), ('featureGraphic', f'uprep-banniere-{suf}.png', False)):
                    im = Image.open(os.path.join(ROOT, 'distribution/play', fichier))
                    buf = io.BytesIO(); (im.convert('RGBA') if rgba else im.convert('RGB')).save(buf, 'PNG')
                    ok(s.delete(f'{API}/edits/{edit}/listings/{lang}/{kind}'), f'Ancien {kind} {lang}')
                    ok(s.post(f'{UP}/edits/{edit}/listings/{lang}/{kind}?uploadType=media', data=buf.getvalue(),
                              headers={'Content-Type': 'image/png'}), f'{kind} {lang}')
                print(f'Icône et bannière {lang} envoyées')
        if essai:
            s.delete(f'{API}/edits/{edit}'); print('Essai : modification abandonnée, rien enregistré'); return
        ok(s.post(f'{API}/edits/{edit}:commit'), 'Enregistrement')
        print('Fiche enregistrée dans la Play Console')
    except SystemExit:
        s.delete(f'{API}/edits/{edit}'); raise


if __name__ == '__main__':
    main()
