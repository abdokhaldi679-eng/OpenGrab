# OpenGrab — téléchargeur libre, sans publicité ni traqueur

[![Release](https://img.shields.io/github/v/release/abdokhaldi679-eng/OpenGrab?include_prereleases&label=release)](https://github.com/abdokhaldi679-eng/OpenGrab/releases/latest)
[![Licence](https://img.shields.io/badge/licence-MIT-blue.svg)](LICENSE)

**OpenGrab** est une application Android personnelle en **Kotlin + Jetpack Compose** qui reprend les fonctions clés d'un téléchargeur de médias type SnapTube, reconstruite **de zéro (clean-room)** : aucune ligne de code, aucun asset, aucun logo, aucune marque, aucun endpoint et aucun SDK de l'original.

> **Télécharger l'APK :** [dernière version dans les Releases](https://github.com/abdokhaldi679-eng/OpenGrab/releases/latest) → `OpenGrab-release.apk` ([lien direct v1.0.0](https://github.com/abdokhaldi679-eng/OpenGrab/releases/download/v1.0.0/OpenGrab-release.apk)).

## Fonctionnalités

- **Coller un lien → analyser** : formats vidéo et audio listés avec qualité, codecs, taille estimée et débit.
- **Téléchargement en arrière-plan** via le `DownloadManager` Android (notification, reprise réseau, survit à la fermeture de l'app).
- **Bibliothèque** : suivi de progression, filtres (tous / en cours / terminés / échecs), lecture, partage, suppression avec confirmation.
- **Lecteur intégré** : Media3 ExoPlayer, plein écran paysage immersif.
- **Historique** des analyses stocké en local (SQLite).
- **Statuts WhatsApp** : grille des images/vidéos/audio en cache, aperçu plein écran, partage et enregistrement dans la galerie publique.
- **Thème sombre automatique** (suit le système), interface en français, Material 3.
- **Zéro publicité, zéro analytics, zéro compte, zéro traqueur.** Les seules données stockées le sont sur le téléphone ; l'extraction passe par **votre propre backend** (FastAPI + yt-dlp).

## Architecture

```
opengrab/
├─ app/                    application Android (Gradle 8.9, AGP 8.7.3, Kotlin 2.0.21)
│  ├─ app/src/main/java/app/opengrab/
│  │  ├─ data/             SQLite (downloads, history), SharedPreferences, DownloadRepository
│  │  ├─ net/              client OkHttp + kotlinx-serialization
│  │  ├─ util/             formats, noms de fichiers, partage, statuts WhatsApp
│  │  └─ ui/               thème Material 3, navigation, 6 écrans Compose
│  └─ gradlew / gradlew.bat
├─ backend/                serveur d'extraction auto-hébergé
│  ├─ main.py              FastAPI + yt-dlp (GET /health, POST /api/info)
│  ├─ requirements.txt
│  └─ run.ps1              installation + lancement sur 0.0.0.0:8000
├─ replica/                dossier de reverse engineering de SnapTube
│  ├─ recon.md             écrans, flux, entités, composants
│  ├─ features.csv         matrice de fonctionnalités (original vs clone)
│  ├─ architecture.md      choix techniques, API, pièges
│  └─ schema.sql           schéma SQLite local
├─ LICENSE                 MIT
└─ README.md
```

### API du backend

| Méthode | Chemin | Rôle |
| --- | --- | --- |
| `GET` | `/health` | état du service + version de yt-dlp |
| `POST` | `/api/info` | `{"url":"https://..."}` → métadonnées + `video_formats[]` + `audio_formats[]` |

Le backend filtre les manifestes HLS/DASH et les contenus DRM, normalise les formats (libellé lisible, taille, codecs, en-têtes `User-Agent`/`Referer` autorisés) et renvoie des erreurs explicites en français. Il ne stocke rien et n'écrit aucun log applicatif.

## 1. Lancer le backend (PC)

Prérequis : Python 3.10+ (testé avec 3.12) et accès Internet.

```powershell
cd backend
.\run.ps1
```

`run.ps1` crée le venv `.venv`, installe `fastapi`, `uvicorn[standard]` et `yt-dlp`, puis écoute sur `http://0.0.0.0:8000`.

Vérification :

```powershell
curl.exe http://127.0.0.1:8000/health
# {"ok":true,"service":"opengrab-backend","version":"1.0.0","yt_dlp":"..."}

curl.exe -X POST http://127.0.0.1:8000/api/info -H "Content-Type: application/json" --data-binary "@lien.json"
# lien.json contient : {"url":"https://www.youtube.com/watch?v=..."}
```

Ou en PowerShell pur :

```powershell
Invoke-RestMethod -Method Post -Uri http://127.0.0.1:8000/api/info -ContentType "application/json" -Body '{"url":"https://www.youtube.com/watch?v=dQw4w9WgXcQ"}'
```

- **Pare-feu Windows** : au premier lancement, autorisez Python sur les réseaux privés (port TCP 8000). Sans cela, le téléphone ne joint pas le PC.
- Mettre à jour yt-dlp si un site change : `.\.venv\Scripts\python.exe -m pip install -U yt-dlp`.
- Le backend est prévu pour un usage personnel sur votre réseau local : ne l'exposez pas sur Internet.

## 2. Configurer l'application

1. Installez `OpenGrab-release.apk` (ou `OpenGrab-debug.apk`) depuis les [Releases](https://github.com/abdokhaldi679-eng/OpenGrab/releases/latest). Autorisez les sources inconnues pour l'application qui installe l'APK.
2. Ouvrez **OpenGrab → Réglages**.
3. Renseignez l'**URL du backend** :
   - **Émulateur Android** : `http://10.0.2.2:8000` (valeur par défaut, `10.0.2.2` = le PC hôte).
   - **Téléphone physique** : `http://<IP-LAN-du-PC>:8000`, par exemple `http://192.168.1.20:8000`. Trouvez l'IP avec `ipconfig` (adaptateur Wi-Fi/Ethernet, « Adresse IPv4 »). Le téléphone et le PC doivent être sur le même Wi-Fi.
4. Appuyez sur **Tester** puis **Enregistrer**. Le test doit afficher « Connecté ✓ — backend 1.0.0, yt-dlp … ».

## 3. Construire l'APK soi-même

Prérequis : JDK 17, Android SDK avec `platforms;android-35` et `build-tools;35.0.0`. Le wrapper Gradle 8.9 est fourni.

```powershell
# Indiquer le SDK Android (ou créer app/local.properties avec sdk.dir=...)
$env:ANDROID_HOME = "$env:LOCALAPPDATA\Android\Sdk"
$env:JAVA_HOME = "C:\Program Files\Java\jdk-17"   # adapter au chemin de votre JDK 17

cd app
.\gradlew.bat assembleDebug --no-daemon
.\gradlew.bat assembleRelease --no-daemon
```

APK produits :

- `app/app/build/outputs/apk/debug/app-debug.apk`
- `app/app/build/outputs/apk/release/app-release.apk` (minifié R8, ressources réduites, signé avec la clé de debug : convenable pour un usage personnel, pas pour le Play Store).

> Sans le wrapper : `gradle assembleDebug --no-daemon` avec Gradle 8.9.

## 4. Utilisation

1. **Accueil** : collez un lien (`https://…`) puis **Analyser**. Le presse-papiers Android 10+ n'est lu qu'après appui sur **Coller**.
2. **Choisir le format** :
   - onglet **Vidéo** : qualité (hauteur, fps), codecs, taille, mention « avec audio » ou « vidéo seule » ;
   - onglet **Audio** : débit, extension, codec.
3. **Télécharger** : le fichier part dans `Movies/OpenGrab` (vidéo) ou `Music/OpenGrab` (audio). Sur Android 11+, les fichiers restent visibles dans la galerie / les applications de lecture.
4. **Téléchargements** : progression, filtres, **Lire**, **Partager**, **Supprimer**.
5. **Lecteur** : bouton plein écran (paysage immersif), retour pour quitter.
6. **Statuts WhatsApp** : autorisez l'accès au stockage (Android 11+ : « Accès à tous les fichiers »), les statuts en cache s'affichent en grille ; touchez-en un pour l'aperçu, le partager ou l'**enregistrer** dans la galerie (`Pictures/OpenGrab`, `Movies/OpenGrab`, `Music/OpenGrab`).
7. **Réglages** : URL du backend, test de connexion, mention légale.

## 5. Limites connues (v1)

- **Formats « vidéo seule »** : les plateformes de type YouTube servent la haute définition en DASH sans piste audio (et ne proposent plus de flux progressif avec audio en direct). OpenGrab n'embarque pas ffmpeg sur le téléphone : chaque format est étiqueté « avec audio » ou « vidéo seule », et l'audio se télécharge séparément. Une fusion côté serveur (ffmpeg) est prévue en v2.
- **Flux HLS/DASH et DRM** : les manifestes `.m3u8`/`.mpd` ne sont pas téléchargeables comme fichier autonome par `DownloadManager` ; les formats DRM sont ignorés. Le backend renvoie un message explicite si aucun format direct n'existe.
- **Sites nécessitant une connexion, des cookies ou un contournement** : non gérés volontairement (pas de contournement de DRM, pas de cookies, pas de compte).
- **Statuts WhatsApp** : lisibles uniquement s'ils sont déjà en cache (après les avoir visionnés dans WhatsApp) ; l'accès « tous les fichiers » est requis sur Android 11+ pour le dossier caché `.Statuses`.
- **Backend obligatoire** : l'app ne contient aucun extracteur propriétaire ; sans backend joignable, l'analyse échoue avec un message clair.
- **HTTP en clair** : le backend local est en HTTP sur le LAN.
- Fonctions SnapTube non reprises : navigateur intégré, moteur de recherche multi-sites, conversion MP3, PiP, file d'attente, corbeille, coffre-fort, nettoyeur, comptes, achats, publicités, analytics.

## 6. Vérifications effectuées

- **Backend** : `GET /health` OK ; `POST /api/info` testé sur YouTube (16 formats vidéo, 5 formats audio, réponse en ~4,7 s) et erreur 422 explicite sur lien invalide.
- **APK** : `app.opengrab` v1.0.0 (versionCode 1), minSdk 24, targetSdk 35, compileSdk 35, signature APK v2 vérifiée.
  - `OpenGrab-debug.apk` : ~13,6 Mo (non minifié) — SHA-256 `A57049E7DD2B97D4971CFCCDF42B00435D74E38484170700258B25D0F24E0450`.
  - `OpenGrab-release.apk` : ~2,5 Mo (R8 + réduction des ressources) — SHA-256 `E73200F32F002D4C496CCCC3C706D087C0E41AAB671A8E5991D396FA6B73769F`.
- Le build final `assembleDebug assembleRelease` passe sans erreur.

## 7. Légal et éthique

- Projet **clean-room** : aucune ligne de code, aucun asset, aucun logo, aucune marque, aucune clé et aucun endpoint de SnapTube n'est réutilisé. Le dossier `replica/` documente uniquement le reverse engineering fonctionnel de l'APK d'origine (écrans, flux, architecture).
- OpenGrab ne contourne aucune mesure technique de protection (DRM, paywall, connexion).
- Ne téléchargez que des contenus que vous avez le droit d'enregistrer et respectez les conditions d'utilisation des sites que vous consultez ainsi que le droit d'auteur local.
- Le code original de ce dépôt est publié sous licence [MIT](LICENSE). Les dépendances (AndroidX, Media3, OkHttp, Coil, kotlinx.serialization, FastAPI, yt-dlp, etc.) restent sous leurs licences respectives.
