package com.myiptv.tv

import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.Tracks
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.myiptv.tv.player.PlaybackLanguages.SUBTITLES_AUTO
import com.myiptv.tv.player.PlaybackLanguages.SUBTITLES_OFF
import com.myiptv.tv.player.TrackChoice
import com.myiptv.tv.player.TrackPreferences
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/** Pistes choisies par ExoPlayer sur un vrai fichier : audio anglais (défaut) et français, sous-titres français et allemands. */
@OptIn(UnstableApi::class)
@RunWith(AndroidJUnit4::class)
class TrackPreferencesTest {

    private val instrumentation = InstrumentationRegistry.getInstrumentation()

    /** Langues « audio / sous-titres » sélectionnées une fois la lecture prête. */
    private fun selected(preferences: TrackPreferences): String {
        val file = File(instrumentation.targetContext.cacheDir, "multilingue.mkv")
        instrumentation.context.assets.open("multilingue.mkv").use { input -> file.outputStream().use { input.copyTo(it) } }
        lateinit var player: ExoPlayer
        instrumentation.runOnMainSync {
            player = ExoPlayer.Builder(instrumentation.targetContext).build()
            player.addListener(object : Player.Listener {
                override fun onTracksChanged(tracks: Tracks) = preferences.updateAutoSubtitles(player, tracks)
            })
            preferences.applyTo(player, isLive = false)
            player.setMediaItem(MediaItem.fromUri(Uri.fromFile(file)))
            player.prepare()
        }
        try {
            var state = Player.STATE_IDLE
            val deadline = System.currentTimeMillis() + 5_000
            while (state != Player.STATE_READY && System.currentTimeMillis() < deadline) {
                Thread.sleep(50)
                instrumentation.runOnMainSync { state = player.playbackState }
            }
            assertEquals(Player.STATE_READY, state)
            Thread.sleep(200)
            var result = ""
            instrumentation.runOnMainSync {
                fun language(type: Int) = player.currentTracks.groups.firstOrNull { it.type == type && it.isSelected }?.getTrackFormat(0)?.language
                result = "${language(C.TRACK_TYPE_AUDIO)} / ${language(C.TRACK_TYPE_TEXT)}"
            }
            return result
        } finally {
            instrumentation.runOnMainSync { player.release() }
            file.delete()
        }
    }

    @Test
    fun languePrefereeSansSousTitresInutiles() = assertEquals("fr / null", selected(TrackPreferences("fr", SUBTITLES_AUTO)))

    @Test
    fun sousTitresAutoSiAudioAbsent() = assertEquals("en / de", selected(TrackPreferences("de", SUBTITLES_AUTO)))

    @Test
    fun sousTitresDesactives() = assertEquals("en / null", selected(TrackPreferences("de", SUBTITLES_OFF)))

    @Test
    fun sousTitresToujours() = assertEquals("fr / fr", selected(TrackPreferences("fr", "fr")))

    @Test
    fun choixDeLaSeriePrioritaire() =
        assertEquals("en / fr", selected(TrackPreferences("fr", SUBTITLES_AUTO, TrackChoice(audio = "en"))))
}