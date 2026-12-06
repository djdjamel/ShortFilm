package com.shortfilm.core.camera

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class GuidedCameraBindingRecoveryTest {

    private data class FakeUseCase(val label: String)
    private data class FakeCamera(val id: String)

    private class FakeCameraBinder(
        private val shouldFailBind: (List<FakeUseCase>) -> Boolean = { false }
    ) : CameraBinderPort<FakeCamera, FakeUseCase> {
        val activeUseCases = linkedSetOf<FakeUseCase>()
        val unbindCalls = mutableListOf<List<FakeUseCase>>()
        val bindCalls = mutableListOf<List<FakeUseCase>>()
        var bindCounter = 0

        override fun unbind(useCases: List<FakeUseCase>) {
            unbindCalls += useCases
            activeUseCases.removeAll(useCases.toSet())
        }

        override fun bind(useCases: List<FakeUseCase>): FakeCamera {
            bindCalls += useCases
            if (shouldFailBind(useCases)) {
                throw IllegalStateException("Simulated CameraX bind failure for ${useCases.map { it.label }}")
            }
            activeUseCases.addAll(useCases)
            bindCounter++
            return FakeCamera("cam-$bindCounter")
        }
    }

    @Test
    fun `primary binding failure recovers cleanly with conservative fallback without touching external UseCases`() {
        val externalUseCase = FakeUseCase("external-ar-overlay")
        val binder = FakeCameraBinder(
            shouldFailBind = { cases -> cases.any { it.label.contains("4k") } }
        )
        binder.activeUseCases.add(externalUseCase)

        val coordinator = CameraBindingCoordinator<BoundCameraSpec, FakeCamera, FakeUseCase>()
        val primarySpec = BoundCameraSpec(useFrontCamera = false, prefer4K = true, enableVideoStabilization = true)
        val fallbackSpec = BoundCameraSpec(useFrontCamera = false, prefer4K = false, enableVideoStabilization = false)

        val cam = coordinator.bindWithTargetedRecovery(
            binder = binder,
            primarySpec = primarySpec,
            primaryBundleBuilder = {
                CoordinatorBundle(
                    preview = FakeUseCase("preview-primary"),
                    videoCapture = FakeUseCase("video-4k-primary"),
                    imageAnalysis = FakeUseCase("analysis-primary")
                )
            },
            fallbackSpec = fallbackSpec,
            fallbackBundleBuilder = {
                CoordinatorBundle(
                    preview = FakeUseCase("preview-fallback"),
                    videoCapture = FakeUseCase("video-1080p-fallback"),
                    imageAnalysis = FakeUseCase("analysis-fallback")
                )
            }
        )

        assertTrue(externalUseCase in binder.activeUseCases)
        assertEquals(
            setOf("external-ar-overlay", "preview-fallback", "video-1080p-fallback", "analysis-fallback"),
            binder.activeUseCases.map { it.label }.toSet()
        )
        assertTrue(binder.unbindCalls.any { calls -> calls.any { it.label == "video-4k-primary" } })
        assertSame(cam, coordinator.activeCamera)
        assertEquals(fallbackSpec, coordinator.activeBoundSpec)
        assertEquals("preview-fallback", coordinator.previewUseCase?.label)
        assertEquals("video-1080p-fallback", coordinator.videoCaptureUseCase?.label)
        assertEquals("analysis-fallback", coordinator.imageAnalysisUseCase?.label)
    }

    @Test
    fun `total binding failure leaves zero stale references and preserves external UseCases`() {
        val externalUseCase = FakeUseCase("external-persistent")
        val binder = FakeCameraBinder(shouldFailBind = { cases -> cases.any { it.label.contains("fail") } })
        binder.activeUseCases.add(externalUseCase)

        val coordinator = CameraBindingCoordinator<BoundCameraSpec, FakeCamera, FakeUseCase>()
        val healthySpec = BoundCameraSpec(useFrontCamera = false, prefer4K = false, enableVideoStabilization = false)
        coordinator.bindWithTargetedRecovery(
            binder = binder,
            primarySpec = healthySpec,
            primaryBundleBuilder = {
                CoordinatorBundle(
                    preview = FakeUseCase("preview-initial"),
                    videoCapture = FakeUseCase("video-initial"),
                    imageAnalysis = FakeUseCase("analysis-initial")
                )
            }
        )
        assertNotNull(coordinator.activeBoundSpec)

        val brokenSpec = BoundCameraSpec(useFrontCamera = true, prefer4K = true, enableVideoStabilization = true)
        var failureThrown: Throwable? = null
        try {
            coordinator.bindWithTargetedRecovery(
                binder = binder,
                primarySpec = brokenSpec,
                primaryBundleBuilder = {
                    CoordinatorBundle(
                        preview = FakeUseCase("preview-fail-1"),
                        videoCapture = FakeUseCase("video-fail-1"),
                        imageAnalysis = FakeUseCase("analysis-fail-1")
                    )
                },
                fallbackSpec = brokenSpec.copy(prefer4K = false),
                fallbackBundleBuilder = {
                    CoordinatorBundle(
                        preview = FakeUseCase("preview-fail-2"),
                        videoCapture = FakeUseCase("video-fail-2"),
                        imageAnalysis = FakeUseCase("analysis-fail-2")
                    )
                }
            )
        } catch (t: Throwable) {
            failureThrown = t
        }

        assertNotNull(failureThrown)
        assertNull(coordinator.activeBoundSpec)
        assertNull(coordinator.activeCamera)
        assertNull(coordinator.previewUseCase)
        assertNull(coordinator.videoCaptureUseCase)
        assertNull(coordinator.imageAnalysisUseCase)
        assertEquals(setOf(externalUseCase), binder.activeUseCases)
    }

    @Test
    fun `selective video rebind failure cleans owned UseCases so subsequent full bind starts clean`() {
        val externalUseCase = FakeUseCase("external-companion")
        val binder = FakeCameraBinder(
            shouldFailBind = { cases -> cases.size == 1 && cases.first().label == "video-selective-bad" }
        )
        binder.activeUseCases.add(externalUseCase)

        val coordinator = CameraBindingCoordinator<BoundCameraSpec, FakeCamera, FakeUseCase>()
        val initialSpec = BoundCameraSpec(useFrontCamera = false, prefer4K = false, enableVideoStabilization = false)
        coordinator.bindWithTargetedRecovery(
            binder = binder,
            primarySpec = initialSpec,
            primaryBundleBuilder = {
                CoordinatorBundle(
                    preview = FakeUseCase("preview-1"),
                    videoCapture = FakeUseCase("video-1"),
                    imageAnalysis = FakeUseCase("analysis-1")
                )
            }
        )

        val selectiveCam = coordinator.trySelectiveVideoRebind(
            binder = binder,
            targetSpec = initialSpec.copy(prefer4K = true),
            replacementVideo = FakeUseCase("video-selective-bad")
        )
        assertNull(selectiveCam)
        assertNull(coordinator.activeBoundSpec)
        assertNull(coordinator.activeCamera)
        assertNull(coordinator.previewUseCase)
        assertNull(coordinator.videoCaptureUseCase)
        assertNull(coordinator.imageAnalysisUseCase)
        assertEquals(setOf(externalUseCase), binder.activeUseCases)
    }

    @Test
    fun `lens switch and lifecycle stop resume keep external UseCases bound and restore consistent state`() {
        val externalUseCase = FakeUseCase("external-widget")
        val binder = FakeCameraBinder()
        binder.activeUseCases.add(externalUseCase)

        val coordinator = CameraBindingCoordinator<BoundCameraSpec, FakeCamera, FakeUseCase>()
        val backSpec = BoundCameraSpec(useFrontCamera = false, prefer4K = true, enableVideoStabilization = true)
        coordinator.bindWithTargetedRecovery(
            binder = binder,
            primarySpec = backSpec,
            primaryBundleBuilder = {
                CoordinatorBundle(
                    preview = FakeUseCase("preview-back"),
                    videoCapture = FakeUseCase("video-back"),
                    imageAnalysis = FakeUseCase("analysis-back")
                )
            }
        )
        assertTrue(coordinator.isBoundTo(backSpec))

        val frontSpec = BoundCameraSpec(useFrontCamera = true, prefer4K = false, enableVideoStabilization = false)
        coordinator.bindWithTargetedRecovery(
            binder = binder,
            primarySpec = frontSpec,
            primaryBundleBuilder = {
                CoordinatorBundle(
                    preview = FakeUseCase("preview-front"),
                    videoCapture = FakeUseCase("video-front"),
                    imageAnalysis = FakeUseCase("analysis-front")
                )
            }
        )
        assertTrue(coordinator.isBoundTo(frontSpec))
        assertEquals(
            setOf("external-widget", "preview-front", "video-front", "analysis-front"),
            binder.activeUseCases.map { it.label }.toSet()
        )

        coordinator.unbindOwned(binder)
        assertNull(coordinator.activeBoundSpec)
        assertNull(coordinator.activeCamera)
        assertNull(coordinator.previewUseCase)
        assertNull(coordinator.videoCaptureUseCase)
        assertNull(coordinator.imageAnalysisUseCase)
        assertEquals(setOf(externalUseCase), binder.activeUseCases)

        coordinator.bindWithTargetedRecovery(
            binder = binder,
            primarySpec = frontSpec,
            primaryBundleBuilder = {
                CoordinatorBundle(
                    preview = FakeUseCase("preview-resumed"),
                    videoCapture = FakeUseCase("video-resumed"),
                    imageAnalysis = FakeUseCase("analysis-resumed")
                )
            }
        )
        assertTrue(coordinator.isBoundTo(frontSpec))
        assertEquals(
            setOf("external-widget", "preview-resumed", "video-resumed", "analysis-resumed"),
            binder.activeUseCases.map { it.label }.toSet()
        )
    }

    @Test
    fun `GuidedCameraSessionController source no longer invokes unbindAll`() {
        val candidates = listOf(
            File("src/main/kotlin/com/shortfilm/core/camera/GuidedCameraSessionController.kt"),
            File("core/camera/src/main/kotlin/com/shortfilm/core/camera/GuidedCameraSessionController.kt")
        )
        val controllerFile = candidates.firstOrNull { it.isFile }
        if (controllerFile != null) {
            val content = controllerFile.readText()
            assertFalse(
                "GuidedCameraSessionController must not call unbindAll()",
                content.contains("unbindAll(")
            )
        }
    }
}
