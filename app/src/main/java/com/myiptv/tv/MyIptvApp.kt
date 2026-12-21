package com.myiptv.tv

import android.app.Application
import android.os.StrictMode
import android.util.Log
import androidx.hilt.work.HiltWorkerFactory
import androidx.work.Configuration
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.disk.DiskCache
import coil.memory.MemoryCache
import com.myiptv.tv.core.log.Media3LogBridge
import com.myiptv.tv.data.fake.DemoXtreamServer
import com.myiptv.tv.data.work.RefreshScheduler
import dagger.hilt.android.HiltAndroidApp
import okhttp3.Dispatcher
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit
import javax.inject.Inject

@HiltAndroidApp
class MyIptvApp : Application(), Configuration.Provider, ImageLoaderFactory {

    @Inject
    lateinit var workerFactory: HiltWorkerFactory

    @Inject
    lateinit var okHttpClient: OkHttpClient

    @Inject
    lateinit var refreshScheduler: RefreshScheduler

    @Inject
    lateinit var demoServer: DemoXtreamServer

    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder()
            .setWorkerFactory(workerFactory)
            .setMinimumLoggingLevel(if (BuildConfig.DEBUG) Log.INFO else Log.ERROR)
            .build()

    override fun onCreate() {
        if (BuildConfig.DEBUG) enableStrictMode()
        super.onCreate()
        Media3LogBridge.install()
        refreshScheduler.scheduleDaily()
        // Faux serveur Xtream local (127.0.0.1) pour le « compte de démo » des builds debug.
        if (BuildConfig.DEBUG) demoServer.start()
    }

    private fun enableStrictMode() {
        StrictMode.setThreadPolicy(
            StrictMode.ThreadPolicy.Builder()
                .detectDiskReads()
                .detectDiskWrites()
                .detectNetwork()
                .penaltyLog()
                .build(),
        )
        StrictMode.setVmPolicy(
            StrictMode.VmPolicy.Builder()
                .detectLeakedClosableObjects()
                .detectLeakedSqlLiteObjects()
                .penaltyLog()
                .build(),
        )
    }

    /** Coil : cache disque 100 Mo, cache mémoire limité (1 Go de RAM sur le Fire Stick), RGB565 autorisé. */
    override fun newImageLoader(): ImageLoader = ImageLoader.Builder(this)
        // File d'attente séparée : des logos lents ne doivent pas retarder le guide (5 requêtes à la fois par serveur).
        .okHttpClient { okHttpClient.newBuilder().dispatcher(Dispatcher()).readTimeout(15, TimeUnit.SECONDS).build() }
        .memoryCache { MemoryCache.Builder(this).maxSizePercent(0.15).build() }
        .diskCache {
            DiskCache.Builder()
                .directory(cacheDir.resolve("image_cache"))
                .maxSizeBytes(100L * 1024 * 1024)
                .build()
        }
        .respectCacheHeaders(false)
        .allowRgb565(true)
        .crossfade(false)
        .build()
}
