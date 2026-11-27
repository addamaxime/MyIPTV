package com.myiptv.tv.core.log

import androidx.annotation.OptIn
import androidx.media3.common.util.Log
import androidx.media3.common.util.UnstableApi
import com.myiptv.tv.BuildConfig

/**
 * Redirige les journaux internes de Media3/ExoPlayer vers [SafeLog] : les URLs de lecture
 * (qui contiennent identifiant et mot de passe) sont ainsi nettoyées, y compris dans les erreurs.
 */
@OptIn(markerClass = [UnstableApi::class])
object Media3LogBridge {

    fun install() {
        Log.setLogLevel(if (BuildConfig.DEBUG) Log.LOG_LEVEL_ALL else Log.LOG_LEVEL_WARNING)
        Log.setLogger(object : Log.Logger {
            override fun d(tag: String, message: String, throwable: Throwable?) = SafeLog.d(tag, message, throwable)
            override fun i(tag: String, message: String, throwable: Throwable?) = SafeLog.i(tag, message, throwable)
            override fun w(tag: String, message: String, throwable: Throwable?) = SafeLog.w(tag, message, throwable)
            override fun e(tag: String, message: String, throwable: Throwable?) = SafeLog.e(tag, message, throwable)
        })
    }
}
