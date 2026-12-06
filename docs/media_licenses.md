# Licences des médias embarqués & Audit du manifeste Release

## 1. Pistes audio embarquées (`app/src/main/assets/audio/`)
Toutes les pistes musicales embarquées dans le catalogue sont des synthèses PCM WAV générées procéduralement en interne pour Short Film Maker (aucun échantillon soumis à droits d'auteur tiers, distribution 100 % libre de droits et sans redevance) :
- `audio/travel_ambient_01.wav` — *Horizon Drift (Synth Cinematic)*, 78 BPM, synthèse originale interne.
- `audio/coffee_acoustic_01.wav` — *Morning Warmth (Lo-Fi Harmonic)*, 92 BPM, synthèse originale interne.
- `audio/commercial_pulse_01.wav` — *Kinetic Pulse (Modern Beat)*, 118 BPM, synthèse originale interne.

## 2. Miniatures et aperçus vidéo de démonstration (`app/src/main/assets/previews/`)
Les 13 miniatures PNG et 13 boucles vidéo MP4 H.264 Baseline hors ligne (`*_thumb.png`, `*_preview.mp4`) sont générées de façon déterministe à partir des schémas JSON de templates et guides de cadrage vectoriels du projet (libre de droits, sans actif tiers).

## 3. Audit du manifeste Release & Permissions Android
- `CAMERA`, `RECORD_AUDIO` : nécessaires exclusivement à la capture guidée CameraX.
- `INTERNET`, `ACCESS_NETWORK_STATE` : utilisés uniquement sur action explicite de téléchargement HTTPS de packs distants (`WorkManager` avec contrainte `NetworkType.CONNECTED`) ; cœur applicatif 100 % hors ligne.
- `FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_DATA_SYNC`, `FOREGROUND_SERVICE_MEDIA_PROCESSING`, `POST_NOTIFICATIONS` : service d'export vidéo Media3 résilient (API 34 `dataSync` / API 35–36 `mediaProcessing`).
- `WRITE_EXTERNAL_STORAGE` (`maxSdkVersion=29`) : export Galerie sur Android 10 uniquement ; Android 11+ utilise `MediaStore.Video.Media`.
- **Aucune permission ni SDK de facturation** (`com.android.vending.BILLING` absent) : application 100 % gratuite.
