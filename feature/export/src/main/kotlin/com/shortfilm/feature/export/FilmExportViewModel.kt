package com.shortfilm.feature.export

import android.content.Context
import android.net.Uri
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import com.shortfilm.domain.model.ColorGradingProfile
import com.shortfilm.engine.renderer.ActiveRenderState
import com.shortfilm.engine.renderer.FilmRenderEngine
import com.shortfilm.engine.renderer.FilmRenderForegroundService
import com.shortfilm.engine.renderer.RenderRequestOptions
import com.shortfilm.engine.renderer.RenderRequestOptionsCodec
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.StateFlow
import javax.inject.Inject

@HiltViewModel
class FilmExportViewModel @Inject constructor(
    @ApplicationContext private val appContext: Context,
    savedStateHandle: SavedStateHandle,
    private val renderEngine: FilmRenderEngine
) : ViewModel() {

    val projectId: String = checkNotNull(savedStateHandle["projectId"])
    private val encodedOptionsArg: String? = savedStateHandle["options"]
    private val colorGradingArg: String? = savedStateHandle["grading"]
    private val keepAudioArg: Boolean = savedStateHandle["keepAudio"] ?: false
    private val showTitleArg: Boolean = savedStateHandle["showTitle"] ?: true
    private val shortEdgeArg: Int = savedStateHandle["shortEdge"] ?: 1080
    private val multiVersionArg: Boolean = savedStateHandle["multiVersion"] ?: false
    private val speedsArg: String? = savedStateHandle["speeds"]

    val renderState: StateFlow<ActiveRenderState> = renderEngine.renderState

    private var hasAutoStarted = false

    fun startExportIfNeeded() {
        if (hasAutoStarted) return
        hasAutoStarted = true
        renderEngine.resetIfFinished()
        launchForegroundRender()
    }

    fun retryExport() {
        renderEngine.resetIfFinished()
        launchForegroundRender()
    }

    fun cancelExport() {
        renderEngine.cancelActiveRender()
    }

    private fun resolveRequestOptions(): RenderRequestOptions {
        val rawOptions = encodedOptionsArg?.takeIf { it.isNotBlank() }?.let { Uri.decode(it) }
        if (!rawOptions.isNullOrBlank()) {
            return RenderRequestOptionsCodec.decodeOrDefault(rawOptions)
        }
        return RenderRequestOptions(
            colorGradingOverride = colorGradingArg?.takeIf { it.isNotBlank() }
                ?.let(ColorGradingProfile::fromId),
            speedOverridesByShotId = FilmRenderForegroundService.decodeSpeedOverrides(speedsArg),
            keepOriginalAudio = keepAudioArg,
            showOpeningTitle = showTitleArg,
            shortEdgePx = shortEdgeArg,
            multiVersion = multiVersionArg
        )
    }

    private fun launchForegroundRender() {
        FilmRenderForegroundService.launchRender(
            context = appContext,
            projectId = projectId,
            options = resolveRequestOptions()
        )
    }
}
