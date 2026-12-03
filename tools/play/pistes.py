"""Pistes Google Play : liste des versions par piste, et nettoyage du test interne.
Philippe, 3 décembre 2026 14 h 43 : « Mais ne garde que le bundle le plus récent, supprime les autres » (après « Non restons sur internal testing »).
Lancé par le workflow « Pistes Play » (.github/workflows/pistes.yml). Clé du compte de service dans PLAY_JSON, jamais affichée.

Usage : python3 tools/play/pistes.py liste | nettoie | brouillon-alpha
  brouillon-alpha : retire le brouillon de la piste de test fermé (alpha).
  nettoie : sur la piste internal, une seule version reste, celle du paquet au code le plus haut (notes de version gardées)."""
import json, os, sys
from google.oauth2 import service_account
from google.auth.transport.requests import AuthorizedSession

PKG = 'fr.pgragnic.force'
API = f'https://androidpublisher.googleapis.com/androidpublisher/v3/applications/{PKG}'


def ok(r, quoi):
    if r.status_code >= 300:
        try: msg = r.json().get('error', {}).get('message', '')
        except ValueError: msg = r.text[:300]
        sys.exit(f'{quoi} : HTTP {r.status_code} - ' + msg.replace('{', '(').replace('}', ')'))
    return r.json() if r.content else {}


def montre(tracks):
    for t in tracks:
        print(f"Piste {t['track']} :")
        for rel in t.get('releases', []) or [{'name': '(vide)'}]:
            print(f"  - {rel.get('name', '')} | statut {rel.get('status', '')} | codes {', '.join(rel.get('versionCodes', [])) or 'aucun'}")


def main():
    mode = sys.argv[1]
    cred = service_account.Credentials.from_service_account_info(
        json.loads(os.environ['PLAY_JSON']), scopes=['https://www.googleapis.com/auth/androidpublisher'])
    s = AuthorizedSession(cred)
    edit = ok(s.post(f'{API}/edits'), 'Ouverture de la modification')['id']
    try:
        tracks = ok(s.get(f'{API}/edits/{edit}/tracks'), 'Liste des pistes').get('tracks', [])
        montre(tracks)
        if mode not in ('nettoie', 'brouillon-alpha'):
            s.delete(f'{API}/edits/{edit}'); return
        if mode == 'brouillon-alpha':
            # test fermé : retrait du brouillon (anciens paquets 1002, 1004, 1005), seules les versions non brouillon restent
            t = next(t for t in tracks if t['track'] == 'alpha')
            reste = [r for r in t.get('releases', []) if r.get('status') != 'draft']
            ok(s.put(f'{API}/edits/{edit}/tracks/alpha', json={'track': 'alpha', 'releases': reste}), 'Piste alpha')
            ok(s.post(f'{API}/edits/{edit}:commit'), 'Enregistrement')
            print('Test fermé : brouillon retiré'); return
        t = next(t for t in tracks if t['track'] == 'internal')
        rels = [r for r in t.get('releases', []) if r.get('versionCodes')]
        haut = max(int(c) for r in rels for c in r['versionCodes'])
        garde = next(r for r in rels if str(haut) in r['versionCodes'])
        garde = {**garde, 'versionCodes': [str(haut)]}
        ok(s.put(f'{API}/edits/{edit}/tracks/internal', json={'track': 'internal', 'releases': [garde]}), 'Piste internal')
        ok(s.post(f'{API}/edits/{edit}:commit'), 'Enregistrement')
        print(f'Test interne : seul le paquet {haut} ({garde.get("name", "")}) est gardé')
    except SystemExit:
        s.delete(f'{API}/edits/{edit}'); raise


if __name__ == '__main__':
    main()
