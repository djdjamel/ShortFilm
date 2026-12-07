# Licences et provenance des ressources audio embarquées

Toutes les ressources audio embarquées dans **Short Film Maker** (`app/src/main/assets/audio/`) sont **100 % originales**, générées localement par synthèse algorithmique déterministe dans ce dépôt (voir [generate_original_audio_assets.py](file:///c:/Users/acer/claude/ShortFilm/tools/generate_original_audio_assets.py)).

Aucune piste musicale ni aucun bruitage n'a été extrait, samplé ou copié depuis CapCut, VN ou une banque audio tierce soumise à droits d'auteur.

## 1. Musiques embarquées (`app/src/main/assets/audio/*.wav`)

| ID | Titre | Style | BPM | Durée | Fichier | Provenance & Licence |
|---|---|---|---|---|---|---|
| `travel_ambient_01` | Horizon Drift | Cinematic Ambient | 78 | 5000 ms | `audio/travel_ambient_01.wav` | Synthèse PCM originale interne · Libre de distribution avec l'application |
| `coffee_acoustic_01` | Morning Warmth | Acoustic / Lo-Fi | 92 | 5000 ms | `audio/coffee_acoustic_01.wav` | Synthèse PCM originale interne · Libre de distribution avec l'application |
| `commercial_pulse_01` | Kinetic Pulse | Commercial / Electronic | 118 | 5000 ms | `audio/commercial_pulse_01.wav` | Synthèse PCM originale interne · Libre de distribution avec l'application |
| `piano_romantic_01` | Tendresse Piano | Piano / Romantic | 72 | 8000 ms | `audio/piano_romantic_01.wav` | Synthèse PCM originale interne · Libre de distribution avec l'application |
| `lofi_chill_01` | Sunset Lo-Fi | Lo-Fi | 84 | 8000 ms | `audio/lofi_chill_01.wav` | Synthèse PCM originale interne · Libre de distribution avec l'application |
| `hype_trap_01` | Midnight Drive | Trap / Phonk | 140 | 8000 ms | `audio/hype_trap_01.wav` | Synthèse PCM originale interne · Libre de distribution avec l'application |
| `indie_pop_01` | Golden Road | Indie Pop | 110 | 8000 ms | `audio/indie_pop_01.wav` | Synthèse PCM originale interne · Libre de distribution avec l'application |
| `festive_celebration_01` | Sparkle Joy | Festive | 124 | 8000 ms | `audio/festive_celebration_01.wav` | Synthèse PCM originale interne · Libre de distribution avec l'application |
| `trailer_orchestral_01` | Rise of Shadows | Orchestral Trailer | 96 | 8000 ms | `audio/trailer_orchestral_01.wav` | Synthèse PCM originale interne · Libre de distribution avec l'application |
| `jazz_funk_01` | Neon Groove | Jazz / Funk | 106 | 8000 ms | `audio/jazz_funk_01.wav` | Synthèse PCM originale interne · Libre de distribution avec l'application |

## 2. Bruitages de transition discrets (`app/src/main/assets/audio/sfx/*.wav`)

| Fichier | Usage principal | Durée | Normalisation | Provenance & Licence |
|---|---|---|---|---|
| `audio/sfx/sfx_whoosh.wav` | Transitions rapides / voyages | 450 ms | Crête ≤ 0.78 | Synthèse PCM originale interne · Libre de distribution |
| `audio/sfx/sfx_impact.wav` | Coupes fortes / teasers | 650 ms | Crête ≤ 0.78 | Synthèse PCM originale interne · Libre de distribution |
| `audio/sfx/sfx_bass_drop.wav` | Montées sport / hype | 950 ms | Crête ≤ 0.78 | Synthèse PCM originale interne · Libre de distribution |
| `audio/sfx/sfx_shutter.wav` | Captures / déclenchements | 400 ms | Crête ≤ 0.78 | Synthèse PCM originale interne · Libre de distribution |
| `audio/sfx/sfx_projector.wav` | Ambiance vintage / film noir | 850 ms | Crête ≤ 0.78 | Synthèse PCM originale interne · Libre de distribution |
| `audio/sfx/sfx_cheer.wav` | Moments festifs / célébrations | 900 ms | Crête ≤ 0.78 | Synthèse PCM originale interne · Libre de distribution |

## 3. Remarques de distribution
- Tous les fichiers WAV sont normalisés à une crête maximale de `0.78` (`-2.15 dBFS`) pour conserver une réserve de mixage sûre lors de la lecture simultanée avec l'audio caméra et les bruitages.
- En cas de remplacement ultérieur par des morceaux enregistrés externes, veiller à conserver des licences explicites compatibles avec une distribution mobile commerciale (ex. CC-BY 4.0 avec attribution ou licence commerciale acquise) et à mettre à jour ce registre.
