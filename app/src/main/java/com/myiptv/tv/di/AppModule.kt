package com.myiptv.tv.di

import com.myiptv.tv.BuildConfig
import com.myiptv.tv.core.log.SafeLog
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import okhttp3.ConnectionPool
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit
import javax.inject.Qualifier
import javax.inject.Singleton

/** Scope applicatif : survit aux écrans (rafraîchissements, sauvegardes de position…). */
@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class ApplicationScope

object HttpConfig {
    const val USER_AGENT = "MyIPTV/0.1 (Linux; Android TV)"
}

@Module
@InstallIn(SingletonComponent::class)
object AppModule {

    @Provides
    @Singleton
    @ApplicationScope
    fun provideApplicationScope(): CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    @Provides
    @Singleton
    fun provideOkHttpClient(): OkHttpClient {
        val userAgent = Interceptor { chain ->
            val request = chain.request()
            val builder = request.newBuilder()
            if (request.header("User-Agent") == null) builder.header("User-Agent", HttpConfig.USER_AGENT)
            chain.proceed(builder.build())
        }
        val builder = OkHttpClient.Builder()
            .connectTimeout(12, TimeUnit.SECONDS)
            .readTimeout(45, TimeUnit.SECONDS)
            .writeTimeout(20, TimeUnit.SECONDS)
            .connectionPool(ConnectionPool(4, 2, TimeUnit.MINUTES))
            .retryOnConnectionFailure(true)
            .followRedirects(true)
            .followSslRedirects(true)
            .addInterceptor(userAgent)
        if (BuildConfig.DEBUG) {
            // Journal réseau minimal : l'URL passe TOUJOURS par le nettoyage des identifiants.
            builder.addInterceptor { chain ->
                val request = chain.request()
                val start = System.nanoTime()
                val response = chain.proceed(request)
                val ms = (System.nanoTime() - start) / 1_000_000
                SafeLog.d("Http", "${request.method} ${request.url} -> ${response.code} (${ms} ms)")
                response
            }
        }
        return builder.build()
    }
}
