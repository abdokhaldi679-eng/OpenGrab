# Recon map : SnapTube Premium (Android)

Scope : cœur du produit — trouver/analyser un média, choisir un format, télécharger, lire, gérer ses fichiers + module Statuts WhatsApp. Objectif : reconstruire une application **sans publicité ni traqueur**, code original, sans réutiliser le code, les assets, le nom, les logos ni les endpoints de SnapTube.
Pour : usage personnel de l'utilisateur (sa propre application).
Date : 2026-12-18

## Sources

| # | source | URL | notes |
| --- | --- | --- | --- |
| 1 | APK fourni par l'utilisateur (analyse statique) | `Downloads/Click_me_to_install_SnapTube_tube_snaptubecom.apk` | manifeste AXML, 4 DEX, assets, signatures, libs natives — aucune réutilisation |
| 2 | Manifeste Android | dans l'APK | 124 activités (dont 3 alias), 28 services, 28 receivers, 11 providers |
| 3 | Inventaire DEX | dans l'APK | 37 224 classes, ~224 600 chaînes, 2 848 classes `com.snaptube.*` |
| 4 | Assets | dans l'APK | `full_sites.json` (48 sites), `ad_block_host` (2 361 hôtes), `lang.pack` (85 langues), `loader.js` (injection WebView) |

## Core loop

Coller un lien (ou naviguer/rechercher) → extraire les médias et formats disponibles → choisir la qualité/audio → télécharger en arrière-plan → lire ou retrouver le fichier dans sa bibliothèque. SnapTube y ajoute des publicités, de la télémétrie et un backend privé ; la version clonée garde la boucle et supprime tout le reste.

## Screens

| ID | screen | route / comment y accéder | purpose | key components | states seen |
| --- | --- | --- | --- | --- | --- |
| S01 | Splash + langue au 1er lancement | `LaunchLanguageSettingActivity` | choisir la langue | sélecteur langue | premier lancement |
| S02 | Accueil / Explorer | `ExploreActivity` (launcher, onglets Accueil, Recherche, Social, Moi) | point central : raccourcis sites, colle-papier, cartes vidéo | onglets, recherche, carte vidéo, bouton coller, FAB | vide, chargé, chargement, erreur réseau |
| S03 | Recherche mixte | `MixedSearchActivity` / `SearchTabHomeFragment` | chercher sur YouTube, Facebook, Instagram, etc. | barre de recherche, filtres, résultats multi-sources | vide, suggestions, chargement, erreur |
| S04 | Navigateur intégré | `VideoWebViewActivity`, `HybridWebViewActivity`, `YoutubeVideoWebViewActivity`, `WebTabsActivity` | naviguer sur le site, détecter la vidéo | WebView + barre d'outils, bouton télécharger injecté, onglets | page normale, vidéo détectée, login, erreur |
| S05 | Choix du format | `ChooseFormatActivity` + fragments `YoutubeContentFragment`, `SocialContentFragment`, `MovieTvContentFragment` | choisir vidéo/audio/sous-titres/langue | en-tête média, onglets, liste formats, radio, bouton télécharger | chargement, formats trouvés, aucun format, erreur d'extraction |
| S06 | Téléchargements | `FilesFragment` (`DownloadingTaskFragment`, `DownloadedTaskFragment`) | suivre et gérer les téléchargements | barre de progression, actions pause/annuler/supprimer, onglets en cours/finis | vide, en cours, en pause, terminé, échec |
| S07 | Lecture vidéo | `VideoPlaybackActivity`, `WindowPlaybackService` (PiP) | lire en ligne ou hors-ligne | contrôles, plein écran, vitesse, qualité, sous-titres, PiP | lecture, pause, buffer, erreur, paysage |
| S08 | Lecture audio / musique | `musicPlayer`, `LocalMediaPreviewActivity` | écouter un audio/MP3 téléchargé | mini-player, file, notification | lecture, file vide |
| S09 | Statuts WhatsApp | `WhatsAppStatusActivity`, `GalleryActivity` | voir et sauvegarder images/vidéos/audio des statuts WhatsApp | grille, aperçu, bouton sauvegarder, guide de permission | permission refusée, vide, grille, aperçu |
| S10 | Nettoyage / Boost | `CleanActivity`, `PhoneBoostActivity`, `CleanBaseActivity` (`com.dayuwuxian`) | nettoyer cache/fichiers, booster le téléphone | jauge stockage, scan, liste résultats | scan, résultats, rien à nettoyer |
| S11 | Corbeille | `TrashFragment`, `TrashListFragment`, `NewTrashFragment` | restaurer les médias supprimés | grille, aperçu, restaurer, supprimer définitivement | vide, liste, confirmation |
| S12 | Coffre-fort | `VaultActivity`, `ImageChooseActivity`, `VaultPasswordHelper` | masquer photos/vidéos derrière un mot de passe | clavier PIN, grille, sélection | création mot de passe, verrouillé, contenu |
| S13 | Conversion MP3 | intégré au choix du format (`M4a2Mp3Task`) | convertir un audio en MP3 | progression, notification | conversion, échec |
| S14 | Profil / compte | `user/me`, `YouTubeLoginActivity` | compte, historique, listes YouTube | profil, réglages | déconnecté, connecté |
| S15 | Paramètres | `settings/*`, `ChooseDownloadPathActivity`, `SwitchStorageActivity` | langue, dossier, thème, nettoyage | listes de réglages | — |
| S16 | Mise à jour | `ForceUpdateActivity`, `NormalUpdateActivity`, `InstallNewPackageActivity` | auto-upgrade complet/incrémental | dialogue, téléchargement APK, installation | à jour, maj dispo, téléchargement, échec |
| S17 | Support / crédits | `ZendeskPushActivity`, `CreditsActivity` | feedback et crédits | WebView, formulaire | — |

## Flows

```
F01 Télécharger depuis un lien collé
    S02 (coller un lien) -> S05 (choisir format) -> S06 (téléchargement) -> S07/S08 (lire)
    happy path clicks: 3–4
    edge: lien non supporté, aucun format, réseau coupé, permission stockage refusée, fichier déjà existant

F02 Chercher/naviguer puis télécharger
    S02 -> S03 (recherche) ou S04 (navigateur) -> S05 -> S06
    happy path clicks: 5+
    edge: site sans vidéo détectée, login requis, lien protégé par DRM (non supporté)

F03 Gérer ses téléchargements
    S06 -> ouvrir (S07) / partager / supprimer (S11) / annuler
    edge: suppression du fichier source, reprise après mort du process

F04 Sauvegarder un statut WhatsApp
    S09 -> permission -> grille -> aperçu -> enregistrer
    edge: permission refusée, dossier absent, aucun statut

F05 Convertir un audio en MP3
    S05 (audio) -> S06 -> S08
    edge: conversion annulée, échec ffmpeg

F06 Nettoyer le téléphone
    S10 -> scan -> résultats -> nettoyer
    edge: rien à nettoyer, permission stockage

F07 Restaurer un média supprimé
    S11 -> choisir -> restaurer
    edge: fichier d'origine disparu

F08 Masquer un média dans le coffre
    S12 -> créer/vérifier le mot de passe -> sélectionner -> déplacer
    edge: mauvais mot de passe, mot de passe oublié

F09 Mettre à jour l'application
    S15/S16 -> télécharger l'APK -> installer (permission « installer des apps inconnues »)

F10 Se connecter à YouTube (playlists, commentaires, abonnements)
    S14 -> S04 (WebView login) -> retour connecté
```

## Components

| component | variants | states | used on |
| --- | --- | --- | --- |
| Bottom navigation | 4–5 onglets | actif/inactif | S02, S06, S14, S15 |
| Search / URL field | recherche, collage | vide, focus, chargé, erreur | S02, S03 |
| Media card | vidéo, audio, playlist | normal, sélectionné | S02, S03, S05 |
| Format list item | vidéo, audio, sous-titre | normal, sélectionné, indisponible, calcul taille | S05 |
| Primary button | plein, tonal, texte | default, disabled, loading | toutes |
| Progress bar / ring | linéaire, circulaire | en cours, pause, terminé, erreur | S05, S06 |
| Media grid item | image, vidéo | normal, sélectionné, sauvegardé | S09, S11, S12 |
| Player controls | vidéo, mini-audio | play/pause, seek, plein écran, vitesse | S07, S08 |
| Permission guide | stockage, overlay, installation | demande, refusé | S04, S06, S09, S16 |
| Empty state | liste vide, aucune recherche | texte + action | toutes les listes |
| Snackbar / toast | info, succès, erreur | — | toutes |
| Dialog / bottom sheet | confirmation, actions | — | S06, S11, S12 |

## Inferred data model

```
Download  id, title, thumbnail, sourceUrl, mediaType (video|audio|image), formatLabel,
          ext, quality, sizeBytes, status (queued|running|paused|done|failed|cancelled),
          localUri/path, dmId (Android DownloadManager), durationSec, createdAt, completedAt
          evidence: tables `history`, `download_record`, `delete_record`, écran S06
          confidence: high

HistoryItem  id, url, title, uploader, thumbnail, mediaType, durationSec, createdAt
             evidence: table `history`, écran S02/S03
             confidence: high

DeletedItem (corbeille)  id, title, filePath, deletedAt, sizeBytes, mediaType, cover
             evidence: table `delete_record`, écran S11
             confidence: high

SiteShortcut  title, url, iconUrl
             evidence: assets/full_sites.json (48 entrées), écran S02
             confidence: high

LockedMedia (coffre)  id, path, mediaType, addedAt
             evidence: `vault/*`, `is_lock` dans `history`, écran S12
             confidence: medium

Plugin  pluginId, version, status (not_installed|installed|update|unsupported)
             evidence: `plugin/PluginId`, `PluginStatus`, plugins.thejeu.com
             confidence: high (mais non repris : notre clone n'utilise pas de plugins propriétaires)

OnlineConfig / feature flags  clé → valeur (activation de fonctionnalités, seuils pub)
             evidence: `/v2/onlineConfig`, écrans S02/S10/S16
             confidence: high (non repris : pas de backend propriétaire)

AdEvent / Campaign  (publicités, placements, récompenses)
             evidence: `com.snaptube.ads*`, tables adevent/campaign
             confidence: high — SUPPRIMÉ dans le clone
```

Relationships : Download 1-0..1 HistoryItem (même URL/format) ; DeletedItem issu d'un Download supprimé ; LockedMedia peut référencer un Download ; aucun compte requis.

## Feature matrix

Voir `features.csv`. Must: 7, should: 4, could: 10, skip: 9.

## Out of scope (cannot or should not be cloned)

- **Publicités** (splash, bannières, interstitiels, récompensées, médiation Pangle/Mintegral/InMobi/Vungle/PubNative) : supprimées volontairement.
- **Traqueurs / analytics** (SensorsData, Firebase Analytics/Crashlytics/Perf, logs pub) : supprimés — zéro télémétrie.
- **Backend privé** de SnapTube (`*.thejeu.com`, `*.snaptube.app`) : remplacé par un backend libre auto-hébergé basé sur yt-dlp.
- **Réseau publicitaire FalconNet / falconnet.app**, campagnes, « download_ad_anomaly » : non repris.
- **Modules tiers du APK** : SDK de nettoyage `com.dayuwuxian`, MATISSE, Zendesk, etc. : non copiés.
- **Contenus protégés (DRM)** : aucun contournement de DRM (Netflix & co.) — hors périmètre.
- **Contenu tiers / marques** : aucun logo ni texte de SnapTube, YouTube, WhatsApp… n'est réutilisé ; l'utilisateur reste responsable du respect des droits et CGU des sites.
- Autres sites nécessitant un compte payant ou un login : non gérés en v1.

## Size

Screens clés 10 (S02, S04–S09, S11, S12, S15), flows 10, entités 6. Parties dures : extraction robuste selon les sites, téléchargement/reprise en arrière-plan, accès aux statuts WhatsApp selon les versions d'Android, lecture média (Media3). Taille : L pour un clone complet ; M pour la tranche verticale « lien → extraction → téléchargement → lecture » + statuts WhatsApp (livrée ici).

## Décisions pour le clone « OpenGrab »

- Platform : Android natif (Kotlin, Jetpack Compose, Material 3), minSdk 24, targetSdk 35.
- Extraction : backend Python FastAPI + yt-dlp (auto-hébergé), appelé en HTTP JSON. Mise à jour des extracteurs = mise à jour yt-dlp, pas de plugin propriétaire.
- Téléchargement : Android DownloadManager (reprise, notifications, Wi-Fi/4G gérés par le système).
- Stockage local : SQLite via `SQLiteOpenHelper` (téléchargements + historique).
- Lecture : AndroidX Media3 ExoPlayer.
- Zéro pub, zéro SDK tiers, zéro analytics : seules dépendances = AndroidX/Compose/Media3/OkHttp/Coil/kotlinx.serialization.
- Statuts WhatsApp : accès « tous les fichiers » (Android 11+) ou stockage (Android ≤ 10), copie vers le dossier public via MediaStore.
