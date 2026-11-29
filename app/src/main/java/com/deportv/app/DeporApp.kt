package com.deportv.app

import android.app.Application
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.disk.DiskCache
import coil.memory.MemoryCache
import coil.request.CachePolicy
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

/**
 * Cargador de imágenes afinado para la Mi Box (poca RAM y GPU justa):
 *  - Los logos se guardan en disco y se ignoran las cabeceras "no-cache" de los servidores IPTV,
 *    así no se vuelven a descargar cada vez que aparecen en pantalla.
 *  - Se decodifican en RGB565 (la mitad de memoria) y sin fundido.
 */
class DeporApp : Application(), ImageLoaderFactory {
    override fun onCreate() {
        super.onCreate()
        CrashLog.install(this)
    }

    override fun newImageLoader(): ImageLoader = ImageLoader.Builder(this)
        .okHttpClient {
            OkHttpClient.Builder().connectTimeout(10, TimeUnit.SECONDS).readTimeout(15, TimeUnit.SECONDS).build()
        }
        .memoryCache { MemoryCache.Builder(this).maxSizePercent(0.20).build() }
        .diskCache { DiskCache.Builder().directory(cacheDir.resolve("logos")).maxSizeBytes(80L * 1024 * 1024).build() }
        .respectCacheHeaders(false)
        .diskCachePolicy(CachePolicy.ENABLED)
        .memoryCachePolicy(CachePolicy.ENABLED)
        .allowRgb565(true)
        .crossfade(false)
        .build()
}
