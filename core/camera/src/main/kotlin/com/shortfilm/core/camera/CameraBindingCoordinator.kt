package com.shortfilm.core.camera

/**
 * Port minimal d'accès au provider CameraX pour l'attachement et le détachement ciblé des UseCases.
 * N'expose volontairement aucun `unbindAll()` afin de garantir qu'aucun UseCase externe n'est touché.
 */
internal interface CameraBinderPort<C : Any, U : Any> {
    fun unbind(useCases: List<U>)
    fun bind(useCases: List<U>): C
}

internal data class CoordinatorBundle<U : Any>(
    val preview: U,
    val videoCapture: U,
    val imageAnalysis: U?
) {
    fun toArrayList(): List<U> = listOfNotNull(preview, videoCapture, imageAnalysis)
}

/**
 * Coordonnateur déterministe de cycle de vie et de récupération ciblée des UseCases CameraX.
 * Garantit l'absence de références obsolètes (`activeBoundSpec`, `activeCamera`, `previewUseCase`,
 * `videoCaptureUseCase`, `imageAnalysisUseCase`) après un échec partiel ou total de binding.
 */
internal class CameraBindingCoordinator<S : Any, C : Any, U : Any> {

    var activeCamera: C? = null
        private set
    var previewUseCase: U? = null
        private set
    var videoCaptureUseCase: U? = null
        private set
    var imageAnalysisUseCase: U? = null
        private set
    var activeBoundSpec: S? = null
        private set

    fun isBoundTo(spec: S): Boolean =
        activeBoundSpec == spec &&
            activeCamera != null &&
            previewUseCase != null &&
            videoCaptureUseCase != null &&
            imageAnalysisUseCase != null

    fun ownedUseCases(): List<U> =
        listOfNotNull(previewUseCase, videoCaptureUseCase, imageAnalysisUseCase)

    fun unbindOwned(binder: CameraBinderPort<C, U>) {
        val owned = ownedUseCases()
        clearState()
        if (owned.isNotEmpty()) {
            safeUnbind(binder, owned)
        }
    }

    /**
     * Tente un re-binding sélectif du seul `videoCapture` sans ré-initialiser Preview ni ImageAnalysis.
     * En cas d'échec, détache proprement tous les UseCases détenus par le contrôleur avant de
     * basculer sur un cycle complet, sans laisser d'état partiel ou obsolète.
     */
    fun trySelectiveVideoRebind(
        binder: CameraBinderPort<C, U>,
        targetSpec: S,
        replacementVideo: U
    ): C? {
        val previousVideo = videoCaptureUseCase
        if (previousVideo != null) {
            safeUnbind(binder, listOf(previousVideo))
        }
        return try {
            val camera = binder.bind(listOf(replacementVideo))
            videoCaptureUseCase = replacementVideo
            activeCamera = camera
            activeBoundSpec = targetSpec
            camera
        } catch (_: Throwable) {
            safeUnbind(binder, listOfNotNull(replacementVideo, previewUseCase, imageAnalysisUseCase))
            clearState()
            null
        }
    }

    /**
     * Détache les UseCases possédés par ce contrôleur, puis tente un binding complet avec [primarySpec]
     * et [primaryBundleBuilder]. Si le premier essai échoue, nettoie uniquement les UseCases candidats
     * créés pour cet essai et tente une configuration de secours ([fallbackSpec], [fallbackBundleBuilder]).
     *
     * Si la récupération échoue également, toutes les références internes sont remises à `null`.
     */
    fun bindWithTargetedRecovery(
        binder: CameraBinderPort<C, U>,
        primarySpec: S,
        primaryBundleBuilder: () -> CoordinatorBundle<U>,
        fallbackSpec: S? = null,
        fallbackBundleBuilder: (() -> CoordinatorBundle<U>)? = null
    ): C {
        unbindOwned(binder)

        val primaryBundle = primaryBundleBuilder()
        val primaryFailure: Throwable = try {
            val camera = binder.bind(primaryBundle.toArrayList())
            commitBoundState(primarySpec, camera, primaryBundle)
            return camera
        } catch (t: Throwable) {
            safeUnbind(binder, primaryBundle.toArrayList())
            clearState()
            t
        }

        if (fallbackSpec != null && fallbackBundleBuilder != null) {
            val fallbackBundle = fallbackBundleBuilder()
            return try {
                val camera = binder.bind(fallbackBundle.toArrayList())
                commitBoundState(fallbackSpec, camera, fallbackBundle)
                camera
            } catch (fallbackFailure: Throwable) {
                safeUnbind(binder, fallbackBundle.toArrayList())
                clearState()
                fallbackFailure.addSuppressed(primaryFailure)
                throw fallbackFailure
            }
        }

        throw primaryFailure
    }

    private fun commitBoundState(spec: S, camera: C, bundle: CoordinatorBundle<U>) {
        previewUseCase = bundle.preview
        videoCaptureUseCase = bundle.videoCapture
        imageAnalysisUseCase = bundle.imageAnalysis
        activeCamera = camera
        activeBoundSpec = spec
    }

    private fun clearState() {
        previewUseCase = null
        videoCaptureUseCase = null
        imageAnalysisUseCase = null
        activeCamera = null
        activeBoundSpec = null
    }

    private fun safeUnbind(binder: CameraBinderPort<C, U>, useCases: List<U>) {
        val unique = useCases.distinct()
        if (unique.isEmpty()) return
        runCatching {
            binder.unbind(unique)
        }
    }
}
