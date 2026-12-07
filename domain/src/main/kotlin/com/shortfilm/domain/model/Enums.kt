package com.shortfilm.domain.model

enum class TemplateCategory(
    val id: String,
    val labelFr: String,
    val subtitleFr: String
) {
    TRAVEL("travel", "Travel", "Voyage & aventure"),
    LIFESTYLE("lifestyle", "Lifestyle", "Quotidien & histoires personnelles"),
    MEMORIES("memories", "Memories", "Famille & événements"),
    COMMERCIAL("commercial", "Commercial", "Produits & entreprises"),
    SPORTS("sports", "Sports", "Action & performance"),
    CINEMATIC("cinematic", "Cinematic", "Récits dramatiques & atmosphères");

    companion object {
        fun fromIdStrict(id: String): TemplateCategory? =
            entries.firstOrNull { it.id.equals(id, ignoreCase = true) }

        fun fromId(id: String): TemplateCategory =
            fromIdStrict(id) ?: CINEMATIC
    }
}

enum class DifficultyLevel(val id: String, val labelFr: String) {
    BEGINNER("beginner", "Débutant"),
    INTERMEDIATE("intermediate", "Intermédiaire"),
    PRO("pro", "Créateur avancé");

    companion object {
        fun fromIdStrict(id: String): DifficultyLevel? =
            entries.firstOrNull { it.id.equals(id, ignoreCase = true) }

        fun fromId(id: String): DifficultyLevel =
            fromIdStrict(id) ?: BEGINNER
    }
}

enum class AspectRatio(val code: String, val ratioValue: Float, val labelFr: String) {
    VERTICAL_9_16("9:16", 9f / 16f, "Vertical 9:16"),
    HORIZONTAL_16_9("16:9", 16f / 9f, "Cinéma 16:9"),
    SQUARE_1_1("1:1", 1f, "Carré 1:1");

    companion object {
        fun fromCodeStrict(code: String): AspectRatio? =
            entries.firstOrNull { it.code == code }

        fun fromCode(code: String): AspectRatio =
            fromCodeStrict(code) ?: VERTICAL_9_16
    }
}

enum class RenderProfile(val id: String, val labelFr: String, val descriptionFr: String) {
    CINEMATIC(
        id = "cinematic",
        labelFr = "Cinematic",
        descriptionFr = "Rythme progressif, transitions douces, étalonnage cinéma et titres sobres"
    ),
    SOCIAL(
        id = "social",
        labelFr = "Social Media",
        descriptionFr = "Rythme dynamique, coupes nerveuses, contraste marqué et format court"
    );

    companion object {
        fun fromIdStrict(id: String): RenderProfile? =
            entries.firstOrNull { it.id.equals(id, ignoreCase = true) }

        fun fromId(id: String): RenderProfile =
            fromIdStrict(id) ?: CINEMATIC
    }
}

enum class ExperienceMode(val id: String, val labelFr: String, val descriptionFr: String) {
    QUICK_CINEMA(
        id = "quick_cinema",
        labelFr = "Quick Cinema",
        descriptionFr = "Suivez le guide et obtenez automatiquement votre film prêt à partager"
    ),
    CREATOR(
        id = "creator",
        labelFr = "Creator Mode",
        descriptionFr = "Contrôle complet sur les prises, le découpage, l'étalonnage et les transitions"
    );

    companion object {
        fun fromIdStrict(id: String): ExperienceMode? =
            entries.firstOrNull { it.id.equals(id, ignoreCase = true) }

        fun fromId(id: String): ExperienceMode =
            fromIdStrict(id) ?: QUICK_CINEMA
    }
}

enum class ColorGradingProfile(
    val id: String,
    val labelFr: String
) {
    WARM_CINEMA("warm_cinema", "Warm Cinema"),
    TEAL_AND_ORANGE("teal_orange", "Teal & Orange"),
    VINTAGE_FILM("vintage_film", "Vintage Film"),
    NATURAL_LANDSCAPE("natural_landscape", "Natural Landscape"),
    MOODY_DARK("moody_dark", "Moody Dark"),
    CLEAN_COMMERCIAL("clean_commercial", "Clean Commercial"),
    BLACK_AND_WHITE("black_and_white", "Noir & Blanc"),
    SEPIA("sepia", "Sépia");

    companion object {
        fun fromIdStrict(id: String): ColorGradingProfile? =
            entries.firstOrNull { it.id.equals(id, ignoreCase = true) }

        fun fromId(id: String): ColorGradingProfile =
            fromIdStrict(id) ?: WARM_CINEMA
    }
}

enum class VisualEffectType(
    val id: String,
    val labelFr: String,
    val descriptionFr: String,
    val isHeavyGpu: Boolean
) {
    FILM_GRAIN(
        id = "film_grain",
        labelFr = "Grain argentique",
        descriptionFr = "Texture pellicule 35mm subtile",
        isHeavyGpu = true
    ),
    VIGNETTE(
        id = "vignette",
        labelFr = "Vignette cinéma",
        descriptionFr = "Assombrissement doux des bords",
        isHeavyGpu = false
    ),
    GLOW_HALATION(
        id = "glow_halation",
        labelFr = "Halo lumineux",
        descriptionFr = "Diffusion douce sur les hautes lumières",
        isHeavyGpu = true
    ),
    LIGHT_LEAK(
        id = "light_leak",
        labelFr = "Fuite de lumière",
        descriptionFr = "Lueur organique chaude sur les bords",
        isHeavyGpu = false
    ),
    CAMERA_SHAKE(
        id = "camera_shake",
        labelFr = "Secousse légère",
        descriptionFr = "Micro-mouvement caméra organique",
        isHeavyGpu = false
    ),
    RGB_SPLIT(
        id = "rgb_split",
        labelFr = "Aberration RGB",
        descriptionFr = "Décalage chromatique digital rouge/bleu",
        isHeavyGpu = true
    ),
    FLICKER(
        id = "flicker",
        labelFr = "Scintillement pellicule",
        descriptionFr = "Variation lumineuse subtile type pellicule",
        isHeavyGpu = false
    );

    companion object {
        fun fromIdStrict(id: String): VisualEffectType? =
            entries.firstOrNull { it.id.equals(id, ignoreCase = true) }

        fun fromId(id: String): VisualEffectType =
            fromIdStrict(id) ?: VIGNETTE
    }
}

data class VisualEffectSpec(
    val type: VisualEffectType,
    val intensity: Float = 0.5f
) {
    val clampedIntensity: Float
        get() = intensity.coerceIn(0f, 1f)
}

enum class CameraMovement(
    val id: String,
    val labelFr: String,
    val defaultGuidanceFr: String
) {
    STATIC("static", "Plan fixe (Static)", "Maintenez le smartphone parfaitement immobile"),
    PAN_LEFT("pan_left", "Panoramique gauche", "Pivotez lentement vers la gauche sur votre axe"),
    PAN_RIGHT("pan_right", "Panoramique droit", "Pivotez lentement vers la droite sur votre axe"),
    TILT_UP("tilt_up", "Inclinaison haut (Tilt up)", "Inclinez doucement l'objectif du bas vers le haut"),
    TILT_DOWN("tilt_down", "Inclinaison bas (Tilt down)", "Inclinez doucement l'objectif du haut vers le bas"),
    TRACKING("tracking", "Suivi latéral (Tracking)", "Accompagnez le sujet à vitesse et distance constantes"),
    PUSH_IN("push_in", "Travelling avant (Push in)", "Avancez fluidement vers le sujet principal"),
    PULL_OUT("pull_out", "Travelling arrière (Pull out)", "Reculez doucement pour révéler l'environnement"),
    REVEAL("reveal", "Plan de révélation (Reveal)", "Partez d'un premier plan masquant puis dévoilez la scène"),
    ORBIT("orbit", "Mouvement orbital (Orbit)", "Décrivez un arc de cercle fluide autour du sujet");

    companion object {
        fun fromIdStrict(id: String): CameraMovement? =
            entries.firstOrNull { it.id.equals(id, ignoreCase = true) }

        fun fromId(id: String): CameraMovement =
            fromIdStrict(id) ?: STATIC
    }
}

enum class ShotType(val id: String, val labelFr: String) {
    WIDE("wide", "Plan large"),
    MEDIUM("medium", "Plan moyen"),
    CLOSE_UP("close_up", "Gros plan"),
    DETAIL("detail", "Insert / Détail");

    companion object {
        fun fromIdStrict(id: String): ShotType? =
            entries.firstOrNull { it.id.equals(id, ignoreCase = true) }

        fun fromId(id: String): ShotType =
            fromIdStrict(id) ?: MEDIUM
    }
}

enum class FramingGuide(val id: String, val labelFr: String) {
    RULE_OF_THIRDS("rule_of_thirds", "Grille des tiers"),
    CENTER_SUBJECT("center_subject", "Sujet centré"),
    HORIZON_LEVEL("horizon_level", "Ligne d'horizon"),
    CLOSE_DETAIL("close_detail", "Zone macro / détail"),
    LEADING_LINES("leading_lines", "Lignes de fuite");

    companion object {
        fun fromIdStrict(id: String): FramingGuide? =
            entries.firstOrNull { it.id.equals(id, ignoreCase = true) }

        fun fromId(id: String): FramingGuide =
            fromIdStrict(id) ?: RULE_OF_THIRDS
    }
}

enum class TransitionType(val id: String, val labelFr: String) {
    CUT("cut", "Coupe franche"),
    CROSS_DISSOLVE("cross_dissolve", "Fondu enchaîné"),
    WHIP_PAN("whip_pan", "Whip transition"),
    MATCH_CUT("match_cut", "Match cut"),
    FADE_BLACK("fade_black", "Fondu au noir"),
    FADE_WHITE("fade_white", "Flash blanc"),
    SLIDE_LEFT("slide_left", "Glissement gauche"),
    SLIDE_RIGHT("slide_right", "Glissement droite"),
    ZOOM_BLUR("zoom_blur", "Zoom flouté"),
    LUMA_WIPE("luma_wipe", "Volet lumière"),
    GLITCH("glitch", "Glitch digital");

    val isBridgedTransition: Boolean
        get() = this == CROSS_DISSOLVE ||
            this == WHIP_PAN ||
            this == FADE_WHITE ||
            this == SLIDE_LEFT ||
            this == SLIDE_RIGHT ||
            this == ZOOM_BLUR ||
            this == LUMA_WIPE ||
            this == GLITCH

    companion object {
        fun fromIdStrict(id: String): TransitionType? =
            entries.firstOrNull { it.id.equals(id, ignoreCase = true) }

        fun fromId(id: String): TransitionType =
            fromIdStrict(id) ?: CUT
    }
}

enum class ProjectStatus(val id: String, val labelFr: String) {
    DRAFT("draft", "Préparation"),
    SHOOTING("shooting", "Tournage en cours"),
    READY_TO_RENDER("ready_to_render", "Prêt au montage"),
    EXPORTED("exported", "Film exporté");

    companion object {
        fun fromId(id: String): ProjectStatus =
            entries.firstOrNull { it.id.equals(id, ignoreCase = true) } ?: DRAFT
    }
}

enum class ShotCaptureStatus(val id: String, val labelFr: String) {
    PENDING("pending", "À filmer"),
    CAPTURED("captured", "Capturé"),
    VERIFIED("verified", "Validé");

    companion object {
        fun fromId(id: String): ShotCaptureStatus =
            entries.firstOrNull { it.id.equals(id, ignoreCase = true) } ?: PENDING
    }
}

enum class RenderJobStatus(val id: String, val labelFr: String) {
    QUEUED("queued", "En attente"),
    RUNNING("running", "Rendu en cours"),
    COMPLETED("completed", "Terminé"),
    FAILED("failed", "Échec"),
    CANCELLED("cancelled", "Annulé"),
    INTERRUPTED("interrupted", "Interrompu");

    companion object {
        fun fromId(id: String): RenderJobStatus =
            entries.firstOrNull { it.id.equals(id, ignoreCase = true) } ?: QUEUED
    }
}

enum class SpeedProfile(val id: String, val labelFr: String) {
    NORMAL("normal", "Normal 1.0x"),
    SLOW_MO("slow_mo", "Ralenti 0.5x"),
    SPEED_RAMP("speed_ramp", "Speed Ramp"),
    RAMP_SLOW_IN("ramp_slow_in", "Ralentissement progressif"),
    RAMP_FAST_OUT("ramp_fast_out", "Accélération progressive");

    companion object {
        fun fromIdStrict(id: String): SpeedProfile? =
            entries.firstOrNull { it.id.equals(id, ignoreCase = true) }

        fun fromId(id: String): SpeedProfile =
            fromIdStrict(id) ?: NORMAL
    }
}

enum class RhythmStyle(val id: String, val labelFr: String) {
    STEADY("steady", "Régulier"),
    PROGRESSIVE_BUILD("progressive_build", "Montée progressive"),
    DYNAMIC_ALTERNATING("dynamic_alternating", "Alternance dynamique"),
    BEAT_LOCKED("beat_locked", "Calé sur le rythme");

    companion object {
        fun fromIdStrict(id: String): RhythmStyle? =
            entries.firstOrNull { it.id.equals(id, ignoreCase = true) }

        fun fromId(id: String): RhythmStyle =
            fromIdStrict(id) ?: STEADY
    }
}

enum class ExportResolution(
    val shortEdgePx: Int,
    val labelFr: String
) {
    FULL_HD_1080P(1080, "1080p Full HD"),
    UHD_4K(2160, "4K Ultra HD");

    companion object {
        fun fromShortEdge(px: Int): ExportResolution =
            if (px >= 2160) UHD_4K else FULL_HD_1080P
    }
}

enum class SubjectPresenceState(val labelFr: String) {
    CENTERED("Sujet centré"),
    RULE_OF_THIRDS("Sujet sur point de force"),
    OFF_FRAME("Sujet décentré"),
    NOT_FOUND("Aucun sujet verrouillé")
}

enum class AnalysisConfidence(val id: String, val labelFr: String) {
    HIGH("high", "Confiance élevée"),
    LOW("low", "Analyse partielle"),
    INSUFFICIENT_DATA("insufficient_data", "Analyse insuffisante");

    companion object {
        fun fromId(id: String): AnalysisConfidence =
            entries.firstOrNull { it.id.equals(id, ignoreCase = true) } ?: HIGH
    }
}

enum class ShotRecommendation(val labelFr: String, val adviceFr: String) {
    GOOD_TAKE(
        labelFr = "Prise conforme",
        adviceFr = "Cadrage, mouvement et exposition conformes au plan"
    ),
    RETAKE_SUBJECT_MISSING(
        labelFr = "Sujet peu visible",
        adviceFr = "Le sujet n'était pas assez présent dans la zone de cadrage : envisagez une nouvelle prise"
    ),
    RETAKE_MOVEMENT_MISMATCH(
        labelFr = "Mouvement inadapté",
        adviceFr = "Le mouvement mesuré contredit la consigne du plan : refaites une prise plus fidèle au guide"
    ),
    RETAKE_SHAKY(
        labelFr = "Prise instable",
        adviceFr = "Des secousses excessives ont été détectées : refaites une prise en gardant les coudes serrés"
    ),
    RETAKE_EXPOSURE_BLUR(
        labelFr = "Exposition / Netteté faible",
        adviceFr = "Sous-exposition ou flou détecté pendant l'enregistrement : vérifiez la mise au point avant de reprendre"
    ),
    INSUFFICIENT_DATA(
        labelFr = "Analyse insuffisante",
        adviceFr = "Données insuffisantes pour évaluer automatiquement cette prise — vérifiez-la en lecture"
    )
}
