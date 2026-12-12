# Formulaire « Sécurité des données » (Play Console) — réponses pour UpRep 1.2

Préparé le 18 novembre 2026 (Philippe, 23 h 15 : « Que pourrait-on encore améliorer avant déploiement ? » ; 23 h 18 : « Yes start »).
Play Console → Règles et programmes → Contenu de l'appli → Sécurité des données → Modifier.

## 1. Collecte et sécurité
- L'appli collecte-t-elle ou partage-t-elle des données utilisateur ? **Oui**
- Toutes les données sont-elles chiffrées en transit ? **Oui** (HTTPS vers Supabase, Anthropic, Google)
- Les utilisateurs peuvent-ils demander la suppression de leurs données ? **Oui** — dans l'appli (Réglages → Compte et sauvegarde → Supprimer mon compte ; chemin corrigé le 3 décembre 2026, Philippe : « OUI ») et sur https://pgragnic.github.io/programme-force-android/suppression.html

## 2. Types de données (cocher « Collectées » ; « Partagées » = **Non** partout)
Anthropic (coach) et Supabase (hébergement) traitent les données pour le compte d'UpRep : pour Google, ce sont des prestataires, pas un partage.

| Catégorie Play | Type | Pourquoi | Facultatif ? |
|---|---|---|---|
| Infos personnelles | Adresse e-mail | Gestion du compte | Oui (compte facultatif) |
| Infos personnelles | Nom | Gestion du compte (connexion Google) | Oui |
| Infos personnelles | ID utilisateur | Gestion du compte, fonctionnalité | Oui |
| Infos personnelles | Autres infos (taille, sexe, année de naissance) | Fonctionnalité (profil) | Oui |
| Santé et remise en forme | Infos sur la santé (gênes, restrictions de santé, zones ménagées, poids du corps) | Fonctionnalité, personnalisation | Oui |
| Santé et remise en forme | Infos sur la remise en forme (séances, charges, pas saisis à la main) | Fonctionnalité, personnalisation | Oui |
| Messages | Autres messages dans l'appli (discussion avec le coach) | Fonctionnalité | Oui (coach réservé aux comptes) |
| Activité dans l'appli | Autres contenus générés par l'utilisateur (avis et idées envoyés depuis l'appli, objectifs du coach) | Fonctionnalité, assistance | Oui |
| Identifiants de l'appareil ou autres | Identifiants de l'appareil (identifiant Android, ANDROID_ID, enregistré avec le compte pour garder les réglages propres à chaque téléphone : thème, langue, rappels ; Store.kt) | Fonctionnalité | Oui (seulement avec un compte) |
| Infos sur les applis et performances | Journaux de plantage | Analyse, correction des plantages | **Non** (envoyés automatiquement, même sans compte, sans lien avec l'identité ; contenu : versions de l'appli et d'Android, marque et modèle du téléphone, heure, trace technique ; e-mails, jetons et identifiants masqués avant l'envoi depuis la 1.2.4, audit de sécurité du 22 novembre) |

Pour chaque type : « Traitées de façon éphémère » = **Non** (sauf rien) ; pas de publicité, pas de marketing.

## 3. Comptes (questions de la même section)
- L'appli permet-elle de créer un compte ? **Oui** — adresse e-mail et mot de passe, ou connexion Google (OAuth) ; compte facultatif.
- Lien de suppression du compte et des données : https://pgragnic.github.io/programme-force-android/suppression.html
- Suppression de certaines données sans supprimer le compte : **Oui** — « Ce que sait le coach » (souvenirs supprimables) et effacement des séances dans l'appli.

Relu le 22 novembre 2026 après l'audit de sécurité (Philippe : « Formulaire sécurité des données ») : aucun nouveau type de données depuis la 1.2 ; seuls changements, le masquage dans les journaux de plantage et cette section Comptes.

Sauvegarde chiffrée de nuit (22 novembre 2026, plan de reprise) : copie de la base gardée 7 jours chez Anthropic, prestataire ; rien à changer dans le formulaire (pas de nouveau type de données, pas de partage, suppression toujours possible). Politique de confidentialité et pages de suppression mises à jour (Philippe : « Ok pour les textes »).

Ajouté le 12 décembre 2026 (revue de l'appli, A2 ; Philippe : « Ok pour le tout ! ») : ligne « Identifiants de l'appareil », absente jusque-là alors que l'identifiant Android est enregistré avec le compte. Politique de confidentialité datée du 12 décembre 2026 : rapports de plantage envoyés même sans compte, connexion Google (nom, e-mail, photo de profil), envois automatiques du coach (suggestion du jour, bilan du lundi) et retrait de l'accord dans Réglages → Coach, identifiant de l'appareil.

## 4. Autres formulaires à vérifier
- Accès à l'appli : « Certaines fonctionnalités sont limitées » → compte de test (e-mail + mot de passe) avec la consigne « Coach : onglet Coach → Parler au coach ».
- Health Connect : retiré de l'appli (Philippe, 26 novembre : « On retire ») ; ne pas déclarer d'autorisations Health Connect dans la Play Console (formulaire « Santé »).
- Politique de confidentialité : https://pgragnic.github.io/programme-force-android/confidentialite.html (mentionne Anthropic et Google).
- Service au premier plan (Règles et programmes → Contenu de l'appli → Autorisations du service de premier plan) : type **specialUse** (« Autre »), pour le minuteur de la séance guidée : voix, bips et boutons sur l'écran verrouillé pendant la séance (AndroidManifest.xml : « Minuteur de séance de musculation guidée (voix, bips, boutons sur l'écran verrouillé) »). Google demande une description de l'usage et une courte vidéo montrant la séance en cours avec la notification et les boutons (écran verrouillé compris).
- Applis de santé (Contenu de l'appli → Applis de santé) : cocher la catégorie « Activité physique et remise en forme » (ou l'intitulé équivalent proposé par la Console) ; pas de Health Connect, pas de dispositif médical.
- Public cible et contenu : **16 ans et plus** uniquement (l'appli le dit au premier lancement et la politique aussi ; la roulette d'année de naissance commence à 16 ans depuis le 12 décembre 2026).

Ajouté le 12 décembre 2026 (Philippe, 14 h 05 : « 2. Oui ») : rapports de plantage effacés automatiquement au bout de 90 jours (supabase/plantages-90j.sql) ; phrase ajoutée à la politique FR et EN.

Ajouté le 12 décembre 2026 (Philippe, 14 h 06 : « A ») : le lien vers la photo de profil Google (avatar_url, picture) est effacé du compte à chaque connexion (supabase/photo-google.sql) : rien à déclarer dans « Photos » ; mention retirée de la politique.
