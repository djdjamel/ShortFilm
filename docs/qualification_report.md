# Rapport de Qualification Cinématographique & Technique — Short Film Maker (Phase 7 & Remédiation Finale)

Ce document consigne la qualification du dépôt à l'issue des **Phases 0 à 7** ainsi que la **remédiation post-Phase 7 et qualification instrumentée réelle sur Xiaomi 13 Ultra** (`fix/final-render-analysis-qualification`), compare les métriques face à la [baseline Phase 0](baseline_report.md), détaille la couverture automatisée et les captures/rendus réels, et maintient la grille d'évaluation cinématographique humaine ainsi que la matrice multi-appareils.

---

## 1. Environnement technique final vérifié

| Paramètre | Baseline Phase 0 | État final Phase 7 (`main`) | Remédiation finale (`fix/final-render-analysis-qualification`) |
| :--- | :--- | :--- | :--- |
| **Branche de qualification** | `chore/quality-baseline-ci` (`f14fd32`) | `main` (`b84c094`) | `fix/final-render-analysis-qualification` (empilée sur `b84c094`) |
| **JDK / Gradle / AGP / Kotlin** | JDK `21.0.10`, Gradle `8.13`, AGP `8.13.2`, Kotlin `2.1.20` | JDK `21.0.10`, Gradle `8.13`, AGP `8.13.2`, Kotlin `2.1.20` | JDK `21.0.10`, Gradle `8.13`, AGP `8.13.2`, Kotlin `2.1.20` |
| **SDK Android** | `compileSdk = 35`, `targetSdk = 35`, `minSdk = 29` | **`compileSdk = 36`** (15 modules Android), **`targetSdk = 36`** (`:app`), `minSdk = 29` | **`compileSdk = 36`** (15 modules Android), **`targetSdk = 36`** (`:app`), `minSdk = 29` |
| **Media3 / CameraX** | Media3 `1.5.1` · CameraX `1.4.2` | **Media3 `1.11.1`** · **CameraX `1.7.0`** | **Media3 `1.11.1`** · **CameraX `1.7.0`** |
| **Modèle économique & Billing** | Maquette Freemium (`PRO` / 3 projets max / Billing simulé) | **100 % Gratuit** — 0 permission `BILLING`, 0 paywall, 6 LUTs, 4K matériel et projets illimités | **100 % Gratuit confirmé** (`git grep` propre, 0 paywall / Billing) |
| **Build Release (R8)** | `isMinifyEnabled = false` | **`isMinifyEnabled = true`** + **`isShrinkResources = true`** (`proguard-rules.pro` complet) | **`isMinifyEnabled = true`** + **`isShrinkResources = true`** |
| **Tests unitaires (JVM)** | `24` uniques (`37` exécutions, `9` suites) | `104` uniques (`177` exécutions, `30` suites, `53` rapports XML) — `0` échec | **`130` uniques (`223` exécutions, `35` suites, `62` rapports XML)** — `0` échec, `0` erreur, `0` ignoré |
| **Analyse Lint (`lintDebug`)** | `0` erreur, `59` avertissements | `0` erreur, `37` avertissements | **`0` erreur**, **`38` avertissements** (`11/15` modules Android à `0` warning) |
| **APK Debug / Release R8** | Debug : `162 248 181` octets (Release R8 absent) | Debug : `173 985 050` octets · Release R8 : `95 517 000` octets | Debug : `167 766 792` octets · Release R8 : **`95 533 384` octets** |

---

## 2. Synthèse des correctifs validés par phase (Phases 1 → 6)

- **Phase 1 (`fix/camera-lifecycle-persistence`)** : binding CameraX sérialisé sous `Mutex`, débinding ciblé, arrêt propre sur `ON_PAUSE`/`ON_STOP`, bail `ImageProxyLease` + disjoncteur ML Kit, projections gyroscopiques écran/selfie invariantes à `dt`, requêtes `Recorder`/`EncoderProfilesProxy` et transactions Room atomiques.
- **Phase 2 (`fix/render-service-reliability`)** : Foreground Service typé `dataSync` (API ≤ 34) / `mediaProcessing` (API 35–36+), Room v2 (`render_jobs`) + réconciliation d'orphelins, fichier temporaire `.mp4.tmp` + validation conteneur + export Galerie atomique, régulation thermique pré-passe (`SEVERE` -> `1080p`, `CRITICAL` -> arrêt) et annulation idempotente (`RenderCancellationGate`).
- **Phase 3 (`feat/cinematic-rendering`)** : `GlTransitionRenderer` bi-texture GLSL + `CrossfadeGainAudioProcessor` *equal-power*, `FilmTimeline` à chevauchement exact, `TransitionQualifier` (`Whip Pan` & `Match Cut` avec fallback déterministe en `CUT`), *Beat Grid* (`BeatGridGenerator` + `AudioBeatDetector`) et 6 LUTs 3D 17×17×17 avec protection des tons chair et *highlight roll-off*.
- **Phase 4 (`fix/video-analysis-assistance`)** : `CacheKey` versionnée (`ANALYZER_ALGO_VERSION = 2`), `VideoFrameSampler` (`OPTION_CLOSEST` + rejet des doublons IDR), mouvement par blocs `8×8` Z-score + flux optique SAD, cadrage 5D (dont horizon Sobel offline et `Sensor.TYPE_GRAVITY` en direct) et état explicite `AnalysisConfidence.INSUFFICIENT_DATA` / `ShotRecommendation.INSUFFICIENT_DATA`.
- **Phase 5 (`feat/template-library-system`)** : validation numérique stricte (`isFinite()`, bornes), `fromIdStrict`, `TemplateSchemaMigrator` (`v1 -> v2`), 13 miniatures PNG + 13 boucles MP4 H.264 Baseline hors ligne (`app/src/main/assets/previews/`), Room v3 (`MIGRATION_2_3`), lecteur `ExoPlayer` lifecycle-aware, `@Upsert` préservant les clés étrangères `projects.templateId`, téléchargement HTTPS + SHA-256 + `SafePackArchiveExtractor` (anti *Zip Slip* / *Zip Bomb*) + bascule atomique et rollback.
- **Phase 6 (`chore/android-platform-upgrade`)** : API 36 (`compileSdk = 36`, `targetSdk = 36` dans `:app`), montées isolées Media3 `1.11.1` et CameraX `1.7.0`, retrait complet du Freemium/Billing, R8 `isMinifyEnabled = true`, purge post-export `keepUnusedTakes` (`deleteUnusedTakesForProject`), nettoyage cache dans `SettingsScreen` et [licences médias](media_licenses.md).

---

## 3. Résultats de qualification automatisée (`EndToEndCatalogQualificationTest` & `MergedManifestForegroundServiceTest`)

### 3.1. Scénario de référence `travel_cinematic_001` (Tâche 7.1)
Vérifié de bout en bout dans [EndToEndCatalogQualificationTest.kt](file:///c:/Users/acer/claude/ShortFilm/app/src/test/kotlin/com/shortfilm/app/EndToEndCatalogQualificationTest.kt) :
- 8 plans chargés depuis `templates/travel_cinematic_001.json` avec validation stricte contre `templates/index.json`.
- Génération déterministe multi-prises (`>= 2` prises sur les 3 premiers plans, mix `30/60 fps`) pour les 4 déclinaisons **Cinematic 16:9 (1080p & 4K)** et **Social 9:16 (1080p & 4K)**.
- Cohérence *Beat Grid* (`78 BPM` Cinematic / `118 BPM` Social avec recalage rythmique actif sous tolérance narrative) et validité du cube LUT 3D `17×17×17`.

### 3.2. Généralisation aux 11 templates initiaux + 2 packs d'extension (Tâche 7.2)
Tous les **11 templates embarqués** + **2 templates de packs** (`13` au total, couvrant les 6 catégories `TemplateCategory`) passent la validation stricte (`v2`), possèdent leurs miniatures PNG et vidéos MP4 de démonstration existantes et génèrent une timeline complète sous **Cinematic** et **Social** avec bornes de découpe et LUTs valides :

| # | Identifiant | Catégorie | Profils testés | Actifs aperçus (`assets/previews/`) | Statut auto (Phase 7) |
| :-: | :--- | :--- | :--- | :--- | :---: |
| 1 | `travel_cinematic_001` | Travel | Cinematic + Social | PNG + MP4 H.264 | **Validé** |
| 2 | `weekend_escape_001` | Travel | Cinematic + Social | PNG + MP4 H.264 | **Validé** |
| 3 | `city_discovery_001` | Travel | Cinematic + Social | PNG + MP4 H.264 | **Validé** |
| 4 | `day_in_my_life_001` | Lifestyle | Cinematic + Social | PNG + MP4 H.264 | **Validé** |
| 5 | `coffee_moments_001` | Lifestyle | Cinematic + Social | PNG + MP4 H.264 | **Validé** |
| 6 | `birthday_memories_001` | Memories | Cinematic + Social | PNG + MP4 H.264 | **Validé** |
| 7 | `baby_memories_001` | Memories | Cinematic + Social | PNG + MP4 H.264 | **Validé** |
| 8 | `product_showcase_001` | Commercial | Cinematic + Social | PNG + MP4 H.264 | **Validé** |
| 9 | `food_commercial_001` | Commercial | Cinematic + Social | PNG + MP4 H.264 | **Validé** |
| 10 | `gym_motivation_001` | Sports | Cinematic + Social | PNG + MP4 H.264 | **Validé** |
| 11 | `cinematic_portrait_001` | Cinematic | Cinematic + Social | PNG + MP4 H.264 | **Validé** |
| P1 | `alpine_roadtrip_001` *(pack)* | Travel | Cinematic + Social | PNG + MP4 H.264 | **Validé** |
| P2 | `film_noir_001` *(pack)* | Cinematic | Cinematic + Social | PNG + MP4 H.264 | **Validé** |

### 3.3. Les 7 scénarios dégradés et de résilience (Tâche 7.3)
Vérifiés automatiquement :
1. **Synchronisation musicale (*Beat Grid*)** : grille BPM déterministe (`BeatGridGeneratorTest` + `BeatGridAndSyncTest` + `AudioBeatDetectorTest`).
2. **État `INSUFFICIENT_DATA`** : déclenchement déterministe sur source courte (`900 ms`), `< 3` échantillons ou scène nocturne (`meanLuma = 3f`) sans recommandation trompeuse (`OptimalWindowSelectorTest`, `OfflineFramingAndConfidenceTest`).
3. **Capteurs & bail `ImageProxyLease`** : projection gyroscopique selfie/rotation (`SensorAxisRemapper`) et fermeture unique garantie (`closeCount == 1`).
4. **Sécurité packs & rollback** : blocage *Zip Slip* (`../../evil.txt`), URL `http://` refusée, intégrité d'un pack installé préservée en cas d'archive invalide (`SafePackArchiveExtractorTest`, `PackArchiveInstallerTest`, `EndToEndCatalogQualificationTest`).
5. **Transitions & fallback `CUT`** : `Match Cut` incompatible basculé proprement en `TransitionType.CUT` (`TransitionQualifierAndOverlapTest`).
6. **Thermique & FGS API 34/35/36** : `SEVERE` -> rétrogradation pré-passe en `1080p`, `CRITICAL` -> arrêt propre, `TYPE_DATA_SYNC` (API 34) / `TYPE_MEDIA_PROCESSING` (API 35 & 36), et contrôle du manifeste fusionné (`targetSdkVersion="36"`, absence de `com.android.vending.BILLING`).
7. **100 % Gratuit & Rétention `keepUnusedTakes`** : accès complet aux 6 LUTs et à l'option 4K + purge DB/disque testée (`PostExportTakeRetentionTest`).

---

## 4. Essais physiques observés sur Xiaomi 13 Ultra (`2304FPN6DG`)

| Campagne | Observations vérifiées sur matériel réel |
| :--- | :--- |
| **Phase 1 (Caméra & Persistance)** | Capture guidée en direct, bascules répétées grand-angle/télé/selfie et changements de cycle de vie (`ON_PAUSE`/`ON_RESUME`) sans crash ni fuite `ImageProxy` dans `logcat`. |
| **Phase 5 (Room v2 → v3 & Sync Live)** | Identification et résolution du blocage `ForeignKey.RESTRICT` entre `projects` et `templates` (`@Insert(REPLACE)` -> `@Upsert`) ; après mise à niveau sur l'APK corrigé, `PRAGMA user_version = 3`, projet exporté `birthday_memories_001` préservé et **13/13 templates** mis à niveau avec `thumbnailUri` et `previewVideoUri` sans aucune erreur `SQLite` ou `AssetTemplateSync`. |
| **Phase 6 & 7 (Release R8, Media3 1.11.1, CameraX 1.7.0, API 36)** | Compilation et minification R8 (`app-release-unsigned.apk`) validées en build CI/local ; campagne interactive finale de tournage + export Multi-Version R8 sur appareil physique à valider ci-dessous (Section 5). |

---

## 5. Grille d'évaluation cinématographique humaine & Matrice d'appareils (Recette QA manuelle)

> Les contrôles unitaires, statiques et de build Release R8 étant tous verts (`104/104` tests, `0` erreur Lint), les colonnes **Mesuré / Humain** ci-dessous constituent la fiche de recette finale sur matériel physique (aucune note humaine ni mesure physique non exécutée n'est préremplie).

### 5.1. Contrôles techniques MP4 & Grille qualité visuelle (7 axes — sur `travel_cinematic_001` & les 10 autres templates)

| Axe d'évaluation | Critère cinématographique | Statut | Observation / Verdict |
| :--- | :--- | :---: | :--- |
| **1. Narration** | Progression intro -> corps -> détail -> conclusion fidèle au storyboard | *À valider sur APK R8* | Structure scènes/plans vérifiée en auto (`7_1`/`7_2`) |
| **2. Rythme** | Équilibre durée des plans et respiration `Cinematic` vs nerveux `Social` | *À valider sur APK R8* | `durationScale` et trims vérifiés en auto |
| **3. Transitions** | Fluidité `Cross Dissolve`, `Whip Pan` et pertinence du fallback `CUT` | *À valider sur APK R8* | Blend GL + audio equal-power + fallback testés en unitaire |
| **4. Cadrage** | Alignement guides/horizon et verrouillage sujet pendant la prise | *À valider sur APK R8* | 5D framing + `TYPE_GRAVITY` validés en unitaire |
| **5. Cohérence colorimétrique** | Homogénéité des 6 LUTs 3D et protection tons chair / HDR -> SDR | *À valider sur APK R8* | Cubes 17×17×17 et roll-off vérifiés en unitaire |
| **6. Synchronisation musicale** | Coupes calées sur le Beat Grid et fondu musical final propre | *À valider sur APK R8* | Beat Grid & enveloppes PCM vérifiés en unitaire |
| **7. Fluidité technique** | Pistes A/V présentes, durée ±1 frame, 0 blocage / fuite mémoire, visibilité Galerie | *À valider sur APK R8* | Contrôle `MediaMetadataRetriever` & export atomique en unitaire |

### 5.2. Matrice d'appareils & versions Android

| Cible | Point critique | Couverture actuelle | Validation finale terrain |
| :--- | :--- | :--- | :--- |
| **Xiaomi 13 Ultra** | Appareil de référence 4K, 60 fps, multi-optiques, HDR & Multi-Version R8 | Validé en Phase 1 & Phase 5 live | Recette tournage -> export Release R8 finale recommandée |
| **Android 14 (API 34)** | Service avant-plan typé `dataSync` | Sélecteur + manifeste fusionné vérifiés en auto | *Optionnel sur émulateur/appareil API 34* |
| **Android 15 (API 35)** | Service avant-plan typé `mediaProcessing` | Sélecteur + manifeste fusionné vérifiés en auto | *Optionnel sur émulateur/appareil API 35* |
| **Android 16 (API 36)** | `targetSdk = 36`, edge-to-edge, permissions médias/notifications | SDK 36 compilé + manifeste + Lint `0` erreur | Recette sur cible/émulateur API 36 recommandée |
| **Milieu de gamme** | Tenue mémoire/thermique en `1080p` | Politique thermique `SEVERE`/`CRITICAL` vérifiée en auto | *Optionnel sur appareil secondaire* |

---

## 6. Remédiation post-Phase 7 & Qualification physique réelle sur Xiaomi 13 Ultra

### 6.1. Correctifs de code confirmés et intégrés
1. **Réconciliation complète des fallbacks de transition ([TransitionTimelineReconciler.kt](file:///c:/Users/acer/claude/ShortFilm/engine/timeline/src/main/kotlin/com/shortfilm/engine/timeline/TransitionTimelineReconciler.kt), [FilmRenderEngine.kt](file:///c:/Users/acer/claude/ShortFilm/engine/renderer/src/main/kotlin/com/shortfilm/engine/renderer/FilmRenderEngine.kt))** : conversion effective en `TransitionType.CUT` sur `TransitionResult.FallbackToCut`, suppression symétrique des chevauchements sortant/entrant, recalcul exact de `timelineStartMs`, `timelineEndMs` et `totalDurationMs`, suppression des fondus audio et effets `WHIP_PAN` résiduels, et nettoyage des fichiers intermédiaires. Couvert par [TransitionTimelineReconcilerTest.kt](file:///c:/Users/acer/claude/ShortFilm/engine/timeline/src/test/kotlin/com/shortfilm/engine/timeline/TransitionTimelineReconcilerTest.kt) (6 scénarios) et [TransitionFallbackReconciliationRendererTest.kt](file:///c:/Users/acer/claude/ShortFilm/engine/renderer/src/test/kotlin/com/shortfilm/engine/renderer/TransitionFallbackReconciliationRendererTest.kt).
2. **Timestamps PTS réels dans l'analyse vidéo ([VideoFrameSampler.kt](file:///c:/Users/acer/claude/ShortFilm/engine/analyzer/src/main/kotlin/com/shortfilm/engine/analyzer/VideoFrameSampler.kt), [SourceAnalyzer.kt](file:///c:/Users/acer/claude/ShortFilm/engine/analyzer/src/main/kotlin/com/shortfilm/engine/analyzer/SourceAnalyzer.kt))** : décodage `MediaExtractor` + `MediaCodec` (plan Y) exploitant les vrais `BufferInfo.presentationTimeUs`, suivi explicite de provenance (`FrameTimestampSource.REAL_DECODER_PTS` vs `ESTIMATED_REQUESTED_FALLBACK`), filtrage strictement monotone/sans doublon via `FrameTimestampNormalizer`, et normalisation du mouvement par `deltaTimeMs`. Couvert par [VideoFrameSamplerPtsTest.kt](file:///c:/Users/acer/claude/ShortFilm/engine/analyzer/src/test/kotlin/com/shortfilm/engine/analyzer/VideoFrameSamplerPtsTest.kt).
3. **Sémantique explicite ML Kit & confiance de prise ([CameraModels.kt](file:///c:/Users/acer/claude/ShortFilm/domain/src/main/kotlin/com/shortfilm/domain/model/CameraModels.kt), [Level3SubjectDetector.kt](file:///c:/Users/acer/claude/ShortFilm/core/camera/src/main/kotlin/com/shortfilm/core/camera/Level3SubjectDetector.kt), [SubjectFramingEvaluator.kt](file:///c:/Users/acer/claude/ShortFilm/core/camera/src/main/kotlin/com/shortfilm/core/camera/SubjectFramingEvaluator.kt))** : distinction en 5 états (`SubjectDetectionStatus`: `SUBJECT_FOUND`, `NO_SUBJECT_DETECTED`, `DETECTOR_UNAVAILABLE`, `DETECTOR_ERROR_OR_INTERRUPTED`, `NOT_EXECUTED`), non-pénalisation des plans sans sujet attendu (`expectSubject = false`) et blocage de `RETAKE_SUBJECT_MISSING` sans données ML Kit utilisables. Couvert par [SubjectDetectionConfidenceTest.kt](file:///c:/Users/acer/claude/ShortFilm/core/camera/src/test/kotlin/com/shortfilm/core/camera/SubjectDetectionConfidenceTest.kt).
4. **Récupération ciblée CameraX sans `unbindAll()` ([GuidedCameraSessionController.kt](file:///c:/Users/acer/claude/ShortFilm/core/camera/src/main/kotlin/com/shortfilm/core/camera/GuidedCameraSessionController.kt), [CameraBindingCoordinator.kt](file:///c:/Users/acer/claude/ShortFilm/core/camera/src/main/kotlin/com/shortfilm/core/camera/CameraBindingCoordinator.kt))** : retrait complet de `provider.unbindAll()`, libération ciblée des seuls `UseCase` possédés et remise à zéro cohérente des références en cas d'échec total. Couvert par [GuidedCameraBindingRecoveryTest.kt](file:///c:/Users/acer/claude/ShortFilm/core/camera/src/test/kotlin/com/shortfilm/core/camera/GuidedCameraBindingRecoveryTest.kt).
5. **Vérification réelle du 60 FPS via `SessionConfig` CameraX ([DeviceCapabilityManager.kt](file:///c:/Users/acer/claude/ShortFilm/core/camera/src/main/kotlin/com/shortfilm/core/camera/DeviceCapabilityManager.kt), [SettingsScreen.kt](file:///c:/Users/acer/claude/ShortFilm/feature/settings/src/main/kotlin/com/shortfilm/feature/settings/SettingsScreen.kt), [GuidedCameraScreen.kt](file:///c:/Users/acer/claude/ShortFilm/feature/guided-camera/src/main/kotlin/com/shortfilm/feature/guidedcamera/GuidedCameraScreen.kt))** : remplacement de la déduction optimiste `CamcorderProfile` par `CameraInfo.getSupportedFrameRateRanges(SessionConfig)` pour `supports1080p60Fps` / `supports4K60Fps`, avec repli prudent à `30` FPS si `[60, 60]` n'est pas validé sur le pipeline actif.

### 6.2. Anomalies réelles découvertes et corrigées lors des essais sur Xiaomi 13 Ultra
Les tests instrumentés sur appareil physique ont permis de corriger 5 défauts supplémentaires que les tests JVM ne révélaient pas :
- **Media3 `EditedMediaItemSequence.Builder(List)`** ([Media3CompositionFactory.kt](file:///c:/Users/acer/claude/ShortFilm/engine/renderer/src/main/kotlin/com/shortfilm/engine/renderer/Media3CompositionFactory.kt)) : crash `IllegalStateException` (`TRACK_TYPE_NONE` `-2`) remplacé par un ensemble explicite `setOf(C.TRACK_TYPE_VIDEO[, C.TRACK_TYPE_AUDIO])` et `setOf(C.TRACK_TYPE_AUDIO)`.
- **Boucle musicale Media3 `.setIsLooping(true)`** ([Media3CompositionFactory.kt](file:///c:/Users/acer/claude/ShortFilm/engine/renderer/src/main/kotlin/com/shortfilm/engine/renderer/Media3CompositionFactory.kt)) : blocage de `DefaultAudioMixer` résolu par tuilage explicite d'instances `EditedMediaItem` + `CrossfadeGainAudioProcessor` dédiées sur `timeline.totalDurationMs`.
- **Effet de vitesse Media3 couplé** ([CinemaEffectsFactory.kt](file:///c:/Users/acer/claude/ShortFilm/engine/effects/src/main/kotlin/com/shortfilm/engine/effects/CinemaEffectsFactory.kt)) : remplacement de `Effects.createExperimentalSpeedChangingEffect` par `SpeedChangingAudioProcessor` + `SpeedChangeEffect` découplés pour éviter le blocage du graphe `Transformer`.
- **Probe `SessionConfig` 60 FPS** ([DeviceCapabilityManager.kt](file:///c:/Users/acer/claude/ShortFilm/core/camera/src/main/kotlin/com/shortfilm/core/camera/DeviceCapabilityManager.kt)) : suppression de `VideoCapture.Builder.setTargetFrameRate` redondant (lève `IllegalArgumentException` dans `SessionConfig.validateFrameRate()`).
- **Négociation `StreamSharing` CameraX** ([GuidedCameraSessionController.kt](file:///c:/Users/acer/claude/ShortFilm/core/camera/src/main/kotlin/com/shortfilm/core/camera/GuidedCameraSessionController.kt), [DeviceCapabilityManager.kt](file:///c:/Users/acer/claude/ShortFilm/core/camera/src/main/kotlin/com/shortfilm/core/camera/DeviceCapabilityManager.kt)) : alignement explicite de `Preview` et `ImageAnalysis` sur `RATIO_16_9_FALLBACK_AUTO_STRATEGY` pour éviter le repli en `480×720`.

### 6.3. Résultats instrumentés réels sur Xiaomi 13 Ultra (`2304FPN6DG`, Android / ADB sans fil)
Exécutés via [RealRenderPipelineQualificationAndroidTest.kt](file:///c:/Users/acer/claude/ShortFilm/app/src/androidTest/kotlin/com/shortfilm/app/RealRenderPipelineQualificationAndroidTest.kt) et [Camera60FpsHardwareQualificationAndroidTest.kt](file:///c:/Users/acer/claude/ShortFilm/app/src/androidTest/kotlin/com/shortfilm/app/Camera60FpsHardwareQualificationAndroidTest.kt) : **`OK (3 tests)` en `132,667 s`**. *(Note : `:app:connectedDebugAndroidTest` échoue sous Windows AGP 8.13 UTP à cause du `:` dans le port ADB sans fil ; l'exécution directe via `am instrument` après `installDebug` + `installDebugAndroidTest` contourne uniquement ce bug de chemin de rapport UTP.)*

#### A. Exports MP4 réels via Media3 `Transformer` (`FilmRenderEngine`)
| Scénario exporté | Durée attendue | Durée MP4 (`MediaExtractor` / `MediaMetadataRetriever`) | Écart | Frames / Résolution affichée | Contrôle visuel des frames |
| :--- | :---: | :---: | :---: | :---: | :--- |
| **`cinematic_16_9`** (3 clips 4K/1080p + titre + LUT `TEAL_ORANGE_CINEMA` + `Cross Dissolve` + `Whip Pan` + `Slow-Mo 0.5x` + audio + musique) | `10 100 ms` | `10 143 ms` | `+43 ms` | `293` frames · `1920×1080` (`rot0`) | Titre d'ouverture, LUT chaude/contrastée, fondu GL bi-texture, flou directionnel Whip Pan et ralenti vérifiés visuellement |
| **`social_9_16`** (même séquence en recadrage vertical `9:16`) | `10 100 ms` | `10 143 ms` | `+43 ms` | `293` frames · `1080×1920` (codé `1920×1080@rot90`) | Recadrage vertical, titre centré et fondu GL vérifiés visuellement |
| **`fallback_reconciled`** (2 clips 720p avec échec `WHIP_PAN` simulé -> repli `CUT`) | `6 000 ms` | `6 025 ms` | `+25 ms` (< 1 frame à 30 fps) | `171` frames · `1280×720` | Timeline réconciliée sans chevauchement ni effet `WHIP_PAN` résiduel |

#### B. Sondage CameraX `SessionConfig` & captures MP4 réelles
- **Capacités `DeviceCapabilityManager`** : `tier=ADVANCED`, `supports4K=true`, `supports1080p=true`, **`supports60Fps=false`**, **`supports1080p60=false`**, **`supports4K60=false`**, `stab=true`.
- **Plages `SessionConfig` observées** (`back camera`) :
  - Caméra générale : `[15-15, 24-24, 14-30, 25-30, 30-30]`
  - `FHD_1080p` (`3 use cases` & `2 use cases`) : `[15-15, 24-24, 14-30, 25-30, 30-30]` (`isSessionConfig60Supported=false`)
  - `UHD_4K` (`3 use cases` avec `ImageAnalysis`) : `[]` (combinaison non supportée) ; (`2 use cases` `Preview+VideoCapture`) : `[15-15, 24-24, 14-30, 25-30, 30-30]` (`isSessionConfig60Supported=false`)

| Configuration | Pipeline | Demande vs Réalité | Résolution | Durée MP4 / Span PTS | Frames réelles (`actualFrames`) | Nominal métadonnée vs FPS observé |
| :--- | :--- | :--- | :---: | :---: | :---: | :--- |
| **`1080p @ 30 FPS`** *(exécution finale 07:05, éclairage intérieur faible)* | `3 use cases` (`Preview+Video+Analysis`) | `requestedFps=30` | `1080×1920` | `7 364 ms` / `7 331 ms` | `48` frames (`50` frames d'analyse reçues) | Nominal `7` · Observé **`6,41 FPS`** *(des essais précédents mieux éclairés sur le même pipeline ont mesuré `23,90 FPS` / nominal `24` sur `64` frames et `28,87 FPS` / nominal `29` sur `81` frames, illustrant l'abaissement d'exposition auto en basse lumière)* |
| **`4K @ 30 FPS`** | `2 use cases` (`Preview+Video`, sans `ImageAnalysis`) | `requestedFps=30` | `3840×2160` | `4 463 ms` / `4 429 ms` | `30` frames | Nominal `7` · Observé **`6,55 FPS`** *(un essai antérieur a relevé `7,33 FPS` sur `43` frames)* |
| **`1080p @ 60 FPS`** | Non exécutée (`SKIPPED`) | `[60, 60]` non exposé par `SessionConfig` | — | — | — | **Option masquée / repli prudent `30 FPS`** |
| **`4K @ 60 FPS`** | Non exécutée (`SKIPPED`) | `[60, 60]` non exposé par `SessionConfig` | — | — | — | **Option masquée / repli prudent `30 FPS`** |

### 6.4. Limites restantes & vérifications non exécutées dans cette campagne
- L'évaluation **subjective humaine** des 7 axes cinématographiques (Section 5.1) sur un tournage utilisateur réel de bout en bout avec APK Release R8 signé reste à réaliser manuellement.
- Les essais physiques multi-appareils sur **Android 14 (API 34)**, **Android 15 (API 35)** et terminaux d'entrée/milieu de gamme restent en dehors de ce banc mono-appareil (Xiaomi 13 Ultra).
- CameraX `1.7.0` sur cet appareil ne publie pas la plage `[60, 60]` dans `CameraInfo.getSupportedFrameRateRanges(SessionConfig)` : le code évite donc correctement d'annoncer un faux support 60 FPS, mais une activation 60 FPS via flux Camera2 à haute vitesse propriétaire reste hors périmètre.
