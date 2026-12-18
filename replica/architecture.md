# Architecture : OpenGrab (reconstruction propre des fonctions clés de SnapTube)

## Stack

| couche | choix | pourquoi |
| --- | --- | --- |
| mobile | Android natif : Kotlin 2.0 + Jetpack Compose + Material 3 (minSdk 24, targetSdk 35) | une seule base de code, UI déclarative, thème sombre/clair automatique, aucun SDK tiers |
| extraction | backend Python auto-hébergé : FastAPI + yt-dlp | l'extraction de formats est le point dur ; yt-dlp est libre, maintenu, et remplace les plugins propriétaires de l'original |
| téléchargement | Android `DownloadManager` | reprise, notifications système, Wi-Fi/4G, fichier rangé dans `Movies/OpenGrab` ou `Music/OpenGrab` |
| lecture | AndroidX Media3 ExoPlayer + `PlayerView` | lecture locale fiable (mp4, webm, m4a, mp3…) sans code natif maison |
| base locale | SQLite via `SQLiteOpenHelper` (2 tables) | zéro dépendance, migrations simples, suffisant pour un historique et une bibliothèque |
| réglages | `SharedPreferences` | URL du backend uniquement |
| réseau | OkHttp 4 + kotlinx-serialization | client HTTP léger, JSON typé |
| images | Coil (+ coil-video pour les vignettes des statuts vidéo) | chargement asynchrone et cache mémoire/disque |
| auth / paiements / e-mail / jobs / hébergement | aucun | usage personnel sur le réseau local ; pas de compte, pas de monétisation, pas de cloud |

Zéro publicité, zéro analytics, zéro Crashlytics, zéro SDK publicitaire. Le backend n'écrit aucun log d'accès applicatif et ne stocke rien.

## Schéma

Tables : 2 (`downloads`, `history`). Pas de RLS (base locale à l'app). Voir `replica/schema.sql`.

```
downloads 1 ─── 0..1 history (même URL source, pas de clé étrangère : l'historique survit à la suppression)
```

## API (backend)

| méthode chemin | rôle | qui | entrée | sortie | flux |
| --- | --- | --- | --- | --- | --- |
| `GET /health` | vérifier que le serveur répond | app (écran Réglages) | — | `{ok, service, version, yt_dlp}` | test de connexion |
| `POST /api/info` | analyser un lien et lister les formats | app (écran Accueil) | `{url}` (http/https uniquement) | `{id, title, uploader, duration, thumbnail, webpage_url, extractor, original_url, video_formats[], audio_formats[], yt_dlp}` | F01 |
| `GET /` | fiche descriptive JSON | humain | — | nom, version, endpoints | debug |

Format normalisé (objet dans `video_formats[]` / `audio_formats[]`) :
`format_id, kind (video|audio), ext, label, quality, height, width, fps, vcodec, acodec, has_video, has_audio, filesize, filesize_approx, abr, protocol, url, headers (User-Agent/Referer), note`.

Webhooks : aucun. Jobs : aucun (tout est synchrone côté serveur ; côté app, le `DownloadManager` fait le travail en arrière-plan).

## Les points qui font mal

- **Formats vidéo sans audio** : les plateformes de type YouTube exposent la haute résolution en DASH (vidéo seule) et le progressif en 720p max. Sans ffmpeg sur le téléphone, l'app ne fusionne pas : chaque format est étiqueté « avec audio » ou « vidéo seule », et l'audio se télécharge séparément. Un serveur équipé de ffmpeg pourra ajouter une route de fusion en v2.
- **Flux HLS/DASH (`.m3u8`, `.mpd`)** : non téléchargeables comme fichier autonome par `DownloadManager` → filtrés côté serveur (le message « aucun format téléchargeable » explique pourquoi).
- **En-têtes HTTP** : certains CDN exigent `User-Agent`/`Referer` ; le backend les transmet par format, l'app les ajoute à la requête `DownloadManager` en ignorant silencieusement ceux que le système refuse.
- **Statuts WhatsApp** : les dossiers `.Statuses` sont cachés et hors zone accessible en stockage scopé → `MANAGE_EXTERNAL_STORAGE` sur Android 11+, permission stockage sur Android ≤ 10, `requestLegacyExternalStorage` sur Android 10. L'enregistrement passe par `MediaStore` (dossier public `Pictures/OpenGrab`, `Movies/OpenGrab`).
- **Cycle de vie du téléchargement** : si l'app est tuée, `DownloadManager` continue ; au retour, `refreshDownloads()` réinterroge le système par `dmId` et met la base à jour (terminé / échoué + raison).
- **Fichier déjà présent** : `setDestinationInExternalPublicDir` échoue si le nom existe → l'app choisit un nom unique (`Titre (1080p) (1).mp4`).
- **Clair HTTP** : le backend tourne en HTTP sur le LAN → `usesCleartextTraffic` autorisé explicitement (pas de certificat auto-signé à gérer).
- **Émulateur vs téléphone** : `10.0.2.2` = PC vu depuis l'émulateur ; sur un téléphone physique, mettre l'IP LAN du PC (`http://192.168.x.x:8000`). Réglage dans l'écran Réglages avec bouton « Tester ».

## Ordre de construction

1. Tranche verticale : Accueil (coller/analyser) → Format (vidéo/audio, télécharger) → Téléchargements (progression, lire) → Lecteur ExoPlayer. Tables `downloads` + `history`. Routes `/health`, `/api/info`.
2. Must-haves : bibliothèque (partager/supprimer), historique, sauvegarde des statuts WhatsApp, thème sombre système, permissions (notifications, stockage).
3. Should-haves : test de connexion backend dans Réglages, vignettes vidéo des statuts (coil-video), aperçu plein écran des statuts.
4. Reportés (v2) : navigateur intégré, recherche multi-sites, conversion MP3, PiP, file d'attente audio, corbeille, coffre-fort, fusion vidéo+audio via ffmpeg.
