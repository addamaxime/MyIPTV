package com.myiptv.tv.core.log

import android.util.Log
import com.myiptv.tv.BuildConfig

/**
 * Seul point d'entrée pour journaliser dans l'application.
 * Tous les messages et toutes les exceptions passent par [LogSanitizer] ;
 * les exceptions ne sont jamais transmises brutes à [Log] (leurs messages contiennent des URLs).
 */
object SafeLog {

    fun d(tag: String, message: String, throwable: Throwable? = null) {
        if (BuildConfig.DEBUG) Log.d(tag, format(message, throwable))
    }

    fun i(tag: String, message: String, throwable: Throwable? = null) {
        if (BuildConfig.DEBUG) Log.i(tag, format(message, throwable))
    }

    fun w(tag: String, message: String, throwable: Throwable? = null) {
        Log.w(tag, format(message, throwable))
    }

    fun e(tag: String, message: String, throwable: Throwable? = null) {
        Log.e(tag, format(message, throwable))
    }

    private fun format(message: String, throwable: Throwable?): String {
        val base = LogSanitizer.sanitize(message)
        return if (throwable == null) base else "$base | ${LogSanitizer.describe(throwable)}"
    }
}
