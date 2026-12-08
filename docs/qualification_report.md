# Rapport de Qualification Cinématographique & Technique — Short Film Maker (Phases 0–7 & Qualification Finale)

Ce document consigne la qualification du dépôt à l'issue des **Phases 0 à 7**, de la remédiation post-Phase 7 (`8e9e2e2`) et de la **qualification média finale (`fix/final-media-qualification`)** sur **Xiaomi 13 Ultra (`2304FPN6DG`)**, en distinguant explicitement :
1. Les **tests unitaires JVM** ;
2. Les **tests instrumentés Android** (`androidTest`) ;
3. Les **essais matériels sur appareil physique** (CameraX `30/60 FPS` stricts et APK **Release R8**) ;
4. La **revue humaine cinématographique & multi-appareils** (non exécutée).

---

## 1. Environnement technique vérifié

| Paramètre | Baseline Phase 0 | État Phase 7 (`b84c094`) | Qualification finale (`fix/final-media-qualification`) |
| :--- | :--- | :--- | :--- |
| **Branche de qualification** | `chore/quality-baseline-ci` (`f14fd32`) | `main` (`b84c094`) | `fix/final-media-qualification` (sur `8e9e2e2`) |
| **JDK / Gradle / AGP / Kotlin** | JDK `21.0.10`, Gradle `8.13`, AGP `8.13.2`, Kotlin `2.1.20` | JDK `21.0.10`, Gradle `8.13`, AGP `8.13.2`, Kotlin `2.1.20` | JDK `21.0.10`, Gradle `8.13`, AGP `8.13.2`, Kotlin `2.1.20` |
| **SDK Android** | `compileSdk = 35`, `targetSdk = 35`, `minSdk = 29` | **`compileSdk = 36`** (15 modules), **`targetSdk = 36`** (`:app`), `minSdk = 29` | **`compileSdk = 36`** (15 modules), **`targetSdk = 36`** (`:app`), `minSdk = 29` |
| **Media3 / CameraX** | Media3 `1.5.1` · CameraX `1.4.2` | **Media3 `1.11.1`** · **CameraX `1.7.0`** | **Media3 `1.11.1`** · **CameraX `1.7.0`** |
| **Modèle économique & Billing** | Maquette Freemium | **100 % Gratuit** — 0 permission `BILLING`, 0 paywall | **100 % Gratuit préservé** (0 Billing / 0 paywall) |
| **Build Release (R8)** | `isMinifyEnabled = false` | `isMinifyEnabled = true` + `isShrinkResources = true` | `isMinifyEnabled = true` + `isShrinkResources = true` + **vérifié en CI GitHub Actions** |
| **Tests unitaires (JVM)** | `24` uniques (`37` exéc., `9` suites) | `104` uniques (`177` exéc., `30` suites) | **`140` uniques (`243` exécutions, `37` suites, `66` rapports XML)** — `0` échec, `0` erreur, `0` ignoré |
| **Analyse Lint (`lintDebug`)** | `0` erreur, `59` avertissements | `0` erreur, `37` avertissements | **`0` erreur**, **`38` avertissements** (`11/15` modules Android à `0` warning) |
| **APK Debug / Release R8** | Debug : `162 248 181` octets | Debug : `173 985 050` o · Release R8 : `95 517 000` o | Debug : `167 799 560` o · Release R8 : **`95 533 384` o** (`mapping.txt` `86 284 704` o) · Test : `1 773 160` o |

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
| **`cinematic_16_9`** (4 clips synthétiques `1280×720` à `30/30/60/30 fps` + titre + LUT `WARM_CINEMA` + `Cross Dissolve` + `Whip Pan` + `Slow-Mo 0.5x` + audio + musique) | `10 100 ms` | `10 143 ms` | `+43 ms` | `294` frames · `1920×1080` (`rot0`) | Titre d'ouverture, LUT `WARM_CINEMA`, fondu GL bi-texture, flou Whip Pan et ralenti vérifiés |
| **`social_9_16`** (même séquence en recadrage vertical `9:16`) | `10 100 ms` | `10 143 ms` | `+43 ms` | `294` frames · `1080×1920` (codé `1920×1080@rot90`) | Recadrage vertical, titre centré et fondu GL vérifiés |
| **`fallback_reconciled`** (2 clips synthétiques `1280×720` avec échec `CROSS_DISSOLVE` simulé -> repli `CUT`) | `6 000 ms` | `6 025 ms` | `+25 ms` (< 1 frame à 30 fps) | `171` frames · `1280×720` | Timeline réconciliée sans chevauchement ni effet résiduel |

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

*(Note : lors de la campagne précédente en éclairage intérieur faible, le capteur était descendu à `6,41–6,55 FPS` ; la campagne finale Section 7 ci-dessous valide la tenue réelle à **`29,98 FPS` (1080p)** et **`30,03 FPS` (4K)** sous éclairage stable et seuils stricts.)*

### 6.4. Limites restantes & vérifications non exécutées dans cette campagne
- L'évaluation **subjective humaine** des 7 axes cinématographiques (Section 5.1) sur un tournage utilisateur réel de bout en bout avec APK Release R8 signé reste à réaliser manuellement.
- Les essais physiques multi-appareils sur **Android 14 (API 34)**, **Android 15 (API 35)** et terminaux d'entrée/milieu de gamme restent en dehors de ce banc mono-appareil (Xiaomi 13 Ultra).
- CameraX `1.7.0` sur cet appareil ne publie pas la plage `[60, 60]` dans `CameraInfo.getSupportedFrameRateRanges(SessionConfig)` : le code évite donc correctement d'annoncer un faux support 60 FPS, mais une activation 60 FPS via flux Camera2 à haute vitesse propriétaire reste hors périmètre.

---

## 7. Qualification finale média, audio/visuel, cycle export & Release R8 (`fix/final-media-qualification`)

### 7.1. Couche 1 — Tests unitaires JVM (`140` uniques, `243` exécutions, `0` échec)
- **Continuité audio & gains sans saturation** ([Media3CompositionFactory.kt](file:///c:/Users/acer/claude/ShortFilm/engine/renderer/src/main/kotlin/com/shortfilm/engine/renderer/Media3CompositionFactory.kt), [OriginalAudioLanePlannerTest.kt](file:///c:/Users/acer/claude/ShortFilm/engine/renderer/src/test/kotlin/com/shortfilm/engine/renderer/OriginalAudioLanePlannerTest.kt)) : séparation de la piste vidéo (`TRACK_TYPE_VIDEO`, `.setRemoveAudio(true)` sur clips et ponts GL) et de pistes audio parallèles (`OriginalAudioLanePlanner`, bornes sources non tronquées + `addGap(...)` + `CrossfadeGainAudioProcessor` *equal-power*) et matrice de gains anti-écrêtage (`0.70f` audio seul, `0.90f` musique seule, `0.50f` + `0.25f` mixés).
- **Qualification stricte 30/60 FPS CameraX** ([CameraFrameRateQualificationAnalyzer.kt](file:///c:/Users/acer/claude/ShortFilm/core/camera/src/main/kotlin/com/shortfilm/core/camera/CameraFrameRateQualificationAnalyzer.kt), [CameraFrameRateQualificationAnalyzerTest.kt](file:///c:/Users/acer/claude/ShortFilm/core/camera/src/test/kotlin/com/shortfilm/core/camera/CameraFrameRateQualificationAnalyzerTest.kt)) : calcul sur PTS `MediaExtractor` (seuil minimum `90 %` de la cible soit `27,0 FPS` / `54,0 FPS`, `droppedRatio <= 5 %`, `irregularRatio <= 10 %`, intervalle max `<= 100 ms` / `50 ms`) avec distinction explicite entre `PASSED`, `INCONCLUSIVE_LOW_LIGHT_VFR`, `INCONCLUSIVE_THERMAL_THROTTLED` et `FAILED_RECORDING`.
- **Durcissement DAO / Service / PTS** ([Daos.kt](file:///c:/Users/acer/claude/ShortFilm/core/database/src/main/kotlin/com/shortfilm/core/database/dao/Daos.kt), [FilmRenderForegroundService.kt](file:///c:/Users/acer/claude/ShortFilm/engine/renderer/src/main/kotlin/com/shortfilm/engine/renderer/FilmRenderForegroundService.kt), [VideoFrameSampler.kt](file:///c:/Users/acer/claude/ShortFilm/engine/analyzer/src/main/kotlin/com/shortfilm/engine/analyzer/VideoFrameSampler.kt)) : `RenderJobDao.updateProgress` borné à `AND status = 'running'`, helper `cancelRender(context)`, et garde PTS négatif + `maxIterations = 400` dans `VideoFrameSampler`.

### 7.2. Couche 2 — Tests instrumentés Android exécutés (`Xiaomi 13 Ultra`, `192.168.1.4:42713`)

| Suite instrumentée | Résultat | Durée | Mesures clés vérifiées |
| :--- | :---: | :---: | :--- |
| [AudioTransitionContinuityAndroidTest.kt](file:///c:/Users/acer/claude/ShortFilm/app/src/androidTest/kotlin/com/shortfilm/app/AudioTransitionContinuityAndroidTest.kt) | **`OK (3 tests)`** | `116,274 s` | **Scénario A** (audio original seul sur Cross Dissolve) : `minBodyRms=0.0591`, `minBridgeRms=0.0591`, `clipped=0.0`, `goertzel440=0.0627`, `goertzel660=0.0503`. **Scénario B** (musique seule sur transition + jointure 5 s) : `minTransitionRms=0.0844`, `meanBodyRms=0.0866`, `minBodyRms=0.0035` *(conforme à l'atténuation native `0,0077` à `4948 ms` de `travel_ambient_01.wav`)*, `clipped=0.0`. **Scénario C** (mix A+B) : `minBodyRms=0.0431`, `minBridgeRms=0.0465`, `peak=0.1481`, `clipped=0.0`. |
| [VisualTransitionQualificationAndroidTest.kt](file:///c:/Users/acer/claude/ShortFilm/app/src/androidTest/kotlin/com/shortfilm/app/VisualTransitionQualificationAndroidTest.kt) | **`OK (1 test)`** | `66,705 s` | **Cross Dissolve** : avant rouge `(245,115,96)` → milieu mélangé `(175,136,187)` (`midLuma=153.8`, sans fondu noir) → après bleu `(101,154,246)`. **Whip Pan** : `minBridgeLuma=163.3`, `maeFromBefore=65.3`, `maeFromAfter=59.0`, flou horizontal `26.30 -> 20.22 -> 14.86`. **CUT fallback** : 1ère frame entrante propre (`afterFirstLuma=203.2`, `maeAfterVsSteadyD=8.7`, `maeAfterVsBefore=93.9`). |
| [FullExportLifecycleIntegrationAndroidTest.kt](file:///c:/Users/acer/claude/ShortFilm/app/src/androidTest/kotlin/com/shortfilm/app/FullExportLifecycleIntegrationAndroidTest.kt) | **`OK (4 tests)`** | `60,384 s` | **Succès E2E** via `FilmRenderForegroundService` -> Room (`QUEUED` -> `RUNNING` -> progression `7..99` -> `COMPLETED` `100 %`, `.mp4.tmp` présent puis supprimé) -> `MediaStore` (`IS_PENDING=0`, `870 635` o, A/V lisible, `EXPORTED`). **Annulation** (`CANCELLED`, projet intact `SHOOTING`, 0 `.mp4.tmp`/MediaStore). **Échec MP4 corrompu + reprise** (`FAILED`, projet intact puis ré-export réussi). **Récupération orphelin simulée** (état DB/disque simulé sans `SIGKILL` OS : `.mp4.tmp` supprimé, `INTERRUPTED`). |
| [VideoFrameSamplerRealMp4AndroidTest.kt](file:///c:/Users/acer/claude/ShortFilm/app/src/androidTest/kotlin/com/shortfilm/app/VideoFrameSamplerRealMp4AndroidTest.kt) | **`OK (3 tests)`** | `163,791 s` | `PTS_CONST_24FPS` (`7` éch., `208..2375 ms`), `PTS_CONST_30FPS` (`7` éch., `200..2366 ms`), **`PTS_CONST_60FPS`** (`8` éch., `200..2700 ms` en `REAL_DECODER_PTS`), `PTS_VFR_AND_GOP` (`dtRange=65..545 ms`, `motionRange=0.055..0.376`, long GOP 3 s = `7` éch.), `PTS_DUP_AND_FALLBACK` (doublons statiques réduits à `1` frame, repli `file=null` marqué `ESTIMATED_REQUESTED_FALLBACK`). |
| [RealRenderPipelineQualificationAndroidTest.kt](file:///c:/Users/acer/claude/ShortFilm/app/src/androidTest/kotlin/com/shortfilm/app/RealRenderPipelineQualificationAndroidTest.kt) | **`OK (2 tests)`** | `41,929 s` | Re-validé avec la composition audio multi-pistes (`cinematic_16_9` `10 143 ms` / `294` frames, `social_9_16` `10 143 ms` / `294` frames, `fallback_reconciled` `6 025 ms` / `171` frames). |

### 7.3. Couche 3 — Qualification matérielle sur appareil physique (`Xiaomi 13 Ultra`) & Release R8

1. **Qualification CameraX 30/60 FPS sous seuils stricts** ([Camera60FpsHardwareQualificationAndroidTest.kt](file:///c:/Users/acer/claude/ShortFilm/app/src/androidTest/kotlin/com/shortfilm/app/Camera60FpsHardwareQualificationAndroidTest.kt), annotée `@PhysicalDeviceQualification`) : **`OK (1 test)` en `13,153 s`** *(éclairage intérieur stable, thermique nominal `maxThermal=0`)* :

| Scénario | Pipeline | Résolution | Durée / Span PTS | Frames | Nominal vs FPS effectif (`MediaExtractor`) | Drops / Irréguliers / Intervalles (min/méd/p95/max ms) | Luma / Verdict |
| :--- | :--- | :---: | :---: | :---: | :---: | :---: | :---: |
| **`1080p @ 30 FPS`** | `3 use cases` (`Preview+Video+Analysis`) | `1080×1920` | `5 036 ms` / `5 002 ms` | `151` (`154` preview) | Nominal `30` · Effectif **`29,98 FPS`** | `0.000` / `0.000` · `33.3 / 33.3 / 33.3 / 37.7` | `130,8` · **`PASSED`** |
| **`4K @ 30 FPS`** | `2 use cases` (`Preview+Video`) | `3840×2160` | `5 129 ms` / `5 095 ms` | `154` | Nominal `30` · Effectif **`30,03 FPS`** | `0.000` / `0.000` · `31.9 / 33.3 / 33.3 / 34.7` | `134,0` · **`PASSED`** |
| **`1080p @ 60 FPS`** | Non exécuté | — | — | — | `[60, 60]` absent de `SessionConfig` | — | **`SKIPPED_UNSUPPORTED_BY_SESSION_CONFIG`** |
| **`4K @ 60 FPS`** | Non exécuté | — | — | — | `[60, 60]` absent de `SessionConfig` | — | **`SKIPPED_UNSUPPORTED_BY_SESSION_CONFIG`** |

2. **Vérification CI & APK Release R8 sur appareil** :
   - **Workflow CI** ([.github/workflows/android-ci.yml](file:///c:/Users/acer/claude/ShortFilm/.github/workflows/android-ci.yml)) : étendu avec `./gradlew assembleRelease --console=plain` et l'upload des artefacts `app-release-unsigned.apk` et `mapping.txt` (`86 284 704` octets) ; les tests annotés `@PhysicalDeviceQualification` sont exclus des runners GitHub standard et documentés pour banc matériel dédié.
   - **Installation & démarrage Release R8 sur Xiaomi 13 Ultra** : `app-release-unsigned.apk` (`95 533 384` octets, non-debuggable, `targetSdk=36`) signé temporairement localement via `apksigner` et installé sur `192.168.1.4:42713` — démarrage à froid réussi (`LaunchState: COLD`, `600 ms`, `PID=27432`, `ProfileInstaller` actif, `RenderThread` initialisé, `0` `AndroidRuntime:E` / `ClassNotFoundException` / `NoSuchMethodError` dans `logcat`), et conservation des classes critiques vérifiée dans `seeds.txt` (`FilmRenderForegroundService`, `TemplateDao_Impl`, `FilmProject`, `VideoTakeEntity`, `$$serializer`).
   - *Limite Release R8 sur appareil* : le parcours UI interactif manuel caméra → enregistrement → export sur l'APK Release R8 n'a pas été automatisé via ADB (`SecurityException: INJECT_EVENTS` + écran verrouillé MIUI AOD) ; ces flux fonctionnels complets ont en revanche été exécutés de bout en bout sur la build Debug via les suites instrumentées ci-dessus.

### 7.4. Couche 4 — Revue cinématographique humaine & multi-appareils *(NON EXÉCUTÉE)*
- La **recette humaine subjective sur les 7 axes cinématographiques** (Section 5.1) et la **matrice multi-appareils** (API 34, API 35, terminaux milieu de gamme — Section 5.2) demeurent **NON EXÉCUTÉES** dans ce périmètre mono-appareil automatisé.

---

## 8. Finalisation UI, guides vidéo, effets étendus & système JSON v3 (`fix/final-media-qualification`)

### 8.1. Évolutions livrées sur la branche
1. **Placement fixe du bandeau de télémétrie** ([GuidedCameraScreen.kt](file:///c:/Users/acer/claude/ShortFilm/feature/guided-camera/src/main/kotlin/com/shortfilm/feature/guidedcamera/GuidedCameraScreen.kt), [GuidedCameraHudStabilityAndroidTest.kt](file:///c:/Users/acer/claude/ShortFilm/app/src/androidTest/kotlin/com/shortfilm/app/GuidedCameraHudStabilityAndroidTest.kt)) :
   - Déplacement de `Level2TelemetryStrip` dans la zone basse du viseur, juste au-dessus de `zoom_presets_row` (`0.6x–5x`).
   - Hauteur strictement fixe (`height(68.dp)`), badges en `Row` défilable horizontalement + score de largeur fixe + conseil sur 1 ligne avec ellipsis pour garantir 0 déplacement de `ReferenceInstructionPipCard` et des commandes.
2. **Guides vidéo de mouvements, séparation du cadrage & validateur** ([MovementVideoGuidePlayer.kt](file:///c:/Users/acer/claude/ShortFilm/feature/guided-camera/src/main/kotlin/com/shortfilm/feature/guidedcamera/MovementVideoGuidePlayer.kt), [CameraMovementGuideCanvas.kt](file:///c:/Users/acer/claude/ShortFilm/core/designsystem/src/main/kotlin/com/shortfilm/core/designsystem/component/CameraMovementGuideCanvas.kt), [VideoAssetValidator.kt](file:///c:/Users/acer/claude/ShortFilm/engine/renderer/src/main/kotlin/com/shortfilm/engine/renderer/VideoAssetValidator.kt), [video_asset_generation_prompts.md](file:///c:/Users/acer/claude/ShortFilm/docs/video_asset_generation_prompts.md)) :
   - `FramingGuideOverlayCanvas` extrait indépendamment des flèches de mouvement.
   - `MovementVideoGuidePlayer` (un seul `ExoPlayer` recyclé, boucle 1:1 muette sur le plan actif, pause/reprise sur cycle de vie Android, dialogue agrandi au clic avec option grille de cadrage, repli vers `CameraMovementGuideCanvas` uniquement si `.mp4` absent/illisible).
   - Documentation complète des **23 prompts vidéo** (10 mouvements 1:1 `à générer` + 13 aperçus 16:9 actuellement placeholders synthétiques `320×180` 3s en attendant remplacement photoréaliste).
3. **5 nouvelles transitions GPU, 2 LUTs, post-traitements 0–100 %, garde thermique & Creator Mode** ([TransitionShaders.kt](file:///c:/Users/acer/claude/ShortFilm/engine/effects/src/main/kotlin/com/shortfilm/engine/effects/TransitionShaders.kt), [CinemaLut3DGenerator.kt](file:///c:/Users/acer/claude/ShortFilm/engine/effects/src/main/kotlin/com/shortfilm/engine/effects/CinemaLut3DGenerator.kt), [CinemaPostProcessGlEffect.kt](file:///c:/Users/acer/claude/ShortFilm/engine/effects/src/main/kotlin/com/shortfilm/engine/effects/CinemaPostProcessGlEffect.kt), [ThermalRenderPolicy.kt](file:///c:/Users/acer/claude/ShortFilm/engine/renderer/src/main/kotlin/com/shortfilm/engine/renderer/ThermalRenderPolicy.kt), [FilmEditorScreen.kt](file:///c:/Users/acer/claude/ShortFilm/feature/editor/src/main/kotlin/com/shortfilm/feature/editor/FilmEditorScreen.kt)) :
   - Transitions bi-textures GLSL ajoutées : `FADE_WHITE`, `SLIDE_LEFT`, `SLIDE_RIGHT`, `ZOOM_BLUR`, `LUMA_WIPE`, conservant la réconciliation symétrique `CUT` en cas de repli.
   - Filtres ajoutés : `BLACK_AND_WHITE`, `SEPIA`, plus curseur d'intensité LUT `0–100 %` dans `CinemaLut3DGenerator` et effets GPU `FILM_GRAIN`, `VIGNETTE`, `GLOW_HALATION` via `CinemaPostProcessGlEffect`.
   - `ThermalRenderPolicy.filterEffectsForThermal` désactive automatiquement `FILM_GRAIN` et `GLOW_HALATION` à partir de `ThermalLevel.SEVERE` tout en préservant LUT et vignette.
   - Interface Creator Mode enrichie (miniatures de prévisualisation calculées via `CinemaLut3DGenerator.transformSample`, curseurs intensité LUT/effets, sélecteur de transition et durée `200–700 ms`, option `Auto (Modèle)`), Quick Cinema inchangé et automatique.
4. **Câblage JSON, schéma `v3`, nettoyage `isPremium` & documentation** ([TemplateModels.kt](file:///c:/Users/acer/claude/ShortFilm/domain/src/main/kotlin/com/shortfilm/domain/model/TemplateModels.kt), [TemplateSchemaMigrator.kt](file:///c:/Users/acer/claude/ShortFilm/engine/template/src/main/kotlin/com/shortfilm/engine/template/TemplateSchemaMigrator.kt), [CinemaEffectsFactory.kt](file:///c:/Users/acer/claude/ShortFilm/engine/effects/src/main/kotlin/com/shortfilm/engine/effects/CinemaEffectsFactory.kt), [template_json_reference.md](file:///c:/Users/acer/claude/ShortFilm/docs/template_json_reference.md)) :
   - `TemplateShot.transitionOut` rendu nullable pour hériter réellement de `renderProfile.defaultTransition` lorsque omis (`travel_cinematic_001.json` et `alpine_roadtrip_001.json` mis à jour sur leurs coupes courantes).
   - `titleTypography` câblé dans `TitleTypographyPreset` (`CINEMA_SERIF`, `MODERN_BOLD`, `EDITORIAL_CLEAN`) sur `createOpeningTitleOverlayEffect`.
   - Migration `v1`/`v2` → `v3` supportant `lutIntensity`, `visualEffects` et `transitionDurationMs` ; suppression des 4 derniers `"isPremium": true` dans `cinematic_portrait_001.json`, `food_commercial_001.json`, `film_noir_001.json` et `packs_catalog.json`.

### 8.2. Vérifications automatisées finales
- **Tests unitaires JVM (`./gradlew.bat test`)** : **`156` tests uniques (`270` exécutions, `40` suites, `71` rapports XML)** — **`0` échec, `0` erreur, `0` ignoré**.
- **Analyse Lint (`lintDebug`)** : **`15` modules, `0` erreur, `40` avertissements**.
- **Builds APK (`assembleDebug`, `assembleRelease` R8, `assembleDebugAndroidTest`)** :
  - `app-debug.apk` : **`168 262 605` octets**
  - `app-release-unsigned.apk` *(R8 minifié + shrinkResources)* : **`95 615 304` octets** (`mapping.txt` : `87 412 851` octets)
  - `app-debug-androidTest.apk` : **`3 411 348` octets**

### 8.3. Essais instrumentés sur Xiaomi 13 Ultra (`2304FPN6DG`) & limites observées
- **Transitions & filtres GPU sur décodeur/encodeur matériel (`192.168.1.4:42713`)** :
  - `ExpandedTransitionsAndEffectsAndroidTest#newGpuTransitionsRenderDistinctVisualFramesInExportedMp4` : **`PASSÉ`** (vérification pixel réelle de `FADE_WHITE` luma médiane `> 200`, `SLIDE_LEFT` / `SLIDE_RIGHT` quadrants opposés, `ZOOM_BLUR` et `LUMA_WIPE`).
  - `ExpandedTransitionsAndEffectsAndroidTest#filtersIntensityAndGpuPostEffectsProduceMeasurablePixelChangesInExportedMp4` : sur la première exécution matérielle, `BLACK_AND_WHITE`, `SEPIA` (`0 %` vs `100 %`) et `VIGNETTE` ont réussi, tandis que `FILM_GRAIN` (taille 1×1 texel) avait été lissé par la quantification DCT 4×4 H.264 (`std = 2.14` vs `> 4.11`). Le shader `FILM_GRAIN` a été corrigé juste après (`grainCell = max(uTexelSize * 2.5, vec2(0.0025))`, amplitude `0.22`).
- **Tests non ré-exécutés sur appareil après le dernier correctif (`NOT EXECUTED`)** :
  - La liaison ADB sans fil (`192.168.1.4:42713`) a expiré et l'installation USB directe (`0xSZA10SECKILL`) a échoué/coupé (`Install via USB` MIUI + déconnexions USB). Par conséquent, la **ré-exécution post-correctif** sur appareil de `ExpandedTransitionsAndEffectsAndroidTest` (`FILM_GRAIN` + `GLOW_HALATION`), `BundledVideoAssetsValidationAndroidTest`, `GuidedCameraHudStabilityAndroidTest` et `MovementVideoGuideAndAssetValidatorAndroidTest` (dont le correctif `mainClock.autoAdvance = false` contourne `rememberInfiniteTransition` dans les tests Compose UI) reste **`NOT EXECUTED` sur matériel physique** jusqu'à reconnexion ADB stable.

### 8.4. Dépendances externes restantes (actifs vidéo photoréalistes)
- Les **10 vidéos 1:1 de mouvements** (`app/src/main/assets/guides/movements/{id}.mp4`) restent `à générer` via un générateur vidéo IA externe à l'aide des prompts fournis dans [video_asset_generation_prompts.md](file:///c:/Users/acer/claude/ShortFilm/docs/video_asset_generation_prompts.md) ; l'application reste pleinement fonctionnelle grâce au repli vectoriel `CameraMovementGuideCanvas`.
- Les **13 vidéos 16:9 d'aperçus de modèles** actuelles (`app/src/main/assets/previews/*_preview.mp4`) demeurent des placeholders synthétiques (`320×180`, 3s) en attendant leur remplacement photoréaliste selon les prompts dédiés.

---

## 9. Corrections d'audit final, parité Creator/Export et durcissement de validation (Post-`bfdc7ef`)

### 9.1. Travaux réalisés (commits séparés sur `fix/final-media-qualification`)
1. **Migration JSON v1/v2 → v3 (`1e41b27`)** :
   - `TemplateSchemaMigrator` matérialise désormais `"cut"` lorsqu'un modèle v1/v2 omet `transitionOut`, tout en conservant `null` en v3 (héritage de `renderProfiles.*.defaultTransition`). Les valeurs explicites sont préservées et la migration reste idempotente.
   - `travel_cinematic_001.json` et `alpine_roadtrip_001.json` passés explicitement en `schemaVersion: 3`.
   - 5 nouveaux scénarios + vérification d'idempotence ajoutés dans `TemplateParserTest` et documentés dans [template_json_reference.md](file:///c:/Users/acer/claude/ShortFilm/docs/template_json_reference.md).
2. **Parité `lutIntensity` / `visualEffects` Creator Mode ↔ Export MP4 & aperçu indicatif (`7d369d9`)** :
   - Séparation explicite des surcharges utilisateur nulles (`lutIntensityOverride: Float?`, `visualEffectsOverride: List<VisualEffectSpec>?` / `Map<VisualEffectType, Float>?`) par rapport aux valeurs JSON (`RenderProfileSpec`) dans `EditorControlsState`, `RenderRequestOptions`, `RenderRequestOptionsCodec`, `FilmRenderEngine` et `EditorOptionsResolver`.
   - Sans intervention manuelle, `Creator Mode` et `Quick Cinema` conservent exactement `RenderProfileSpec.lutIntensity` et `RenderProfileSpec.visualEffects` ; les boutons `Auto (Modèle)` et `Auto` restaurent la configuration du modèle, et un changement `Cinematic ↔ Social` recalcule les valeurs Auto depuis le nouveau profil tout en conservant les surcharges manuelles explicites.
   - Mention explicite ajoutée dans `TimelinePreviewPlayerCard` et `CreatorGradingAndAudioPanel` : l'aperçu temps réel Compose reste indicatif tandis que la LUT 3D (.cube) et les shaders GLSL complets s'appliquent lors de l'encodage MP4.
   - 6 tests ajoutés dans `EditorLutAndEffectsResolutionTest` + test `RenderRequestOptionsCodec` dans `ThermalRenderPolicyAndCancellationTest`.
3. **Lecteur de démonstrations vidéo de mouvements (`4095ccc`)** :
   - `MovementVideoGuidePlayer` passe en lecture unique (`Player.REPEAT_MODE_OFF`) avec maintien de la dernière image (`setKeepContentOnPlayerReset(true)`), overlay Rejouer (`movement_guide_replay_button`), redémarrage automatique au changement de mouvement/URI, libération complète du lecteur lorsque `isPausedExternally = true` (au plus `1` `ExoPlayer` actif à l'ouverture de `MovementVideoPreviewDialog`, `0` après fermeture) et `assetResolver` injectable pour éviter toute dépendance à l'absence d'un asset spécifique dans les tests.
   - Documentation mise à jour dans [video_asset_generation_prompts.md](file:///c:/Users/acer/claude/ShortFilm/docs/video_asset_generation_prompts.md) et 6 cas couverts dans `MovementVideoGuideAndAssetValidatorAndroidTest`.
4. **Validateur 23 assets, tests GPU multi-points et clarté thermique (`95aafe8`)** :
   - `VideoAssetMetadata.hasLoopBoundaryFrames` renommé `hasValidStartAndEndFrames`, ajout de `VideoCatalogValidationReport` + `VideoAssetValidator.validateAllExpectedAssets` (`isCompleteCatalogValid` reste strictement `false` tant que des assets manquent, avec budget global `≤ 25 Mo`).
   - `BundledVideoAssetsValidationAndroidTest` vérifie désormais l'ensemble du catalogue de 23 chemins attendus (13 previews présentes et valides + 10 guides mouvements manquants explicitement signalés).
   - `ExpandedTransitionsAndEffectsAndroidTest` renforcé sur 5 instants (`0/25/50/75/100 %`) et comparé à `CROSS_DISSOLVE` (damier haute fréquence pour `ZOOM_BLUR`, clip divisé haut clair / bas sombre pour `LUMA_WIPE`, variance spatiale + variation temporelle bornée pour `FILM_GRAIN`).
   - Clarification thermique pré-passe vs mi-passe (`disableHeavyGpuEffects`, `heavyEffectsFilteredForThermal`, copies distinctes pré-passe vs `WARN_ONLY` mi-passe vs `ABORT_CRITICAL` dans `FilmRenderEngine`, `FilmRenderForegroundService` et `FilmExportScreen`).

### 9.2. Vérifications automatisées finales
- **Build & tests JVM complets (`./gradlew.bat clean test lintDebug assembleDebug assembleRelease`)** : **`BUILD SUCCESSFUL`** (exécuté après le dernier commit de code `95aafe8`)
  - **`165` tests unitaires uniques (`287` exécutions, `41` suites, `73` rapports XML)** — **`0` échec, `0` erreur, `0` ignoré**.
- **Analyse Lint (`lintDebug`)** : **`15` modules, `0` erreur, `40` avertissements**.
- **Builds APK (`assembleDebug`, `assembleRelease` R8, `:app:assembleDebugAndroidTest`)** :
  - `app-debug.apk` : **`168 078 319` octets**
  - `app-release-unsigned.apk` *(R8 minifié + shrinkResources)* : **`95 631 688` octets** (`mapping.txt` : `87 637 417` octets)
  - `app-debug-androidTest.apk` : **`3 114 615` octets**

### 9.3. État des tests instrumentés sur appareil physique (`Xiaomi 13 Ultra`)
- **Appareil & transport** : `Xiaomi 13 Ultra` (`2304FPN6DG`, Android 14), ADB sans fil (`100.85.1.139:42519`).
- **Compilation `androidTest`** : **`PASSÉ`** (`:app:assembleDebugAndroidTest`, `3 119 287` octets, incluant le correctif GLSL `6267304` découvert durant la qualification matérielle : correction de l'aliasing temporel 24 fps de `FILM_GRAIN` via `floor(uTimeSec * 24.0 + 0.5)` et ancrage en haut à droite de `LIGHT_LEAK` via `leakCenter.y = 0.84`).
- **Exécution matérielle via `am instrument -w -e class ...`** : **`9` suites exécutées, `21/21` tests PASS, `0` échec, `0` ignoré** (`278,45 s` cumulés JUnit / `294,02 s` temps mur) :
  1. `BundledVideoAssetsValidationAndroidTest` : **`OK (1 test)`** — `3,816 s` (mur `5,25 s`)
  2. `ExpandedTransitionsAndEffectsAndroidTest` : **`OK (2 tests)`** — `41,004 s` (mur `42,41 s`) *(après `6267304`)*
  3. `VisualTransitionQualificationAndroidTest` : **`OK (1 test)`** — `26,283 s` (mur `27,64 s`)
  4. `AudioTransitionContinuityAndroidTest` : **`OK (3 tests)`** — `41,793 s` (mur `42,82 s`)
  5. `VideoFrameSamplerRealMp4AndroidTest` : **`OK (3 tests)`** — `36,355 s` (mur `37,55 s`)
  6. `RealRenderPipelineQualificationAndroidTest` : **`OK (2 tests)`** — `54,135 s` (mur `55,23 s`)
  7. `FullExportLifecycleIntegrationAndroidTest` : **`OK (4 tests)`** — `61,062 s` (mur `62,12 s`)
  8. `GuidedCameraHudStabilityAndroidTest` : **`OK (3 tests)`** — `3,915 s` (mur `7,81 s`) *(après autorisation HyperOS « Afficher les fenêtres pop-up en arrière-plan » pour `Short Film Maker`)*
  9. `MovementVideoGuideAndAssetValidatorAndroidTest` : **`OK (2 tests)`** — `10,085 s` (mur `13,19 s`)
- **Suite non réexécutée** : `Camera60FpsHardwareQualificationAndroidTest` n'a pas été réexécuté lors de cette passe (conditions caméra physique/trépied dédiées requises ; inchangé depuis la qualification `9fd31d2`).

### 9.4. Actifs vidéo restants
- **10 vidéos de démonstration des mouvements (`app/src/main/assets/guides/movements/{id}.mp4`)** : `à générer` (repli vectoriel `CameraMovementGuideCanvas` actif par défaut).
- **18 vidéos d'aperçus de modèles (`app/src/main/assets/previews/*_preview.mp4`)** : placeholders synthétiques `320×180` (3s) embarqués et validés techniquement (catalogue complet de `28` chemins attendus contrôlé par `BundledVideoAssetsValidationAndroidTest`), en attente des médias photoréalistes définitifs.

---

## 10. Campagne d'enrichissement Phases 1 à 6 & qualification finale `v1.0.0-rc1`

### 10.1. Qualification logicielle statique, unitaires et packaging Release R8

- **Tests unitaires JVM** (`lint` + tests `:data` + ensemble des modules JVM/Android) : `46` fichiers XML, **`191` tests exécutés, `0` échec, `0` erreur, `0` ignoré**.
- **Android Lint (`lintDebug` avec [lint.xml](file:///c:/Users/acer/claude/ShortFilm/lint.xml))** : **`15` rapports XML, `0` erreur, `0` avertissement**.
- **Internationalisation FR / EN** : **`297` clés** paritaires entre `values/strings.xml` (`tools:locale="fr"`) et `values-en/strings.xml` (`tools:locale="en"`) sur **`8` modules** (`app`: `5`, `feature:home`: `34`, `feature:settings`: `30`, `feature:export`: `35`, `feature:templates`: `42`, `feature:project`: `42`, `feature:guided-camera`: `48`, `feature:editor`: `61`).
- **Actifs multimédias embarqués (Phase 5)** :
  - `10` pistes audio stéréo `44,1 kHz` AAC `.m4a` (`4,28 MiB` total, cible `-14 LUFS`, 23,3–28,6 s) validées par `AudioAssetValidator`.
  - `28/28` actifs vidéo H.264 photoréalistes (`20,30 MiB <= 25 MiB` budget) : `10` guides mouvement `512×512` (`4,52 MiB`) + `18` aperçus `960×540` (`15,78 MiB`) + `18` vignettes PNG.
- **Builds Release R8 (`:app:assembleRelease :app:bundleRelease --no-parallel`)** :
  - `app/build/outputs/apk/release/app-release-unsigned.apk` : **`67 605 507` octets (`64,47 MiB`)** — conforme au seuil CI `<= 68 157 440` octets (`65 MiB`).
  - `app/build/outputs/bundle/release/app-release.aab` : **`57 302 545` octets (`54,65 MiB`)** — conforme au seuil CI `<= 57 671 680` octets (`55 MiB`).
  - ABIs embarquées : `['arm64-v8a', 'armeabi-v7a']` (`10` bibliothèques `.so`), **aucune bibliothèque native `face_detector` embarquée** (`[]`, modèle dégroupé Play Services).
- **CI GitHub Actions (`.github/workflows/android-ci.yml`)** : ajout de `bundleRelease`, des garde-fous de taille APK (`65 MiB`) / AAB (`55 MiB`), et du job `instrumented-emulator-tests` (émulateur API 34). *(Workflow vérifié localement sur les commandes équivalentes ; non encore déclenché sur les runners GitHub Actions distants.)*

### 10.2. Exécution matérielle finale sur Xiaomi 13 Ultra (`0xSZA10SECKILL`)

Exécutée après toutes les modifications de code/XML de la Phase 6 avec `app-debug.apk` et `app-debug-androidTest.apk` fraîchement installés :

| Suite exécutée (`adb shell am instrument`) | Résultat | Durée |
|---|---|---|
| `BundledVideoAssetsValidationAndroidTest` | **`OK (1 test)`** | `11.349s` |
| `OnboardingPersistenceAndroidTest` | **`OK (1 test)`** | `0.113s` |
| `GalleryVideoImportIntegrationAndroidTest` | **`OK (1 test)`** | `7.236s` |
| `EditorPreviewAndTitlesQualificationAndroidTest` | **`OK (1 test)`** | `17.67s` |
| `AudioTransitionContinuityAndroidTest` | **`OK (3 tests)`** | `47.872s` |
| `ExpandedTransitionsAndEffectsAndroidTest` | **`OK (2 tests)`** | `39.257s` |
| `FullExportLifecycleIntegrationAndroidTest` | **`OK (4 tests)`** | `60.841s` |
| **Total (7 suites ciblées)** | **`13` tests, `0` échec (`EXIT_CODE=0`)** | **`3m 04s` env.** |

### 10.3. Périmètre non ré-exécuté dans cette passe headless Phase 6
- Les tests nécessitant une session UI écran déverrouillé/caméra active (`Camera60FpsHardwareQualificationAndroidTest`, `GuidedCameraHudStabilityAndroidTest`) ainsi que les suites unitaires/render complémentaires (`MovementVideoGuideAndAssetValidatorAndroidTest`, `RealRenderPipelineQualificationAndroidTest`, `VideoFrameSamplerRealMp4AndroidTest`, `VisualTransitionQualificationAndroidTest`) qualifiées lors des lots précédents n'ont pas été relancés lors de cette passe headless Phase 6.

### 10.4. Différenciation des 18 aperçus modèles (CRF 26)
- **Chorégraphies par modèle** : refonte de [render_photoreal_assets.py](file:///c:/Users/acer/claude/ShortFilm/tools/render_photoreal_assets.py) avec `TEMPLATE_PREVIEW_RECIPES` pour générer `18` aperçus distincts (`2` à `5` plans par aperçu sur `6,5 s`, mouvements variés dont `pan_right`, `pan_left`, `tilt_up`, `tilt_down`, `push_in`, `macro_push_in`, `pull_out`, `orbit`, `dutch_orbit`, `handheld_static`, `speed_push_in`, `speed_pull_out`, `speed_pan_right`, `diagonal_pull_out`, `tilt_pull_out`, `cradle_orbit`, `slow_push_in`), transitions réelles (`cross_dissolve`, `whip_pan`, `zoom_blur`, `glitch`, `flash_cut`, `fade_black`, `wipe_right`, `wipe_left`, `light_leak_burn`, `cut`) et finitions adaptées (dont letterbox `2.35:1` sur `cinematic_trailer_001` et `film_noir_001`).
- **Vérification médias (`tools/ingest_media_assets.py verify --require-all-videos --max-video-mb 25`)** : `exit 0`, total vidéo **`19,39 MiB <= 25,00 MiB`** (`14,87 MiB` pour les `18` aperçus `960×540` `24 fps` `6500 ms` + `4,52 MiB` pour les `10` guides mouvement ; `18` vignettes PNG = `7,78 MiB`).
- **Rebuilds Release R8 (`:app:assembleDebug :app:assembleRelease :app:bundleRelease --no-parallel`)** :
  - `app/build/outputs/apk/release/app-release-unsigned.apk` : **`65 816 315` octets (`62,77 MiB <= 65 MiB`)**.
  - `app/build/outputs/bundle/release/app-release.aab` : **`55 512 306` octets (`52,94 MiB <= 55 MiB`)**, `face_detector_libs=[]`.
- **Tests JVM `:app:testDebugUnitTest --no-parallel`** : **`BUILD SUCCESSFUL`** (`2` XMLs, `4` tests, `0` échec, `0` erreur, `0` ignoré).
- **Matériel Xiaomi 13 Ultra (`192.168.1.4:37959`, ADB Wi-Fi)** : `app-debug.apk` et `app-debug-androidTest.apk` fraîchement installés (`Success`) puis validation complète de tous les actifs vidéo embarqués par `BundledVideoAssetsValidationAndroidTest` : **`OK (1 test)`** en **`7.291s`**.
