package com.shortfilm.core.designsystem.audio

import android.content.Context
import android.media.MediaPlayer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext

class AssetAudioController(private val context: Context) {
    private var mediaPlayer: MediaPlayer? = null
    var playingAssetPath by mutableStateOf<String?>(null)
        private set

    fun toggle(assetPath: String) {
        if (playingAssetPath == assetPath) {
            stop()
            return
        }
        stop()
        runCatching {
            val afd = context.assets.openFd(assetPath)
            val player = MediaPlayer().apply {
                setDataSource(afd.fileDescriptor, afd.startOffset, afd.length)
                afd.close()
                isLooping = true
                prepare()
                start()
            }
            mediaPlayer = player
            playingAssetPath = assetPath
        }.onFailure {
            stop()
        }
    }

    fun stop() {
        runCatching {
            mediaPlayer?.stop()
        }
        runCatching {
            mediaPlayer?.release()
        }
        mediaPlayer = null
        playingAssetPath = null
    }
}

@Composable
fun rememberAssetAudioController(): AssetAudioController {
    val context = LocalContext.current
    val controller = remember(context) { AssetAudioController(context.applicationContext) }
    DisposableEffect(controller) {
        onDispose { controller.stop() }
    }
    return controller
}
