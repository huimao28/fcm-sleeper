package com.huimaotech.fcmsleeper.data

import android.util.Log
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Process-wide single-flight catalog. Concurrent callers share one load. */
class SingleFlightCache<T> {
    private val mutex = Mutex()
    @Volatile private var value: T? = null
    private var loading: CompletableDeferred<T>? = null

    suspend fun getOrLoad(force: Boolean = false, loader: suspend () -> T): T {
        if (!force) value?.let { return it }
        var owner = false
        val flight = mutex.withLock {
            if (!force) value?.let { return it }
            loading ?: CompletableDeferred<T>().also { loading = it; owner = true }
        }
        if (!owner) return flight.await()
        return try {
            val loaded = loader()
            mutex.withLock { value = loaded; loading = null }
            flight.complete(loaded)
            loaded
        } catch (t: Throwable) {
            mutex.withLock { loading = null }
            flight.completeExceptionally(t)
            throw t
        }
    }

    suspend fun invalidate() = mutex.withLock { value = null }
    fun current(): T? = value
}

object AppCatalogCache {
    private val cache = SingleFlightCache<AppLoadResult>()
    @Volatile var scanCount: Int = 0
        private set
    fun current(): List<ManagedApp> = cache.current()?.apps.orEmpty()
    suspend fun load(force: Boolean = false, loader: suspend () -> AppLoadResult): AppLoadResult =
        cache.getOrLoad(force) {
            scanCount += 1
            Log.d("AppCatalogCache", "installed package scan #$scanCount")
            loader()
        }
    suspend fun invalidate() = cache.invalidate()
}
