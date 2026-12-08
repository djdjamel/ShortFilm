# Référentiel de génération des 28 ressources vidéo réelles

Ce document recense l'ensemble des **28 ressources vidéo** attendues par **Short Film Maker** :
- **10 démonstrations de mouvements caméra** (`CameraMovement`), format carré **1:1**, **3 à 4 secondes**, **24 ou 30 fps**, MP4 H.264 sans piste audio.
- **18 aperçus vidéo de modèles** (16 modèles embarqués + 2 packs), format **16:9** (aligné sur le lecteur actif `TemplateVideoPreviewPlayer` en `aspectRatio(16f / 9f)` + `RESIZE_MODE_ZOOM`), **6 à 8 secondes**, **24 ou 30 fps**, MP4 H.264.

> [!IMPORTANT]
> **Transparence & Provenance des 28 ressources vidéo intégrées** : L'ensemble du catalogue des **28 vidéos** (10 guides de mouvements caméra 1:1 `512x512` + 18 aperçus de modèles 16:9 `960x540`) est désormais présent dans `app/src/main/assets/` au format H.264 High Level 4.0 (`yuv420p`, `24 fps`, `-movflags +faststart`), avec des miniatures PNG extraites de chaque aperçu.
> - **9 guides mouvements** (`static`, `pan_left`, `pan_right`, `tilt_up`, `tilt_down`, `push_in`, `pull_out`, `reveal`, `orbit`) sont rendus par mouvement caméra sous-pixel déterministe à partir de plans photoréalistes dédiés et encodés par FFmpeg (`tools/render_photoreal_assets.py`).
> - **1 guide mouvement (`tracking`) et les 18 aperçus de modèles** sont rendus par montage cinématique multi-plans et étalonnage dédié à partir de photographies haute résolution sous licence Unsplash (Unsplash License), puis encodés par FFmpeg.
> - Toute ressource peut être remplacée individuellement par un rush tourné réel via `python tools/ingest_media_assets.py` (normalisation vidéo/audio FFmpeg + contrôle `verify`).

---

## Contraintes communes et encodage cible

### Prompt négatif universel (à copier dans le générateur vidéo)
```text
text, titles, subtitles, arrows, UI overlay, viewfinder HUD, grid lines, watermark, logo, split screen, montage cuts, jump cut, morphing artifacts, warped limbs, distorted faces, unnatural camera warp, sudden focal length jump, shaky handheld jitter, cartoon, 3D render, CGI look, frame border
```

### Commande FFmpeg de normalisation & outils CLI (`tools/ingest_media_assets.py`)

Utilisez l'outil intégré pour normaliser toute nouvelle capture caméra ou piste audio :
```bash
python tools/ingest_media_assets.py movement --input rush.mp4 --id <movement_id>
python tools/ingest_media_assets.py preview --input film.mp4 --id <template_id>
python tools/ingest_media_assets.py audio --input master.wav --id <track_id>
python tools/ingest_media_assets.py verify --require-all-videos --max-video-mb 25
```

**Pour un guide de mouvement (1:1, 512×512, 3.5–4s, muet, lecture unique avec maintien sur la dernière image + bouton Rejouer)** :
```bash
ffmpeg -y -i input_movement.mp4 \
  -t 3.5 \
  -vf "crop=min(iw\,ih):min(iw\,ih),scale=512:512,fps=24" \
  -c:v libx264 -profile:v high -level 4.0 -pix_fmt yuv420p \
  -crf 24 -preset slow -g 24 -an -movflags +faststart \
  app/src/main/assets/guides/movements/{movement_id}.mp4
```

**Pour un aperçu de modèle (16:9, 960×540, 6.5s, muet)** :
```bash
ffmpeg -y -i input_preview.mp4 \
  -t 6.5 \
  -vf "scale=960:540:force_original_aspect_ratio=increase,crop=960:540,fps=24" \
  -c:v libx264 -profile:v high -level 4.0 -pix_fmt yuv420p \
  -crf 24 -preset slow -g 24 -an -movflags +faststart \
  app/src/main/assets/previews/{template_id}_preview.mp4
```

### Budget taille APK cible (`VideoAssetValidator.DEFAULT_MAX_VIDEO_BUNDLE_BYTES = 25 Mo`)
- 10 guides mouvement 1:1 (`512x512`, 3.5–4s, CRF 24) : ~`150–650 Ko` chacun (~`3–5 Mo` au total).
- 18 aperçus modèle 16:9 (`960x540`, 6.5s, CRF 24) : ~`400–900 Ko` chacun (~`8–15 Mo` au total).
- Total bundle cible sur les **28 vidéos** : **≤ 20 Mo**, confortablement sous le plafond de validation strict de **25 Mo**.

---

## Partie A — Les 10 vidéos de démonstration des mouvements caméra

| ID (`CameraMovement`) | Nom FR | Chemin cible | Format & durée | Statut |
|---|---|---|---|---|
| `static` | Plan fixe (Trépied) | `app/src/main/assets/guides/movements/static.mp4` | 1:1 (`512x512`), 3.5s, 24fps, sans audio | `intégré (H.264)` |
| `pan_left` | Panoramique gauche | `app/src/main/assets/guides/movements/pan_left.mp4` | 1:1 (`512x512`), 3.5s, 24fps, sans audio | `intégré (H.264)` |
| `pan_right` | Panoramique droit | `app/src/main/assets/guides/movements/pan_right.mp4` | 1:1 (`512x512`), 3.5s, 24fps, sans audio | `intégré (H.264)` |
| `tilt_up` | Tilt vers le haut | `app/src/main/assets/guides/movements/tilt_up.mp4` | 1:1 (`512x512`), 3.5s, 24fps, sans audio | `intégré (H.264)` |
| `tilt_down` | Tilt vers le bas | `app/src/main/assets/guides/movements/tilt_down.mp4` | 1:1 (`512x512`), 3.5s, 24fps, sans audio | `intégré (H.264)` |
| `tracking` | Travelling latéral (Tracking) | `app/src/main/assets/guides/movements/tracking.mp4` | 1:1 (`512x512`), 4.0s, 24fps, sans audio | `intégré (H.264)` |
| `push_in` | Approche douce (Push In) | `app/src/main/assets/guides/movements/push_in.mp4` | 1:1 (`512x512`), 3.5s, 24fps, sans audio | `intégré (H.264)` |
| `pull_out` | Éloignement (Pull Out) | `app/src/main/assets/guides/movements/pull_out.mp4` | 1:1 (`512x512`), 3.5s, 24fps, sans audio | `intégré (H.264)` |
| `reveal` | Révélation (Reveal) | `app/src/main/assets/guides/movements/reveal.mp4` | 1:1 (`512x512`), 3.5s, 24fps, sans audio | `intégré (H.264)` |
| `orbit` | Orbite 120° | `app/src/main/assets/guides/movements/orbit.mp4` | 1:1 (`512x512`), 4.0s, 24fps, sans audio | `intégré (H.264)` |

### 1. `static` — Plan fixe (Trépied)
- **Rôle** : Montrer une caméra rigoureusement immobile face à un mouvement naturel subtil dans le décor.
- **Chemin** : `app/src/main/assets/guides/movements/static.mp4`
- **Prompt prêt à copier** :
```text
Single continuous photorealistic 35mm cinema take, locked-off tripod static camera with zero camera movement, natural golden hour daylight at a quiet European lakeside pier, gentle ripples drifting across calm water and light breeze moving tall reeds, subtle warm cinema color grading, crisp natural depth of field, smooth 24fps, square 1:1 composition, 3.5 seconds, clean seamless scene, no audio.
```
- **Critères d'acceptation** : Zéro dérive horizontale/verticale des bords du cadre, mouvement fluide de l'eau et des roseaux uniquement, aucune coupe.

### 2. `pan_left` — Panoramique gauche
- **Rôle** : Rotation horizontale lente et régulière de la droite vers la gauche sur un axe fixe.
- **Chemin** : `app/src/main/assets/guides/movements/pan_left.mp4`
- **Prompt prêt à copier** :
```text
Single continuous photorealistic cinema take, smooth steady tripod pan rotating strictly from right to left at constant slow angular speed over a sunlit coastal stone promenade overlooking deep blue sea, fixed 24mm focal length, natural warm daylight, no vertical tilt, clean architectural perspective, 24fps square 1:1 framing, 3.5 seconds.
```
- **Critères d'acceptation** : Défilement linéaire vers la droite (rotation caméra vers la gauche), ligne d'horizon parfaitement horizontale tout au long du plan.

### 3. `pan_right` — Panoramique droit
- **Rôle** : Rotation horizontale lente et régulière de la gauche vers la droite.
- **Chemin** : `app/src/main/assets/guides/movements/pan_right.mp4`
- **Prompt prêt à copier** :
```text
Single continuous photorealistic cinema take, smooth tripod pan rotating cleanly from left to right at steady cinematic pace across an alpine mountain ridge and sunlit valley meadow below, fixed 28mm lens, crisp afternoon golden light, locked horizon level, no zoom, 24fps square 1:1 format, 3.5 seconds.
```
- **Critères d'acceptation** : Vitesse angulaire constante, aucun à-coup en début/fin, aucune variation de focale.

### 4. `tilt_up` — Tilt vers le haut
- **Rôle** : Bascule verticale lente du bas vers le haut, révélant l'architecture ou la lumière au sommet.
- **Chemin** : `app/src/main/assets/guides/movements/tilt_up.mp4`
- **Prompt prêt à copier** :
```text
Single continuous photorealistic cinema take, smooth vertical camera tilt pivoting upward from textured cobblestone street level up a sun-drenched historic cathedral facade toward dramatic warm evening sky, fixed 24mm wide lens, steady gimbal/tripod fluid head motion, no horizontal pan, 24fps square 1:1 aspect ratio, 3.5 seconds.
```
- **Critères d'acceptation** : Trajectoire verticale pure, verticales architecturales non déformées brutalement, lecture immédiate du mouvement vers le haut.

### 5. `tilt_down` — Tilt vers le bas
- **Rôle** : Bascule verticale lente du haut vers le bas pour poser le regard sur un sujet ou un détail.
- **Chemin** : `app/src/main/assets/guides/movements/tilt_down.mp4`
- **Prompt prêt à copier** :
```text
Single continuous photorealistic cinema take, smooth vertical camera tilt moving gently downward from sunlit oak tree canopy down onto a rustic wooden outdoor table with an espresso cup and fresh pastry in morning light, fixed 35mm cinema lens, constant slow fluid motion, shallow depth of field, 24fps square 1:1 framing, 3.5 seconds.
```
- **Critères d'acceptation** : Mouvement descendant continu sans rebond final, mise au point naturelle conservée sur la scène.

### 6. `tracking` — Travelling latéral (Tracking)
- **Rôle** : Suivi latéral fluide accompagnant un sujet en mouvement à vitesse appariée.
- **Chemin** : `app/src/main/assets/guides/movements/tracking.mp4`
- **Prompt prêt à copier** :
```text
Single continuous photorealistic cinema take, smooth lateral gimbal tracking shot moving sideways in parallel beside a traveler walking calmly along a tree-lined stone alley in golden afternoon light, subject kept sharply framed near the left third while background columns glide smoothly with parallax, fixed 35mm lens, 24fps square 1:1 format, 4 seconds.
```
- **Critères d'acceptation** : Parallaxe nette entre premier plan et arrière-plan prouvant la translation physique de la caméra (et non un simple pan).

### 7. `push_in` — Approche douce (Push In)
- **Rôle** : Avancée physique linéaire vers le sujet (sans zoom optique artificiel).
- **Chemin** : `app/src/main/assets/guides/movements/push_in.mp4`
- **Prompt prêt à copier** :
```text
Single continuous photorealistic cinema take, slow smooth forward camera dolly push-in moving physically closer to an artisan ceramic coffee cup steaming softly beside a bright cafe window, fixed 35mm prime lens, subtle natural parallax between foreground table edge and cup, creamy bokeh background, warm film look, 24fps square 1:1 composition, 3.5 seconds.
```
- **Critères d'acceptation** : Changement réel de perspective/parallaxe vers le sujet, zéro effet de zoom numérique ou d'à-coup.

### 8. `pull_out` — Éloignement (Pull Out)
- **Rôle** : Recul progressif de la caméra ouvrant l'espace autour du sujet en fin de séquence.
- **Chemin** : `app/src/main/assets/guides/movements/pull_out.mp4`
- **Prompt prêt à copier** :
```text
Single continuous photorealistic cinema take, smooth backward camera pull-out receding gently away from a solitary hiker standing on a scenic cliff overlook at sunset, gradually revealing the surrounding mountain valley and winding trail, fixed 24mm prime lens, warm golden light, steady gimbal backward glide, 24fps square 1:1 format, 3.5 seconds.
```
- **Critères d'acceptation** : Recul fluide ouvrant le champ de façon lisible dès la première seconde.

### 9. `reveal` — Révélation (Reveal)
- **Rôle** : Translation latérale dépassant un obstacle de premier plan (mur, montant, feuillage) pour dévoiler la scène.
- **Chemin** : `app/src/main/assets/guides/movements/reveal.mp4`
- **Prompt prêt à copier** :
```text
Single continuous photorealistic cinema take, smooth lateral gimbal reveal moving rightward from behind the blurred edge of an old stone archway to unveil a sunlit Mediterranean plaza and distant sparkling bay, clean natural depth parallax between foreground wall and sunlit vista, fixed 28mm lens, 24fps square 1:1 format, 3.5 seconds.
```
- **Critères d'acceptation** : Le premier plan passe nettement hors champ au début pour révéler clairement l'arrière-plan lumineux.

### 10. `orbit` — Orbite 120°
- **Rôle** : Trajectoire circulaire autour d'un sujet central à distance constante.
- **Chemin** : `app/src/main/assets/guides/movements/orbit.mp4`
- **Prompt prêt à copier** :
```text
Single continuous photorealistic cinema take, smooth 120-degree semicircular camera orbit gliding clockwise around a handcrafted leather camera bag resting on a wooden studio table lit by warm directional window light, subject centered steadily while background bokeh rotates around it, fixed 50mm lens, gimbal arc motion, 24fps square 1:1 format, 4 seconds.
```
- **Critères d'acceptation** : Rotation claire de l'arrière-plan autour du sujet fixe au centre, cercle régulier sans tangage.

---

## Partie B — Les 18 vidéos d'aperçu des modèles (16 embarqués + 2 packs)

| ID modèle | Nom | Origine | Chemin cible (`16:9`) | Statut |
|---|---|---|---|---|
| `travel_cinematic_001` | Travel Cinematic | Embarqué | `app/src/main/assets/previews/travel_cinematic_001_preview.mp4` | `intégré (960x540 H.264)` |
| `weekend_escape_001` | Weekend Escape | Embarqué | `app/src/main/assets/previews/weekend_escape_001_preview.mp4` | `intégré (960x540 H.264)` |
| `city_discovery_001` | City Discovery | Embarqué | `app/src/main/assets/previews/city_discovery_001_preview.mp4` | `intégré (960x540 H.264)` |
| `day_in_my_life_001` | A Day in My Life | Embarqué | `app/src/main/assets/previews/day_in_my_life_001_preview.mp4` | `intégré (960x540 H.264)` |
| `coffee_moments_001` | Coffee Moments | Embarqué | `app/src/main/assets/previews/coffee_moments_001_preview.mp4` | `intégré (960x540 H.264)` |
| `birthday_memories_001` | Birthday Memories | Embarqué | `app/src/main/assets/previews/birthday_memories_001_preview.mp4` | `intégré (960x540 H.264)` |
| `baby_memories_001` | Baby Memories | Embarqué | `app/src/main/assets/previews/baby_memories_001_preview.mp4` | `intégré (960x540 H.264)` |
| `product_showcase_001` | Product Showcase | Embarqué | `app/src/main/assets/previews/product_showcase_001_preview.mp4` | `intégré (960x540 H.264)` |
| `food_commercial_001` | Food Commercial | Embarqué | `app/src/main/assets/previews/food_commercial_001_preview.mp4` | `intégré (960x540 H.264)` |
| `gym_motivation_001` | Gym Motivation | Embarqué | `app/src/main/assets/previews/gym_motivation_001_preview.mp4` | `intégré (960x540 H.264)` |
| `cinematic_portrait_001` | Cinematic Portrait | Embarqué | `app/src/main/assets/previews/cinematic_portrait_001_preview.mp4` | `intégré (960x540 H.264)` |
| `velocity_flow_001` | Velocity Flow | Embarqué | `app/src/main/assets/previews/velocity_flow_001_preview.mp4` | `intégré (960x540 H.264)` |
| `glitch_hype_001` | Glitch Digital Hype | Embarqué | `app/src/main/assets/previews/glitch_hype_001_preview.mp4` | `intégré (960x540 H.264)` |
| `vintage_vlog_001` | Vintage Film Vlog | Embarqué | `app/src/main/assets/previews/vintage_vlog_001_preview.mp4` | `intégré (960x540 H.264)` |
| `couple_memories_001` | Couple Memories | Embarqué | `app/src/main/assets/previews/couple_memories_001_preview.mp4` | `intégré (960x540 H.264)` |
| `cinematic_trailer_001` | Short Film Teaser | Embarqué | `app/src/main/assets/previews/cinematic_trailer_001_preview.mp4` | `intégré (960x540 H.264)` |
| `alpine_roadtrip_001` | Alpine Roadtrip | Pack embarqué | `app/src/main/assets/previews/alpine_roadtrip_001_preview.mp4` | `intégré (960x540 H.264)` |
| `film_noir_001` | Film Noir Shadows | Pack embarqué | `app/src/main/assets/previews/film_noir_001_preview.mp4` | `intégré (960x540 H.264)` |

### 11. `travel_cinematic_001` — Travel Cinematic
- **Rôle** : Donner immédiatement le ton du récit de voyage cinématographique en 8 plans (grand angle, reveal, tracking, texture locale, coucher de soleil).
- **Chemin** : `app/src/main/assets/previews/travel_cinematic_001_preview.mp4`
- **Format / Durée** : 16:9 (`1280x720`), 7s, 24fps, H.264.
- **Prompt prêt à copier** :
```text
Photorealistic cinematic 16:9 short film preview reel, warm sunset cinema color grading: seamless three-beat visual showcase of coastal Mediterranean travel — crisp wide establishing vista of dramatic seaside cliffs fading smoothly into a fluid gimbal lateral tracking shot of a traveler walking along sunlit stone steps, finishing with a gentle upward tilt past golden horizon light, anamorphic film mood, 24fps, 7 seconds.
```

### 12. `weekend_escape_001` — Weekend Escape
- **Rôle** : Illustrer l'évasion spontanée (préparation du sac, route panoramique, halte paisible au coucher du soleil).
- **Chemin** : `app/src/main/assets/previews/weekend_escape_001_preview.mp4`
- **Format / Durée** : 16:9 (`1280x720`), 6.5s, 24fps, H.264.
- **Prompt prêt à copier** :
```text
Photorealistic 16:9 travel preview clip, warm golden-hour highlights with subtle teal shadow tones: smooth push-in on canvas weekend bag and vintage car keys on wood table, transitioning cleanly to a lateral road-trip view through pine forests and an open hillside overlook at dusk, natural authentic motion, 24fps, 6.5 seconds.
```

### 13. `city_discovery_001` — City Discovery
- **Rôle** : Montrer l'architecture urbaine, les lignes de fuite, le rythme des rues et l'ambiance bleue/orange crépusculaire.
- **Chemin** : `app/src/main/assets/previews/city_discovery_001_preview.mp4`
- **Format / Durée** : 16:9 (`1280x720`), 7s, 24fps, H.264.
- **Prompt prêt à copier** :
```text
Photorealistic 16:9 urban cinema preview, stylized teal-and-orange twilight grading: crisp symmetrical European avenue leading lines tilting up toward ornate rooftops, gliding into a smooth street-level tracking shot beside glowing cafe signs and moving tram bokeh lights at blue hour, 24fps, 7 seconds.
```

### 14. `day_in_my_life_001` — A Day in My Life
- **Rôle** : Restituer la fluidité d'un vlog cinématographique quotidien (matin à la fenêtre, atelier de création, promenade du soir).
- **Chemin** : `app/src/main/assets/previews/day_in_my_life_001_preview.mp4`
- **Format / Durée** : 16:9 (`1280x720`), 7s, 24fps, H.264.
- **Prompt prêt à copier** :
```text
Photorealistic 16:9 lifestyle short-film preview, soft warm film daylight: sunlit apartment window in the morning transitioning cleanly to hands sketching on a minimalist desk, followed by a calm outdoor evening stroll along riverside trees in glowing dusk light, intimate natural look, 24fps, 7 seconds.
```

### 15. `coffee_moments_001` — Coffee Moments
- **Rôle** : Mettre en avant la lumière matinale près d'une fenêtre, le versement du café et l'orbite autour de la tasse.
- **Chemin** : `app/src/main/assets/previews/coffee_moments_001_preview.mp4`
- **Format / Durée** : 16:9 (`1280x720`), 6s, 24fps, H.264.
- **Prompt prêt à copier** :
```text
Photorealistic 16:9 cozy indoor lifestyle preview, vintage warm film tones with soft lifted blacks: morning sunlight streaming through a wooden window frame onto a pour-over coffee carafe, close detail of dark espresso pouring with gentle steam, finished with a smooth close-up orbit around a ceramic mug, 24fps, 6 seconds.
```

### 16. `birthday_memories_001` — Birthday Memories
- **Rôle** : Illustrer l'ambiance chaleureuse d'une fête familiale (table préparée, gâteau apporté, éclat des bougies).
- **Chemin** : `app/src/main/assets/previews/birthday_memories_001_preview.mp4`
- **Format / Durée** : 16:9 (`1280x720`), 6.5s, 24fps, H.264.
- **Prompt prêt à copier** :
```text
Photorealistic 16:9 warm family memories preview, golden tungsten cinema tones: decorated dining table in soft bokeh candlelight, genuine smiles and laughter around an artisan birthday cake, warm glowing candle flames illuminating smiling faces in close-up, intimate documentary feel, 24fps, 6.5 seconds.
```

### 17. `baby_memories_001` — Baby Memories
- **Rôle** : Capturer la tendresse lumineuse et douce (chambre lumineuse, petits pieds/mains, éclat de rire, câlin).
- **Chemin** : `app/src/main/assets/previews/baby_memories_001_preview.mp4`
- **Format / Durée** : 16:9 (`1280x720`), 6.5s, 24fps, H.264.
- **Prompt prêt à copier** :
```text
Photorealistic 16:9 tender family documentary preview, soft warm pastel daylight: bright airy nursery room by a curtained window, gentle push-in on tiny baby hands playing on a woven cotton blanket, peaceful parent holding the smiling infant in warm natural light, calm gentle camera motion, 24fps, 6.5 seconds.
```

### 18. `product_showcase_001` — Product Showcase
- **Rôle** : Démontrer un rendu studio commercial épuré (hero reveal, macro texture, orbite 120°, packshot final).
- **Chemin** : `app/src/main/assets/previews/product_showcase_001_preview.mp4`
- **Format / Durée** : 16:9 (`1280x720`), 6.5s, 30fps, H.264.
- **Prompt prêt à copier** :
```text
Photorealistic 16:9 commercial studio showcase, crisp clean commercial color grading: dramatic softbox reveal tilting up along a matte anodized minimalist wristwatch on slate stone, macro detail of brushed metal crown, and a smooth 120-degree orbit settling into a sharp centered packshot, 30fps, 6.5 seconds.
```

### 19. `food_commercial_001` — Food Commercial
- **Rôle** : Sublimer les textures culinaires macro, le geste du chef et l'orbite autour du plat fumant.
- **Chemin** : `app/src/main/assets/previews/food_commercial_001_preview.mp4`
- **Format / Durée** : 16:9 (`1280x720`), 6.5s, 30fps, H.264.
- **Prompt prêt à copier** :
```text
Photorealistic 16:9 culinary commercial preview, rich warm bistro color grading: fresh herbs scattered beside rustic stoneware, macro push-in of glossy sauce drizzled smoothly over warm seared pasta with rising delicate steam, ending with a silky orbit around the plated hero dish, shallow depth of field, 30fps, 6.5 seconds.
```

### 20. `gym_motivation_001` — Gym Motivation
- **Rôle** : Transmettre l'énergie dynamique, la concentration, le suivi sportif rapide et le clair-obscur contrasté.
- **Chemin** : `app/src/main/assets/previews/gym_motivation_001_preview.mp4`
- **Format / Durée** : 16:9 (`1280x720`), 6s, 30fps, H.264.
- **Prompt prêt à copier** :
```text
Photorealistic 16:9 athletic motivation preview, moody high-contrast gym lighting with cool shadows and crisp highlights: tight push-in on chalked hands gripping matte iron barbell, transitioning to an energetic lateral tracking shot and low-angle power view of an athlete focused in training studio, 30fps, 6 seconds.
```

### 21. `cinematic_portrait_001` — Cinematic Portrait
- **Rôle** : Illustrer l'approche auteur centrée sur le regard, le dévoilement et le clair-obscur.
- **Chemin** : `app/src/main/assets/previews/cinematic_portrait_001_preview.mp4`
- **Format / Durée** : 16:9 (`1280x720`), 6.5s, 24fps, H.264.
- **Prompt prêt à copier** :
```text
Photorealistic 16:9 auteur portrait preview, moody low-key natural window chiaroscuro lighting: contemplative subject silhouette emerging smoothly from behind a soft foreground curtain reveal into a gentle push-in toward an expressive natural gaze, 50mm cinema lens bokeh, 24fps, 6.5 seconds.
```

### 22. `alpine_roadtrip_001` — Alpine Roadtrip
- **Rôle** : Présenter l'évasion en grands espaces de montagne (ligne de fuite sur l'asphalte, tracking, dévoilement de vallée).
- **Chemin** : `app/src/main/assets/previews/alpine_roadtrip_001_preview.mp4`
- **Format / Durée** : 16:9 (`1280x720`), 6.5s, 24fps, H.264.
- **Prompt prêt à copier** :
```text
Photorealistic 16:9 alpine roadtrip preview, crisp natural landscape color grading: winding black asphalt pass framed with dramatic leading lines toward snow-dusted peaks, gliding alongside a touring car before revealing a sweeping sunlit green mountain valley below, crisp afternoon air, 24fps, 6.5 seconds.
```

### 23. `film_noir_001` — Film Noir Shadows
- **Rôle** : Installer immédiatement l'esthétique nocturne dramatique à forts contrastes et ombres marquées.
- **Chemin** : `app/src/main/assets/previews/film_noir_001_preview.mp4`
- **Format / Durée** : 16:9 (`1280x720`), 6.5s, 24fps, H.264.
- **Prompt prêt à copier** :
```text
Photorealistic 16:9 film noir urban night preview, deep moody slate chiaroscuro contrast: rain-slicked European cobblestone alley catching warm sodium streetlamp reflections, trench-coated silhouette stepping steadily across a sharp pool of light into deep shadows, slow pull-out atmosphere, 24fps, 6.5 seconds.
```

### 24. `velocity_flow_001` — Velocity Flow
- **Rôle** : Illustrer l'accélération d'élan, le ralenti central progressif et la relance rythmée.
- **Chemin** : `app/src/main/assets/previews/velocity_flow_001_preview.mp4`
- **Format / Durée** : 16:9 (`1280x720`), 6s, 30fps, H.264.
- **Prompt prêt à copier** :
```text
Photorealistic 16:9 dynamic sports velocity preview, teal and amber twilight stadium/street lighting: explosive tracking shot following an athlete or skateboarder carving swiftly into a silky slow-motion mid-air apex pivot and accelerating cleanly into horizon exit, 30fps, 6 seconds.
```

### 25. `glitch_hype_001` — Glitch Digital Hype
- **Rôle** : Montrer l'esthétique néon urbaine nocturne, reflets colorés et énergie rythmée.
- **Chemin** : `app/src/main/assets/previews/glitch_hype_001_preview.mp4`
- **Format / Durée** : 16:9 (`1280x720`), 6s, 30fps, H.264.
- **Prompt prêt à copier** :
```text
Photorealistic 16:9 nocturnal neon street cinema preview, moody urban cobalt and magenta neon reflections on damp asphalt: silhouette revealed beside glowing storefront signs, confident tracking walk and low-angle architectural upward tilt, crisp night clarity, 30fps, 6 seconds.
```

### 26. `vintage_vlog_001` — Vintage Film Vlog
- **Rôle** : Transmettre la chaleur analogique pellicule, lumière de fenêtre et balade paisible.
- **Chemin** : `app/src/main/assets/previews/vintage_vlog_001_preview.mp4`
- **Format / Durée** : 16:9 (`1280x720`), 6.5s, 24fps, H.264.
- **Prompt prêt à copier** :
```text
Photorealistic 16:9 analog film lifestyle vlog preview, subtle 35mm vintage warmth with gentle sunbeams: sunlit open book beside a ceramic cup, calm tree-lined walk bathed in golden afternoon light, natural candid smile in portrait close-up, 24fps, 6.5 seconds.
```

### 27. `couple_memories_001` — Couple Memories
- **Rôle** : Évoquer la douceur romantique à deux (mains liées, regards, orbite lente au coucher du soleil).
- **Chemin** : `app/src/main/assets/previews/couple_memories_001_preview.mp4`
- **Format / Durée** : 16:9 (`1280x720`), 6.5s, 24fps, H.264.
- **Prompt prêt à copier** :
```text
Photorealistic 16:9 golden-hour romantic memories preview, warm luminous halation and soft backlight: couple walking hand-in-hand along a sunlit park path, tender close-up of intertwined fingers and candid laughter transitioning into a slow half-orbit at sunset, 24fps, 6.5 seconds.
```

### 28. `cinematic_trailer_001` — Short Film Teaser
- **Rôle** : Installer le suspense progressif d'une bande-annonce avec plans dramatiques et climax.
- **Chemin** : `app/src/main/assets/previews/cinematic_trailer_001_preview.mp4`
- **Format / Durée** : 16:9 (`1280x720`), 6.5s, 24fps, H.264.
- **Prompt prêt à copier** :
```text
Photorealistic 16:9 dramatic indie short film teaser preview, deep moody directional chiaroscuro lighting: sweeping misty landscape establishing frame, tense silhouette revealed from shadow, tight push-in on determined eyes before a dramatic twilight pull-out, 24fps, 6.5 seconds.
```
