package com.ngareader.ui.common

import android.content.Context
import coil.ImageLoader
import coil.annotation.ExperimentalCoilApi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.CookieJar
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

/**
 * Coil image loader used by the reader.
 *
 * It deliberately uses its own [OkHttpClient] with [CookieJar.NO_COOKIES]. The NGA
 * cookie header is only added by the API client for NGA hosts; images must never
 * receive it. There is no shared cookie jar or interceptor between the two clients.
 */
object ReaderImageLoader {

    @Volatile
    private var instance: ImageLoader? = null

    fun get(context: Context): ImageLoader =
        instance ?: synchronized(this) {
            instance ?: build(context.applicationContext).also { instance = it }
        }

    @OptIn(ExperimentalCoilApi::class)
    suspend fun clearCache(context: Context) = withContext(Dispatchers.IO) {
        val loader = get(context)
        loader.memoryCache?.clear()
        loader.diskCache?.clear()
        Unit
    }

    private fun build(context: Context): ImageLoader {
        val client = OkHttpClient.Builder()
            .cookieJar(CookieJar.NO_COOKIES)
            .followRedirects(true)
            .followSslRedirects(false)
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .callTimeout(30, TimeUnit.SECONDS)
            .build()

        return ImageLoader.Builder(context)
            .okHttpClient(client)
            .crossfade(true)
            .build()
    }
}
