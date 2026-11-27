package com.myiptv.tv.player

import android.content.Context
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import com.myiptv.tv.di.HttpConfig
import com.myiptv.tv.domain.model.BufferProfile
import dagger.hilt.android.qualifiers.ApplicationContext
import okhttp3.OkHttpClient
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Détient l'**unique** instance d'ExoPlayer de l'application (réutilisée entre les chaînes).
 * Elle est libérée quand le lecteur passe en arrière-plan et recréée au retour.
 * Doit être utilisé sur le thread principal.
 */
@Singleton
class PlayerController @Inject constructor(
    @ApplicationContext private val context: Context,
    private val okHttpClient: OkHttpClient,
) {
    private var player: ExoPlayer? = null
    private var profile: BufferProfile? = null

    @OptIn(markerClass = [UnstableApi::class])
    fun obtain(bufferProfile: BufferProfile): ExoPlayer {
        player?.let { existing ->
            if (profile == bufferProfile) return existing
            existing.release()
        }
        // Tampon de démarrage court : la lecture démarre dès ~0,5–1 s de données disponibles.
        val loadControl = DefaultLoadControl.Builder()
            .setBufferDurationsMs(
                bufferProfile.minBufferMs,
                bufferProfile.maxBufferMs,
                bufferProfile.playbackMs,
                bufferProfile.rebufferMs,
            )
            .setPrioritizeTimeOverSizeThresholds(true)
            .build()

        val dataSourceFactory = OkHttpDataSource.Factory(okHttpClient).setUserAgent(HttpConfig.USER_AGENT)
        val mediaSourceFactory = DefaultMediaSourceFactory(context).setDataSourceFactory(dataSourceFactory)
        val renderersFactory = DefaultRenderersFactory(context)
            .setEnableDecoderFallback(true)
            .setExtensionRendererMode(DefaultRenderersFactory.EXTENSION_RENDERER_MODE_OFF)

        val created = ExoPlayer.Builder(context, renderersFactory)
            .setLoadControl(loadControl)
            .setMediaSourceFactory(mediaSourceFactory)
            .setHandleAudioBecomingNoisy(true)
            .build()
        created.setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(C.USAGE_MEDIA)
                .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
                .build(),
            true,
        )
        player = created
        profile = bufferProfile
        return created
    }

    fun release() {
        player?.release()
        player = null
        profile = null
    }
}
