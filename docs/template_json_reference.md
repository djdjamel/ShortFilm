# Référence complète du système JSON des modèles — Short Film Maker

Ce document décrit en détail la structure, les champs, les contraintes de validation et le comportement réel dans le moteur des fichiers JSON utilisés pour configurer les modèles de tournage et les packs de modèles dans **Short Film Maker**.

> **Politique produit 100 % gratuit** : Tous les champs `isPremium` présents dans les catalogues et modèles sont fixés à `false` (aucun paywall, aucun Billing). Ce champ est conservé uniquement pour compatibilité ascendante de schéma.

---

## 1. Vue d'ensemble des fichiers JSON

L'application lit trois types de fichiers JSON dans `app/src/main/assets/` (et dans les archives ZIP de packs distants installés atomiquement) :

1. **Index principal embarqué** : `app/src/main/assets/templates/index.json`
2. **Catalogue des packs** : `app/src/main/assets/packs/packs_catalog.json`
3. **Définitions individuelles de modèles** : `app/src/main/assets/templates/{id}.json` et `app/src/main/assets/packs/{id}.json`

---

## 2. Index principal : `templates/index.json`

Gouverné par `TemplateIndexJsonDto` et validé par `TemplateParser.parseIndex`.

| Champ | Type | Obligatoire / Défaut | Limites / Règles | Effet réel |
|---|---|---|---|---|
| `version` | `Int` | `1` par défaut (actuel `2`) | Entier positif | Métadonnée de révision de l'index |
| `templateFiles` | `List<String>` | Obligatoire (non vide) | Chemins relatifs vers les `.json` d'assets | Liste des modèles embarqués chargés au démarrage |
| `musicTracks` | `List<MusicTrackJsonDto>` | `[]` | Identifiants `id` uniques | Liste des pistes audio locales indexées en base Room |

### Objet `musicTracks[]` (`MusicTrackJsonDto`)

| Champ | Type | Défaut / Validation | Effet réel |
|---|---|---|---|
| `id` | `String` | Non vide, unique | Clé référencée par `renderProfiles.*.musicTrackId` pour résoudre le BPM |
| `title` | `String` | Non vide | Affiché dans l'éditeur et la fiche modèle |
| `mood` | `String` | — | Description d'ambiance affichée dans le sélecteur |
| `bpm` | `Int` | `0..260` | Si `> 0`, génère la grille rythmique `BeatGridGenerator` pour recaler les coupes ; sinon fallback par détection d'onsets (`AudioBeatDetector`) |
| `durationMs` | `Long` | `1000..600000` | Durée de référence de la piste |
| `assetPath` | `String` | Non vide | Chemin relatif dans `assets/` (ex. `audio/travel_ambient_01.wav`) |
| `isPremium` | `Boolean` | `false` | Compatibilité descendante (aucune restriction active) |

---

## 3. Catalogue des packs : `packs/packs_catalog.json`

Gouverné par `TemplatePackCatalogDto` / `TemplatePackEntryDto` et `WorkManagerTemplatePackManager`.

| Champ | Type | Défaut | Rôle & Distinction Embarqué vs Distant |
|---|---|---|---|
| `id` | `String` | Obligatoire | Identifiant unique du pack (ex. `pack_alpine_roadtrip`) |
| `title` | `String` | Obligatoire | Titre affiché dans l'onglet Modèles |
| `description` | `String` | Obligatoire | Résumé narratif du pack |
| `version` | `Int` | `1` | Permet de déclencher une réinstallation si incrémenté |
| `isPremium` | `Boolean` | `false` | Doit rester à `false` (application 100 % gratuite) |
| `accentHex` | `String` | `#F5B841` | Couleur d'accentuation UI du pack |
| `sourceType` | `String` | `"bundled_asset"` | `"bundled_asset"` = JSON déjà présent dans `assets/` ; `"remote_https"` = archive ZIP téléchargée par WorkManager |
| `downloadUrl` | `String?` | `null` | Obligatoire pour `remote_https` ; **HTTPS strict obligatoire** (HTTP refusé par `PackArchiveInstaller.validateHttpsUrl`) |
| `expectedSizeBytes` | `Long?` | `null` | Taille attendue de l'archive ZIP distante (vérifiée avant extraction) |
| `sha256` | `String?` | `null` | Empreinte SHA-256 hexadécimale vérifiée avant décompression |
| `schemaVersion` | `Int` | `2` | Version cible attendue des modèles du pack (migrée jusqu'à `3`) |
| `templateFiles` | `List<String>` | `[]` | Pour `bundled_asset` : chemins JSON dans `assets/` à valider/installer |
| `templateIds` | `List<String>` | `[]` | Identifiants des modèles fournis par ce pack |

> [!NOTE]
> Les archives ZIP distantes sont extraites par `SafePackArchiveExtractor` avec blocage Zip-Slip (`..` / liens symboliques), limite de taille décompressée, validation `TemplateParser.parseAndValidate` avant swap atomique, et rollback complet si le JSON est invalide.

---

## 4. Définition d'un modèle : structure racine (`TemplateJsonDto`)

| Propriété | Type | Défaut / Obligatoire | Valeurs valides / Limites | Effet réel dans l'app | Modifiable sans Kotlin ? |
|---|---|---|---|---|---|
| `schemaVersion` | `Int` | `1` (actuel `3`) | `1..3` (rejeté sinon par `TemplateSchemaMigrator`) | Migre `v1`/`v2` → `v3` | Oui (`1..3`) |
| `id` | `String` | Obligatoire, non vide | Identifiant unique | Clé primaire Room + nommage des projets | Oui |
| `name` | `String` | Obligatoire, non vide | Texte libre | Titre affiché partout | Oui |
| `tagline` | `String` | Obligatoire | Phrase courte | Sous-titre catalogue | Oui |
| `description` | `String` | Obligatoire | Paragraphe descriptif | Fiche détaillée | Oui |
| `category` | `String` | Obligatoire | `travel`, `lifestyle`, `memories`, `commercial`, `sports`, `cinematic` | Filtrage catalogue + sous-titre du titre d'ouverture | Enum fixe côté Kotlin |
| `difficulty` | `String` | `"beginner"` | `beginner`, `intermediate`, `pro` | Badge de difficulté | Enum fixe côté Kotlin |
| `shootingConditions` | `List<String>` | `[]` | Liste libre | Conseils affichés en fiche modèle | Oui |
| `defaultAspectRatio` | `String` | `"9:16"` | `"9:16"`, `"16:9"`, `"1:1"` (doit figurer dans `supportedAspectRatios`) | Ratio sélectionné par défaut | Oui parmi les 3 |
| `supportedAspectRatios` | `List<String>` | `["9:16", "16:9"]` | Non vide, valeurs dans `{"9:16","16:9","1:1"}` | Choix autorisés au projet | Oui |
| `defaultRenderProfile` | `String` | `"cinematic"` | `"cinematic"`, `"social"` (clé présente dans `renderProfiles`) | Profil sélectionné par défaut | Oui |
| `isPremium` | `Boolean` | `false` | `false` attendu | Sans effet de blocage (100 % gratuit) | Oui |
| `accentHex` | `String` | `"#E8A838"` | Regex strict `^#[0-9A-Fa-f]{6}$` | Couleur d'accent HUD caméra & carte modèle | Oui |
| `thumbnailUri` | `String?` | `null` | Chemin relatif sûr (pas de `..` ni `.`), non vide si fourni | Miniature statique catalogue | Oui |
| `previewVideoUri` | `String?` | `null` | Chemin relatif sûr (pas de `..` ni `.`), non vide si fourni | Vidéo 16:9 lue par `TemplateVideoPreviewPlayer` | Oui |
| `renderProfiles` | `Map<String, RenderProfileJsonDto>` | Obligatoire | Clés `"cinematic"` et/ou `"social"` | Pilote style, musique, LUT, transitions par défaut | Oui |
| `scenes` | `List<SceneJsonDto>` | Obligatoire (≥ 1) | Au moins 1 scène contenant ≥ 1 plan | Structuration narrative et liste des plans | Oui |

---

## 5. Profils de rendu : `renderProfiles.<cinematic|social>` (`RenderProfileJsonDto`)

| Propriété | Type | Défaut / Limites | Effet réel dans le moteur |
|---|---|---|---|
| `durationScale` | `Float` | Défaut `1.0`, `0.25..2.5` (`isFinite`) | Multiplie `shots[].targetDurationMs` (plancher `800 ms`) pour calculer la durée de découpe par plan |
| `targetDurationSec` | `Int` | `3..300` | **Durée indicative affichée** et horizon d'estimation de stockage / grille BPM — **ne garantit pas une durée exportée exacte à la seconde près**, car la durée réelle dépend de la longueur des prises, des ralentis, du recalage BPM et des chevauchements de transitions |
| `colorGrading` | `String` | `warm_cinema`, `teal_orange`, `vintage_film`, `natural_landscape`, `moody_dark`, `clean_commercial`, `black_and_white`, `sepia` | Génère la LUT 3D cubique `17×17×17` appliquée à la vidéo et aux ponts |
| `lutIntensity` *(v3)* | `Float` | Défaut `1.0`, `0.0..1.0` | Intensité par défaut de la LUT (`0` = neutre, `1` = plein effet), surclassable en Creator Mode |
| `defaultTransition` | `String` | `cut`, `cross_dissolve`, `whip_pan`, `match_cut`, `fade_black`, `fade_white`, `slide_left`, `slide_right`, `zoom_blur`, `luma_wipe`, `glitch` | **Connecté réellement** via `TemplateShot.effectiveTransitionOut(spec)` : tout plan dont `transitionOut` est omis (`null`) hérite automatiquement de cette transition selon le profil actif (`cinematic` vs `social`) |
| `transitionDurationMs` *(v3)* | `Long?` | `null` (ou `200..700`) | Durée par défaut (en ms) des transitions pontées du profil si non surchargée par l'utilisateur |
| `rhythmStyle` *(opt.)* | `String` | `"steady"` (`steady`, `progressive_build`, `dynamic_alternating`, `beat_locked`) | Pilote le rythme automatique des durées et l'aimantation musicale (`TimelineGenerator` / `BeatGridGenerator`) |
| `shotSpeedProfiles` *(opt.)* | `Map<String, String>` | `{}` | Associe un profil de vitesse (`normal`, `slow_mo`, `speed_ramp`, `ramp_slow_in`, `ramp_fast_out`) à un `shotId` donné pour ce profil |
| `visualEffects` *(v3)* | `List<VisualEffectJsonDto>` | `[]` | Effets GPU par défaut (`film_grain`, `vignette`, `glow_halation`, `light_leak`, `camera_shake`, `rgb_split`, `flicker`) avec `intensity` dans `0.0..1.0` |
| `transitionSfxAssetPath` *(opt.)* | `String?` | `null` (ou chemin relatif WAV sûr) | Bruitage discret de transition (`audio/sfx/sfx_*.wav`) calé sur les transitions et temps forts |
| `sfxVolume` *(opt.)* | `Float` | Défaut `0.35`, `0.0..1.0` | Gain relatif du bruitage avant normalisation de headroom dans `OriginalAudioLanePlanner` |
| `musicTrackId` | `String` | Non vide (réf. `index.musicTracks`) | Résout le BPM officiel de la piste |
| `musicTitle` | `String` | — | Libellé affiché |
| `musicMood` | `String` | — | Libellé d'ambiance |
| `musicAssetPath` | `String` | Chemin relatif WAV/AAC | Chargé par l'aperçu éditeur et mixé dans `Media3CompositionFactory` |
| `titleTypography` | `String` | Texte stylisé libre | **Connecté réellement** via `TitleTypographyPreset.fromName` dans `CinemaEffectsFactory.createOpeningTitleOverlayEffect` : sélectionne `CINEMA_SERIF` (Serif espacé + sous-titre or), `MODERN_BOLD` (Sans-Serif Black majuscule + sous-titre sarcelle), ou `EDITORIAL_CLEAN` |
| `supportedRatios` | `List<String>` | `["9:16", "16:9"]` | Ratios recommandés pour ce profil |

---

## 6. Scènes et Plans : `scenes[]` et `scenes[].shots[]`

### `SceneJsonDto`
- `id` (`String`, unique dans le modèle)
- `title` (`String`, titre de la scène affiché dans la timeline)
- `narrativeRole` (`String`, rôle narratif affiché dans la fiche de préparation)
- `shots` (`List<ShotJsonDto>`, non vide)

### `ShotJsonDto`

| Propriété | Type | Défaut / Limites | Effet réel |
|---|---|---|---|
| `id` | `String` | Unique dans tout le modèle | Identifiant du plan |
| `title` | `String` | — | Affiché dans la carte HUD caméra et la pilule timeline |
| `shotType` | `String` | `wide`, `medium`, `close_up`, `detail` | Guide la pondération d'analyse du meilleur sous-clip |
| `cameraMovement` | `String` | `static`, `pan_left`, `pan_right`, `tilt_up`, `tilt_down`, `tracking`, `push_in`, `pull_out`, `reveal`, `orbit` | Pilote la vidéo/animation guide (`guides/movements/{id}.mp4`), la télémétrie gyroscope, et l'axe de `whip_pan` |
| `framingGuide` | `String` | `rule_of_thirds`, `center_subject`, `horizon_level`, `close_detail`, `leading_lines` (`"rule_of_thirds"` par défaut) | Dessine les repères du viseur caméra et évalue l'alignement ML Kit |
| `instruction` | `String` | — | Consigne affichée pendant le tournage |
| `lightingOrSetupTip` | `String` | `""` | Conseil de préparation affiché avant tournage |
| `targetDurationMs` | `Long` | `500..30000` | Durée cible brute avant facteur `durationScale` |
| `minSourceDurationMs` | `Long` | `targetDurationMs..60000` | Seuil minimum conseillé pendant l'enregistrement guidé |
| `stabilizationRequired` | `Boolean` | `true` | Active la stabilisation CameraX matérielle quand disponible |
| `allowSlowMotion` | `Boolean` | `false` | Autorise le ralenti automatique (`SLOW_MO` en Cinematic / `SPEED_RAMP` en Social) si la source dépasse `3s` ou `48fps+` |
| `speedProfile` | `String?` | `null` (`normal`, `slow_mo`, `speed_ramp`, `ramp_slow_in`, `ramp_fast_out`) | Profil de vitesse par défaut du plan (priorité inférieure aux surcharges de `renderProfiles.*.shotSpeedProfiles` et Creator Mode) |
| `transitionOut` | `String?` | En `v3` : `null` (omis = hérite `renderProfile.defaultTransition`) ; en `v1`/`v2` : migré vers `"cut"` | En **`schemaVersion = 3`**, l'omission de `transitionOut` (`null`) hérite de `renderProfile.defaultTransition`. En **`schemaVersion = 1` ou `2`**, pour préserver exactement le comportement historique sans surprise, `TemplateSchemaMigrator` matérialise tout `transitionOut` omis en `"cut"`. Une valeur explicite (`"fade_black"`, `"whip_pan"`, `"slide_left"`, etc.) est toujours conservée quelle que soit la version. |
| `scoringWeights` | `ScoringWeightsJsonDto` | `{sharpness: 0.30, motion: 0.25, exposure: 0.25, framing: 0.20}` | Voir normalisation ci-dessous |

### Normalisation automatique de `scoringWeights`
Dans `TemplateValidator`, chaque composante doit être finie et comprise dans `0.0..10.0`, et leur somme doit appartenir à `0.1..10.0`.
Ensuite, `TemplateParser` **normalise systématiquement les poids** à la lecture :
```text
w_i_normalisé = w_i / (sharpness + motion + exposure + framing)
```
Ainsi `{0.6, 0.2, 0.1, 0.1}` et `{6.0, 2.0, 1.0, 1.0}` donnent exactement la même pondération dans `SourceAnalyzer`.

---

## 7. Exemples JSON concrets

### Exemple A — Profil Cinématique vs Social avec héritage de `defaultTransition`
```json
{
  "schemaVersion": 3,
  "id": "city_walk_demo",
  "name": "City Walk Demo",
  "tagline": "Balade urbaine en deux ambiances distinctes",
  "description": "Montre comment l'omission de transitionOut bascule automatiquement entre fondu enchaîné (Cinematic) et glissement/whip (Social).",
  "category": "travel",
  "difficulty": "beginner",
  "defaultAspectRatio": "9:16",
  "supportedAspectRatios": ["9:16", "16:9"],
  "defaultRenderProfile": "cinematic",
  "isPremium": false,
  "accentHex": "#38BDF8",
  "renderProfiles": {
    "cinematic": {
      "durationScale": 1.0,
      "targetDurationSec": 10,
      "colorGrading": "warm_cinema",
      "lutIntensity": 0.9,
      "defaultTransition": "cross_dissolve",
      "transitionDurationMs": 450,
      "visualEffects": [
        { "type": "vignette", "intensity": 0.4 }
      ],
      "musicTrackId": "travel_ambient_01",
      "musicTitle": "Horizon Drift",
      "musicMood": "Ambiant",
      "musicAssetPath": "audio/travel_ambient_01.wav",
      "titleTypography": "Serif Cinéma Espacé",
      "supportedRatios": ["16:9", "9:16"]
    },
    "social": {
      "durationScale": 0.7,
      "targetDurationSec": 7,
      "colorGrading": "teal_orange",
      "lutIntensity": 1.0,
      "defaultTransition": "slide_left",
      "transitionDurationMs": 320,
      "visualEffects": [
        { "type": "glow_halation", "intensity": 0.35 }
      ],
      "musicTrackId": "commercial_pulse_01",
      "musicTitle": "Kinetic Pulse",
      "musicMood": "Percutant",
      "musicAssetPath": "audio/commercial_pulse_01.wav",
      "titleTypography": "Sans-Serif Animé",
      "supportedRatios": ["9:16"]
    }
  },
  "scenes": [
    {
      "id": "sc_main",
      "title": "Séquence urbaine",
      "narrativeRole": "Contraste immédiat",
      "shots": [
        {
          "id": "s1",
          "title": "Ouverture rue",
          "shotType": "wide",
          "cameraMovement": "pan_right",
          "framingGuide": "leading_lines",
          "instruction": "Balayez lentement la façade.",
          "targetDurationMs": 3500,
          "minSourceDurationMs": 5500
        },
        {
          "id": "s2",
          "title": "Clôture crépuscule",
          "shotType": "wide",
          "cameraMovement": "tilt_up",
          "framingGuide": "horizon_level",
          "instruction": "Montez vers le ciel.",
          "targetDurationMs": 4000,
          "minSourceDurationMs": 6000,
          "transitionOut": "fade_black"
        }
      ]
    }
  ]
}
```
Dans cet exemple :
- Le plan `s1` omet `transitionOut` : en `cinematic`, la coupe devient `cross_dissolve` (`450 ms`) ; en `social`, elle devient automatiquement `slide_left` (`320 ms`).
- Le plan `s2` déclare explicitement `"transitionOut": "fade_black"` : ce choix explicite prime dans les deux profils.

### Exemple B — Profil Noir & Blanc argentique (`black_and_white` + `film_grain` + `vignette`)
```json
"cinematic": {
  "durationScale": 1.0,
  "targetDurationSec": 18,
  "colorGrading": "black_and_white",
  "lutIntensity": 1.0,
  "defaultTransition": "fade_black",
  "visualEffects": [
    { "type": "film_grain", "intensity": 0.45 },
    { "type": "vignette", "intensity": 0.65 }
  ],
  "musicTrackId": "travel_ambient_01",
  "musicTitle": "Horizon Drift",
  "musicMood": "Noir Classique",
  "musicAssetPath": "audio/travel_ambient_01.wav",
  "titleTypography": "Noir Classique",
  "supportedRatios": ["16:9", "9:16"]
}
```

### Exemple C — Modèle modifié sans recompiler Kotlin vs Extensions nécessitant du code Kotlin
- **Uniquement via JSON** : ajouter/réordonner des scènes ou plans, ajuster `targetDurationMs`, `minSourceDurationMs`, `durationScale`, `scoringWeights`, choisir parmi les 8 `colorGrading` + `lutIntensity`, combiner `visualEffects`, choisir parmi les 10 transitions ou `titleTypography`, changer `accentHex`, ou publier un nouveau pack `remote_https`.
- **Nécessite une évolution Kotlin** : créer un nouvel algorithme de transition GLSL, un nouvel identifiant de `CameraMovement` ou `FramingGuide`, ou une nouvelle catégorie `TemplateCategory`.

---

## Politique thermique et parité Aperçu / Export

1. **Parité `Quick Cinema` / `Creator Mode` / Export MP4** :
   - Les valeurs `renderProfiles.*.lutIntensity` et `renderProfiles.*.visualEffects` du JSON sont appliquées à l'identique tant que l'utilisateur n'a pas effectué de surcharge explicite.
   - L'aperçu dans `TimelinePreviewPlayerCard` superpose un **aperçu indicatif léger** (teinte/contraste LUT, vignettage, halo, grain visuel) ; le rendu colorimétrique exact par **LUT 3D (.cube)** et shaders **GLSL** est appliqué lors de l'encodage MP4 par `Media3 Transformer`.
2. **Protection thermique (`ThermalRenderPolicy`)** :
   - **Avant le démarrage d'une passe** (`decideBeforePass`) :
     - Si le niveau est `CRITICAL`/`EMERGENCY`, la passe est interrompue proprement avant encodage sans perte des prises.
     - Si le niveau est `SEVERE`, une éventuelle demande 4K est abaissée en **1080p** (`downgradedTo1080p = true`) et les post-traitements GPU coûteux (`film_grain`, `glow_halation`) sont filtrés avant l'encodage (`disableHeavyGpuEffects = true`), tout en conservant la LUT 3D et la vignette.
   - **Pendant une passe active** (`decideDuringActivePass`) :
     - Si le niveau passe à `SEVERE` en cours de passe, `Media3 Transformer` ne pouvant pas muter une composition déjà démarrée, la passe courante reste inchangée (`WARN_ONLY` + avertissement UI) ; une passe suivante (ex. Multi-Version) appliquera la protection avant de démarrer.
     - Si le niveau passe à `CRITICAL`, l'encodage est immédiatement annulé proprement (`ABORT_CRITICAL`).
