# Rapport d'implémentation et d'enrichissement — Short Film Maker

Ce document présente l'audit préalable, les correctifs de fiabilité, les capacités de montage et audio ajoutées, l'évolution du catalogue et les résultats de validation réalisés sur la branche `fix/final-media-qualification` à partir du commit de référence `9fd31d2`.

---

## 1. État initial du dépôt (au commit `9fd31d2`)

- **Branche active** : `fix/final-media-qualification` (synchronisée avec `origin/fix/final-media-qualification`, sans fusion sur `main` ; seul fichier non suivi préservé intact : `plan_correction.docx`).
- **Architecture modulaire Kotlin / Jetpack Compose / Clean Architecture** : `:app`, `:domain`, `:data`, `:core:common`, `:core:database`, `:core:designsystem`, `:core:camera`, `:engine:template`, `:engine:analyzer`, `:engine:timeline`, `:engine:effects`, `:engine:renderer`, `:feature:home`, `:feature:templates`, `:feature:project`, `:feature:guided-camera`, `:feature:editor`, `:feature:export`, `:feature:settings`.
- **Modèles & schéma JSON** : `schemaVersion` 1 à 3 (`11` modèles embarqués dans `templates/index.json` + `2` packs d'extension = `13` modèles).
- **Audio initial** : `3` boucles WAV (`travel_ambient_01.wav` 78 BPM, `coffee_acoustic_01.wav` 92 BPM, `commercial_pulse_01.wav` 118 BPM) et aucun bruitage SFX.
- **Transitions & post-traitements initiaux** : `10` transitions (`cut`, `cross_dissolve`, `whip_pan`, `match_cut`, `fade_black`, `fade_white`, `slide_left`, `slide_right`, `zoom_blur`, `luma_wipe`), `8` LUT 3D (`17×17×17`) et `3` effets GLSL (`film_grain`, `vignette`, `glow_halation`).
- **CI GitHub Actions** : `.github/workflows/android-ci.yml` (`./gradlew test`, `lintDebug`, `assembleDebug`, `assembleRelease` avec R8).

---

## 2. Problèmes effectivement constatés lors de l'audit

Vérification des points signalés dans l'audit initial :
- **Déjà résolus avant cette mission (`9fd31d2`)** :
  - `TemplateSchemaMigrator` (préservation du défaut historique `"cut"` en v1/v2 vs héritage `null` en v3).
  - `FilmEditorViewModel` & `EditorOptionsResolver` (suppression de l'écrasement implicite `1.0f` de `lutIntensity`).
  - `LiveColorGradingPreviewOverlay` (mention UI explicite d'aperçu indicatif).
  - `MovementVideoGuidePlayer` (lecture unique, maintien dernière frame, bouton Rejouer, lecteur unique actif, `assetResolver` injectable).
  - `VideoAssetValidator` (validation complète des guides + previews) et tests GPU multi-points (`0/25/50/75/100 %`).
  - Qualification CameraX par extraction réelle des timestamps PTS (`MediaExtractor`) et distinction des aperçus synthétiques vs médias finaux.
- **Défauts ou manques réels encore présents avant nos modifications** :
  1. **Capture CameraX (`GuidedCameraSessionController`)** : en cas d'erreur de finalisation (`VideoRecordEvent.Finalize.hasError()`) ou de fichier résultant vide (`0` octet), l'éventuel fichier partiel sur disque n'était pas nettoyé explicitement et un fichier `0` octet sans drapeau d'erreur pouvait remonter `onCompleted`.
  2. **Concurrence et fichiers temporaires d'export (`FilmRenderEngine`)** : `startRender()` reposait uniquement sur l'état du `StateFlow` au lieu d'un verrou atomique `AtomicBoolean`, laissant une fenêtre de course en cas de double déclenchement rapproché, et les artefacts `*.mp4.tmp` / `transitions_*` issus d'un crash précédent n'étaient pas purgés au démarrage d'un export.
  3. **Saturation audio (`EqualPowerFadeMath` / `CrossfadeGainAudioProcessor`)** : la sortie PCM 16 bits utilisait un écrêtage dur (`coerceIn`) sans protection douce de headroom pour les signaux chauds, et aucune voie bruitage (`SFX`) n'existait dans `Media3CompositionFactory`.
  4. **Courbes Speed Ramp brutales (`SpeedCurveCalculator`)** : `SPEED_RAMP` découpait le clip en seulement 3 paliers fixes (`1.5x -> 0.5x -> 1.5x`) provoquant des transitions de vitesse brusques (`Δ = 1.0x`), sans variantes progressives (`ramp_slow_in`, `ramp_fast_out`) ni inversion exacte de durée source.
  5. **Rythme et bibliothèque audio limités** : rythme uniquement fixe (`durationScale`) sans montée progressive ni alternance dynamique, et seulement 3 musiques WAV couvrant peu de genres (aucun thème romantique, trap/sport nerveux, festif, lo-fi, indie pop, trailer ou jazz/funk).

---

## 3. Corrections de fiabilité réalisées (Lot 1 — commit `e5ae4c5`)

1. **Nettoyage des prises vidéo incomplètes (`GuidedCameraSessionController.kt`)** :
   - Suppression systématique de `outputFile` lorsque `VideoRecordEvent.Finalize` signale `hasError()` ou produit un fichier absent / de taille nulle (`length() <= 0L`), avec bascule vers `RecordingSessionState.Error` et callback `onError`. **Statut : Implémentée et testée (compilation Android + tests unitaires caméra)**.
2. **Protection contre les exports concurrents et nettoyage temporaire (`FilmRenderEngine.kt`)** :
   - Ajout d'un verrou atomique `AtomicBoolean` (`renderInFlight`) sur `startRender()` et d'un nettoyage `cleanupStaleTempArtifacts(exportsDir)` supprimant `*.mp4.tmp` et `transitions_*` avant encodage tout en préservant les `.mp4` finalisés. **Statut : Implémentée et testée (JVM)**.
3. **Limiteur doux anti-saturation PCM (`EqualPowerFadeMath.kt`, `CrossfadeGainAudioProcessor.kt`)** :
   - Ajout d'une compression douce `tanh` au-dessus du seuil `0.82` pleine échelle (`SOFT_LIMIT_THRESHOLD = 0.82f`, `MAX_MASTER_GAIN = 1.5f`) évitant tout repliement ou écrêtage carré brutal sans altérer les niveaux nominaux. **Statut : Implémentée et testée (`CrossfadeGainAudioProcessorTest`)**.

---

## 4. Capacités de montage et audio ajoutées ou améliorées (Lots 2A & 2B — commits `0d221e0`, `b3eff99`)

1. **Speed Ramp lissé par courbe cosinus (`SpeedCurveCalculator.kt`)** :
   - `SPEED_RAMP` (`1.6x -> 0.5x -> 1.6x` sur 5 à 9 paliers lissés), plus ajout de `RAMP_SLOW_IN` (`1.6x -> 0.5x`) et `RAMP_FAST_OUT` (`0.5x -> 1.7x`) avec sauts inter-paliers `< 0.5x` et segments `>= 120 ms`.
   - Calcul de durée source requise (`requiredSourceDurationMs`) par recherche binaire déterministe contre `integrateOutputDurationMs` (précision mesurée `<= 35 ms`).
   - Support JSON déclaratif via `scenes[].shots[].speedProfile` et `renderProfiles.*.shotSpeedProfiles`. **Statut : Implémentée et testée (JVM)**.
2. **Styles de rythme & synchronisation musicale (`RhythmStyle`, `BeatGridGenerator`, `TimelineGenerator`)** :
   - Ajout de `STEADY`, `PROGRESSIVE_BUILD` (durées décroissantes vers le climax `1.20x -> 0.62x`, respiration finale `1.0x`), `DYNAMIC_ALTERNATING` (alternance court `0.80x` / long `1.18x`) et `BEAT_LOCKED` (fenêtre d'aimantation `±340 ms` sur temps forts prioritairement, avec marquage `isCutOnStrongBeat`). **Statut : Implémentée et testée (JVM)**.
3. **Transition GPU `GLITCH` (`TransitionShaders.kt`, `TransitionQualifier.kt`)** :
   - Fragment shader bi-texture à bandes horizontales et séparation chromatique RGB modulée en cloche `sin(p * π)` (`colA` exact à `p = 0`, `colB` exact à `p = 1`, sans frame noire), avec fallback automatique `CUT` si réserve temporelle `< 180 ms`. **Statut : Implémentée (JVM + compilation `androidTest`), non testée sur appareil réel**.
4. **4 nouveaux effets visuels GPU en passe unique (`CinemaPostProcessGlEffect.kt`, `CinemaEffectsFactory.kt`)** :
   - Intégrés dans le **même shader OpenGL ES 2.0** (zéro passe GPU supplémentaire, gardes `> 0.005f`) : `LIGHT_LEAK` (`isHeavyGpu = false`), `CAMERA_SHAKE` (zoom de sécurité `+5 %` évitant tout bord noir, `isHeavyGpu = false`), `RGB_SPLIT` (`isHeavyGpu = true`, filtré en état thermique `SEVERE`) et `FLICKER` (`isHeavyGpu = false`).
   - Aperçu indicatif léger complété dans `LiveColorGradingPreviewOverlay`. **Statut : Implémentée et compilée (politique thermique testée JVM ; pixels GL testés dans `ExpandedTransitionsAndEffectsAndroidTest` mais non exécutés sur téléphone physique)**.
5. **Enrichissement audio & mixage sans saturation (`Media3CompositionFactory.kt`, `tools/generate_original_audio_assets.py`)** :
   - `7` nouvelles boucles musicales originales (8s) + `6` bruitages de transition discrets (0.40s–0.95s) normalisés à crête `<= 0.78`.
   - Planificateur pur Kotlin `OriginalAudioLanePlanner.planSfxCues` (espacement minimum `>= max(900 ms, dur + 150 ms)`) et matrice de gains `computeMixGains` garantissant `source * sqrt(2) + music + sfx <= 0.95f / 0.98f` dans Media3. **Statut : Implémentée et testée (JVM sur le mixage/planning ; encodage WAV Media3 non exécuté sur téléphone physique)**.

---

## 5. Modèles réutilisés, enrichis ou ajoutés (Lot 3 — commit `3a8fe9d`)

- **8 modèles existants enrichis (sans rupture de compatibilité ni de `shotId`)** :
  - `gym_motivation_001` (`hype_trap_01`, `beat_locked`, `zoom_blur`, `ramp_fast_out`, `sfx_bass_drop.wav`)
  - `birthday_memories_001` (`festive_celebration_01`, `beat_locked`, `sfx_cheer.wav`)
  - `day_in_my_life_001` (`lofi_chill_01`, `light_leak` subtil)
  - `weekend_escape_001` (`indie_pop_01`, `dynamic_alternating`, `light_leak` subtil)
  - `food_commercial_001` (`jazz_funk_01`)
  - `city_discovery_001` (profil Social `dynamic_alternating`, `jazz_funk_01`, `sfx_whoosh.wav`)
  - `product_showcase_001` (profil Social + `sfx_whoosh.wav`)
  - `packs/film_noir_001` (`film_grain`, `vignette`, `flicker`, `sfx_projector.wav`)
- **5 nouveaux modèles guidés ajoutés (`schemaVersion: 3`, `isPremium: false`, 5–6 plans chacun)** :
  1. `velocity_flow_001` (`sports`) : variation `ramp_slow_in` → `speed_ramp` → `ramp_fast_out` + `beat_locked` + `zoom_blur`.
  2. `glitch_hype_001` (`cinematic`) : esthétique nocturne néon + `glitch` + `rgb_split` + `camera_shake` + `dynamic_alternating`.
  3. `vintage_vlog_001` (`lifestyle`) : vlog analogique `vintage_film` / `sepia` + `film_grain` + `flicker` + `light_leak` + `sfx_projector.wav`.
  4. `couple_memories_001` (`memories`) : récit tendre `piano_romantic_01` + `glow_halation` + `light_leak` + ralentis progressifs.
  5. `cinematic_trailer_001` (`cinematic`) : bande-annonce `progressive_build` + `trailer_orchestral_01` + `sfx_impact.wav`.
- **Total catalogue** : **`18` modèles** (`16` embarqués dans `index.json` + `2` packs).

---

## 6. Classification des 20 concepts étudiés

| # | Concept étudié | Classification | Détail technique dans Short Film Maker |
|---|---|---|---|
| 1 | Going Hard / Hype Edit | Couvert par enrichissement | `gym_motivation_001` enrichi (`hype_trap_01`, `beat_locked`, `zoom_blur`, `sfx_bass_drop`) |
| 2 | Velocity / Smooth Slow Motion | Ajouté (nouveau modèle + moteur) | Nouveau modèle `velocity_flow_001` + courbes cosinus `SpeedCurveCalculator` |
| 3 | Quick Cut Flow | Couvert par enrichissement | `city_discovery_001` Social & `RhythmStyle.DYNAMIC_ALTERNATING` + `BEAT_LOCKED` |
| 4 | Photo Collage Beat Sync | **Reporté** | Hors périmètre (import photo & composition multicouche exclus) |
| 5 | Glitch / Digital Hype | Ajouté (nouveau modèle + transition) | `glitch_hype_001` + transition `GLITCH` + effet `RGB_SPLIT` |
| 6 | Cinematic Montage | Déjà couvert | `travel_cinematic_001` & `alpine_roadtrip_001` |
| 7 | Day in My Life | Couvert par enrichissement | `day_in_my_life_001` enrichi avec `lofi_chill_01` & `light_leak` |
| 8 | Sharing Moments / Life Lately | Couvert par enrichissement | Couvert par `day_in_my_life_001` + `coffee_moments_001` + `vintage_vlog_001` (sans doublon) |
| 9 | Holiday Vibes Vlog | Couvert par enrichissement | `weekend_escape_001` enrichi (`indie_pop_01`, `dynamic_alternating`, `light_leak`) |
| 10 | Travel Reel | Déjà couvert | `travel_cinematic_001` (profil Social) & `city_discovery_001` |
| 11 | Photo Dump / What Makes You Happy | **Reporté** | Hors périmètre (importation générale de photographies exclue) |
| 12 | Viewfinder Story | Déjà couvert partiellement | Tournage guidé HUD + LUT/grain/`film_noir_001` (sans faux viseur multicouche) |
| 13 | Vintage Film Style Vlog | Ajouté (nouveau modèle + effets) | Nouveau modèle `vintage_vlog_001` + `film_grain` + `flicker` + `light_leak` |
| 14 | AI Photo-to-Video / 3D Zoom | **Reporté** | Hors périmètre (IA générative / depth map / parallaxe 2.5D exclus) |
| 15 | Birthday Celebration | Couvert par enrichissement | `birthday_memories_001` enrichi (`festive_celebration_01`, `sfx_cheer`) |
| 16 | Couple Memories / Our Love | Ajouté (nouveau modèle) | Nouveau modèle `couple_memories_001` (`piano_romantic_01`, `glow_halation`) |
| 17 | Before / After Glow Up | **Reporté** | Hors périmètre (masquage avancé / split-screen exclus) |
| 18 | Recipe / Food Process | Couvert par enrichissement | `food_commercial_001` enrichi (`jazz_funk_01`) |
| 19 | Product Spotlight / Product Ad | Couvert par enrichissement | `product_showcase_001` enrichi (`sfx_whoosh`) |
| 20 | Stunning Trailer / Short Film Teaser | Ajouté (nouveau modèle + rythme) | Nouveau modèle `cinematic_trailer_001` + `RhythmStyle.PROGRESSIVE_BUILD` + `trailer_orchestral_01` |

---

## 7. Ressources audio réellement disponibles et licences

Inventaire complet documenté dans [audio_licenses_and_provenance.md](file:///c:/Users/acer/claude/ShortFilm/docs/audio_licenses_and_provenance.md) :
- **10 musiques WAV embarquées (`app/src/main/assets/audio/`)** : `travel_ambient_01.wav` (78 BPM), `coffee_acoustic_01.wav` (92 BPM), `commercial_pulse_01.wav` (118 BPM), `piano_romantic_01.wav` (72 BPM), `lofi_chill_01.wav` (84 BPM), `hype_trap_01.wav` (140 BPM), `indie_pop_01.wav` (110 BPM), `festive_celebration_01.wav` (124 BPM), `trailer_orchestral_01.wav` (96 BPM), `jazz_funk_01.wav` (106 BPM).
- **6 bruitages WAV embarqués (`app/src/main/assets/audio/sfx/`)** : `sfx_whoosh.wav`, `sfx_impact.wav`, `sfx_bass_drop.wav`, `sfx_shutter.wav`, `sfx_projector.wav`, `sfx_cheer.wav`.
- **Origine** : 100 % synthèse algorithmique originale générée par [generate_original_audio_assets.py](file:///c:/Users/acer/claude/ShortFilm/tools/generate_original_audio_assets.py) — aucune ressource extraite d'applications tierces.

---

## 8. Transitions, filtres, effets et profils de vitesse réellement implémentés

| Catégorie | Éléments actifs | Statut |
|---|---|---|
| **Transitions (11)** | `cut`, `cross_dissolve`, `whip_pan`, `match_cut`, `fade_black`, `fade_white`, `slide_left`, `slide_right`, `zoom_blur`, `luma_wipe`, **`glitch`** | 11/11 qualifiées matériellement sur Xiaomi 13 Ultra (`ExpandedTransitionsAndEffectsAndroidTest` `OK (2 tests)` en `41,004 s`, et `VisualTransitionQualificationAndroidTest` `OK (1 test)` en `26,283 s`) |
| **LUT 3D (8)** | `warm_cinema`, `teal_orange`, `vintage_film`, `natural_landscape`, `moody_dark`, `clean_commercial`, `black_and_white`, `sepia` | Implémentées et testées (génération cube 17³ JVM ; aperçu UI indicatif clairement signalé) |
| **Effets GPU passe unique (7)** | `film_grain`, `vignette`, `glow_halation`, **`light_leak`**, **`camera_shake`**, **`rgb_split`**, **`flicker`** | 7/7 qualifiés matériellement sur Xiaomi 13 Ultra (`ExpandedTransitionsAndEffectsAndroidTest` `OK (2 tests)` en `41,004 s`) après 2 correctifs GLSL découverts sur appareil réel dans `CinemaPostProcessGlEffect.kt` (`6267304`) : anti-crénelage temporel 24 fps du `FILM_GRAIN` via `floor(uTimeSec * 24.0 + 0.5)` et ancrage coin supérieur droit du `LIGHT_LEAK` (`leakCenter.y = 0.84`) |
| **Courbes de vitesse (5)** | `normal`, `slow_mo` (0.5x), `speed_ramp` (cosinus multi-paliers), **`ramp_slow_in`**, **`ramp_fast_out`** | Implémentées et testées JVM (`SpeedCurveCalculatorTest`) + câblage Media3 `SpeedChangeEffect` / `SpeedChangingAudioProcessor` |
| **Rythmes (4)** | `steady`, **`progressive_build`**, **`dynamic_alternating`**, **`beat_locked`** | Implémentées et testées JVM (`BeatGridAndSyncTest`, `TimelineGeneratorTest`) |

---

## 9. Modifications du schéma JSON et migrations

- **Version courante conservée à `schemaVersion = 3`** (`TemplateSchemaMigrator.CURRENT_SCHEMA_VERSION = 3`, aucune incrémentation artificielle de schéma et **aucune migration Room requise**).
- Nouveaux champs strictement **optionnels avec valeurs par défaut** :
  - `renderProfiles.*` : `rhythmStyle = "steady"`, `transitionSfxAssetPath = null`, `sfxVolume = 0.35f`, `shotSpeedProfiles = {}`.
  - `scenes[].shots[]` : `speedProfile = null` (fusionné dans `RenderProfileSpec.shotSpeedProfiles` à l'importation et stocké dans `renderProfilesJson`).
- Migration historique préservée : `v1`/`v2` sans `transitionOut` → `"cut"` ; `v3` sans `transitionOut` → `null` (héritage de `defaultTransition`).
- Référence complète mise à jour dans [template_json_reference.md](file:///c:/Users/acer/claude/ShortFilm/docs/template_json_reference.md).

---

## 10. Tests exécutés et vérifiés

### Tests unitaires JVM
- **Passe complète CI locale (à `3a8fe9d`)** : `.\gradlew.bat clean test lintDebug assembleDebug assembleRelease :app:assembleDebugAndroidTest`
  - Résultat : **`BUILD SUCCESSFUL` (`24m 56s`, code de sortie `0`)** — **`174`** cas de test uniques (**`299`** exécutions totales, **`41`** suites, **`73`** fichiers XML), **`0`** échec, **`0`** erreur, **`0`** test ignoré.
  - Suites clés couvertes : `TemplateParserTest`, `TemplateValidatorTest`, `BundledTemplatesCatalogTest`, `EndToEndCatalogQualificationTest` (`18` modèles), `SpeedCurveCalculatorTest`, `BeatGridAndSyncTest`, `ExpandedTransitionQualifierTest`, `TimelineGeneratorTest`, `CrossfadeGainAudioProcessorTest`, `TransitionShadersTest`, `OriginalAudioLanePlannerTest`, `ThermalRenderPolicyAndCancellationTest`, `VideoAssetValidatorTest` (`28` assets), `EditorLutAndEffectsResolutionTest`.
- **Vérification incrémentale post-correctif GLSL (`6267304`)** : `.\gradlew.bat :engine:effects:testDebugUnitTest :app:testDebugUnitTest :app:lintDebug :app:assembleRelease`
  - Résultat : **`BUILD SUCCESSFUL in 11m 38s`** (`GRADLE_EXIT_CODE=0`) — `:engine:effects` + `:app` : **`6`** fichiers XML, **`21`** tests, **`0`** échec, **`0`** erreur, **`0`** ignoré.

### Tests instrumentés Android (`androidTest` sur Xiaomi 13 Ultra — `2304FPN6DG`, Android 14, ADB sans fil `100.85.1.139:42519`)
- Compilation : `:app:assembleDebugAndroidTest` **PASSÉE** (`3 119 287` octets, incluant le correctif GLSL `6267304`).
- Exécution matérielle via `am instrument -w -e class ...` : **9 suites exécutées, `21/21` tests PASS, `0` échec, `0` ignoré** (`278,45 s` cumulés JUnit / `294,02 s` mur soit `~4 min 54 s`) :
  1. `BundledVideoAssetsValidationAndroidTest` : **`OK (1 test)`** — `3,816 s` (mur `5,25 s`)
  2. `ExpandedTransitionsAndEffectsAndroidTest` : **`OK (2 tests)`** — `41,004 s` (mur `42,41 s`) *(après `6267304`)*
  3. `VisualTransitionQualificationAndroidTest` : **`OK (1 test)`** — `26,283 s` (mur `27,64 s`)
  4. `AudioTransitionContinuityAndroidTest` : **`OK (3 tests)`** — `41,793 s` (mur `42,82 s`)
  5. `VideoFrameSamplerRealMp4AndroidTest` : **`OK (3 tests)`** — `36,355 s` (mur `37,55 s`)
  6. `RealRenderPipelineQualificationAndroidTest` : **`OK (2 tests)`** — `54,135 s` (mur `55,23 s`)
  7. `FullExportLifecycleIntegrationAndroidTest` : **`OK (4 tests)`** — `61,062 s` (mur `62,12 s`)
  8. `GuidedCameraHudStabilityAndroidTest` : **`OK (3 tests)`** — `3,915 s` (mur `7,81 s`) *(après autorisation HyperOS « Afficher les fenêtres pop-up en arrière-plan » pour `Short Film Maker`)*
  9. `MovementVideoGuideAndAssetValidatorAndroidTest` : **`OK (2 tests)`** — `10,085 s` (mur `13,19 s`)
- Note : `Camera60FpsHardwareQualificationAndroidTest` n'a **pas été réexécuté** lors de cette passe (nécessite une session de capture caméra en direct avec conditions de trépied/éclairage dédiées ; déjà qualifié précédemment à `9fd31d2`).

---

## 11. Résultats de compilation et de CI locale

- **Android Lint** : `:app:lintDebug` vert après le correctif GLSL `6267304` ; passe complète multi-modules (`lintDebug` à `3a8fe9d`) : **`15` modules, `0` erreur, `40` avertissements**.
- **APK Debug (`assembleDebug`)** : `app-debug.apk` — **`171 161 909` octets** (post-`6267304`).
- **APK Release R8 (`assembleRelease`)** : `app-release-unsigned.apk` — **`98 443 172` octets** (`mapping.txt` : **`87 778 522` octets**, R8 + `shrinkResources` verts après `6267304`).
- **APK AndroidTest (`:app:assembleDebugAndroidTest`)** : `app-debug-androidTest.apk` — **`3 119 287` octets** (post-`6267304`).

---

## 12. Performances et limites mesurées

- **Temps de build complet CI locale (`clean test lintDebug assembleDebug assembleRelease :app:assembleDebugAndroidTest`)** : **`24 min 56 s`** sur poste de développement Windows (JDK 21 Android Studio JBR).
- **Budget taille des assets audio** : `10` pistes musicales WAV (`~220 Ko` à `~353 Ko` l'unité) + `6` SFX WAV (`~18 Ko` à `~42 Ko`) ajoutent `~2,4 Mo` au paquet total, absorbés facilement grâce à la synthèse compacte 22,05 kHz mono et au shrink R8 (`98,4 Mo` Release vs `95,6 Mo` avant enrichissement audio et 5 modèles).
- **Mesures d'exécution vidéo/mémoire sur Xiaomi 13 Ultra (`2304FPN6DG`, Android 14)** : **`9` suites / `21` tests validés en `278,45 s` JUnit (`294,02 s` mur, soit `~4 min 54 s`)**, exports MP4 multi-transitions/multi-effets enchaînés sans OOM ni fuite (`FullExportLifecycleIntegrationAndroidTest` : `4` tests en `61,062 s` ; `RealRenderPipelineQualificationAndroidTest` : `2` tests en `54,135 s` ; `ExpandedTransitionsAndEffectsAndroidTest` : `2` tests en `41,004 s` ; `AudioTransitionContinuityAndroidTest` : `3` tests en `41,793 s` ; `VideoFrameSamplerRealMp4AndroidTest` : `3` tests en `36,355 s`).

---

## 13. Limitations restantes

1. **Actifs vidéo photoréalistes** :
   - Les **10 vidéos 1:1 de démonstration des mouvements** (`app/src/main/assets/guides/movements/{id}.mp4`) restent `à générer` via générateur vidéo externe ([video_asset_generation_prompts.md](file:///c:/Users/acer/claude/ShortFilm/docs/video_asset_generation_prompts.md)) ; l'application utilise proprement le fallback vectoriel `CameraMovementGuideCanvas`.
   - Les **18 vidéos 16:9 d'aperçus de modèles** (`app/src/main/assets/previews/*_preview.mp4`) sont des placeholders synthétiques techniques (`320×180` H.264), avec vignettes PNG distinctives pour les 5 nouveaux modèles, en attente de médias photoréalistes définitifs.
2. **Aperçu temps réel Compose vs Export GLSL** :
   - Dans l'éditeur, `LiveColorGradingPreviewOverlay` reste un aperçu léger indicatif ; la LUT 3D exacte (`.cube`) et les 7 effets GPU passe unique sont appliqués pendant l'encodage MP4 `Media3 Transformer`.
3. **Variation continue du Speed Ramp** :
   - Media3 `SpeedChangeEffect` / `SpeedChangingAudioProcessor` s'appuie sur des paliers discrets dans `SpeedProvider`. Le passage à 5–9 paliers cosinus supprime les ruptures brutales à `Δ = 1.0x`, sans être une interpolation continue image-par-image au sens flux optique.
4. **Test caméra 60 fps en conditions réelles** :
   - `9/9` suites de rendu, transitions, effets GLSL, audio, validation de catalogue et UI (`21/21` tests) sont désormais validées sur Xiaomi 13 Ultra (`2304FPN6DG`, Android 14). Seule la suite `Camera60FpsHardwareQualificationAndroidTest` (qui requiert une prise vidéo caméra en direct avec conditions de cadrage dédiées) n'a pas été réexécutée lors de cette passe (inchangée depuis la qualification `9fd31d2`).

---

## 14. Fonctionnalités volontairement reportées (périmètre préservé)

Conformément aux limites du périmètre produit :
- Importation de photographies, **Photo Dump** et **Photo Collage Beat Sync**.
- Composition multicouche, **Split Screen**, **Before/After avec masques** et **PIP généralisé**.
- Traitements IA vidéo externes (séparation de sujet, **Depth Map / Parallaxe 2.5D**, génération vidéo IA / cloud).
- Effets cosmétiques superflus à faible ROI (VHS complet, scanlines, rayures aléatoires, motion blur multipasse).

---

## 15. Commits réalisés sur `fix/final-media-qualification`

1. **`e5ae4c5`** — `fix(reliability): guard concurrent exports, clean partial takes/temp files, and protect audio headroom` *(Lot 1)*
2. **`0d221e0`** — `feat(editing-engine): add eased speed ramps, rhythm styles, glitch transition, and single-pass GPU effects` *(Lot 2A)*
3. **`b3eff99`** — `feat(audio): add 7 original music tracks, 6 subtle transition SFX, headroom mixing, and license docs` *(Lot 2B)*
4. **`3a8fe9d`** — `feat(catalog): enrich existing templates and add 5 guided video scenarios with full catalog validation` *(Lot 3)*
5. **`c1a3e81`** — `docs(enrichment): add comprehensive implementation, catalog, and validation report` *(Lot 4)*
6. **`6267304`** — `fix(effects-gl): prevent 24fps film grain temporal aliasing and anchor light leak top-right`
7. **`1e17be7`** — `docs(qualification): record Xiaomi 13 Ultra hardware test results and GLSL fixes`
8. **`6efa30f`** — `feat(import): allow importing gallery videos per shot with real offline quality analysis` *(Phase 1)*
9. **`f4d56e0`** — `feat(editor): add real GPU ExoPlayer preview, 540p draft preview, and editable opening/closing titles` *(Phase 2)*
10. **`7ecd721`** — `feat(onboarding): add 3-step persisted onboarding, privacy card, and resilient camera permission settings flow` *(Phase 3)*
11. **`53a35dc`** — `perf(release): switch ML Kit face detection to unbundled Play Services, enable AAB splits, and configure release signing` *(Phase 4)*
12. **`d7acfcc`** — `feat(media): add FFmpeg ingestion pipeline, stereo M4A music masters, and 28 photorealistic video assets` *(Phase 5)*
13. **Commit 13 (courant)** — `chore(quality): externalize FR/EN UI strings, clear code lint warnings, upgrade CI, and record final qualification` *(Phase 6)*

---

## 16. Synthèse des Phases 1 à 6 (`1.0.0-rc1`)

Les six phases du plan d'implémentation sans simulation (`zero-mock`) ont été réalisées et vérifiées sur le dépôt et sur matériel Xiaomi 13 Ultra (`0xSZA10SECKILL`) :

- **Phase 1 (`6efa30f`)** : import de rushs vidéo depuis la galerie pour chaque plan et analyse qualité hors ligne réelle (`SourceAnalyzer.evaluateTakeQuality`).
- **Phase 2 (`f4d56e0`)** : aperçu temps réel GPU dans l'éditeur via `ExoPlayer.setVideoEffects`, génération à la demande d'un brouillon `540p` MP4, et titres d'ouverture/clôture éditables.
- **Phase 3 (`7ecd721`)** : onboarding persisté en 3 étapes, carte de confidentialité locale-first et gestion résiliente des permissions caméra (`ON_RESUME` + raccourci Paramètres).
- **Phase 4 (`53a35dc`)** : passage à ML Kit Face Detection dégroupé (Google Play Services) avec repli défensif (`Level3SubjectDetector.kt`, `MlKitSubjectFramingDetector.kt`), filtres ABI `arm64-v8a` / `armeabi-v7a`, découpage AAB et signature release configurable.
- **Phase 5 (`d7acfcc`)** : pipeline FFmpeg réel (`tools/ingest_media_assets.py`), `10` pistes audio stéréo 44,1 kHz AAC `.m4a` (`4,28 MiB`, `-14 LUFS`, `tools/generate_music_masters.py`), validation multi-codec (`AudioAssetValidator`), et `28` vidéos H.264 photoréalistes (`10` guides `512×512` = `4,52 MiB` + `18` aperçus `960×540` = `15,78 MiB`, total `20,30 MiB <= 25 MiB`, avec `18` vignettes PNG, `tools/render_photoreal_assets.py`).
- **Phase 6 (`chore(quality)`)** :
  - Externalisation i18n FR/EN (`values/strings.xml` + `values-en/strings.xml`) : `297` clés paritaires réparties sur `8` modules (`app`, `feature:home`, `feature:settings`, `feature:export`, `feature:templates`, `feature:project`, `feature:guided-camera`, `feature:editor`).
  - Politique `lint.xml` racine branchée sur les sous-projets Android et correction des avertissements de code : `lintDebug` à `0` erreur et `0` avertissement sur `15` rapports XML.
  - Tests unitaires JVM : `46` XMLs / `191` tests / `0` échec / `0` erreur / `0` ignoré.
  - CI `.github/workflows/android-ci.yml` enrichie (`bundleRelease`, seuils APK `<= 65 MiB` et AAB `<= 55 MiB`, job `instrumented-emulator-tests` API 34).
  - Artefacts Release R8 (`assembleRelease` + `bundleRelease`) vérifiés : `app-release-unsigned.apk` = `67 605 507` octets (`64,47 MiB`), `app-release.aab` = `57 302 545` octets (`54,65 MiB`), `face_detector` natif absent (`[]`) pour `arm64-v8a` et `armeabi-v7a`.
  - Qualification matérielle Xiaomi 13 Ultra (`0xSZA10SECKILL`) : `7` suites headless / `13` tests / `0` échec (`BundledVideoAssetsValidationAndroidTest`, `OnboardingPersistenceAndroidTest`, `GalleryVideoImportIntegrationAndroidTest`, `EditorPreviewAndTitlesQualificationAndroidTest`, `AudioTransitionContinuityAndroidTest`, `ExpandedTransitionsAndEffectsAndroidTest`, `FullExportLifecycleIntegrationAndroidTest`).
