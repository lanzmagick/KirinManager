package com.lanzmagick.kirinmanager.data

import android.content.Context
import android.content.SharedPreferences
import com.lanzmagick.kirinmanager.patch.api.PatchCatalog
import com.lanzmagick.kirinmanager.patch.api.PatchSource
import com.lanzmagick.kirinmanager.patch.engine.PatchCatalogParser
import com.lanzmagick.kirinmanager.patch.engine.PatchSourceUrlValidator
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.URL
import java.nio.charset.StandardCharsets
import java.util.UUID
import javax.net.ssl.HttpsURLConnection

data class CachedPatchCatalog(
    val source: PatchSource,
    val catalog: PatchCatalog,
)

class PatchSourceException(
    message: String,
    cause: Throwable? = null,
) : IOException(message, cause)

/**
 * Stores user-selected catalog sources and their last valid metadata snapshot.
 * Network requests are HTTPS-only, host-allowlisted, time-limited, and size-limited.
 */
class PatchSourceRepository(context: Context) {
    private val preferences: SharedPreferences = context.applicationContext.getSharedPreferences(
        PREFERENCES_NAME,
        Context.MODE_PRIVATE,
    )

    fun getSources(): List<PatchSource> = synchronized(lock) {
        readSourcesLocked()
    }

    fun addSource(name: String, url: String): PatchSource {
        val cleanName = name.trim()
        val cleanUrl = url.trim()
        require(cleanName.isNotBlank()) { "Source name is required." }
        require(cleanName.length <= MAX_SOURCE_NAME_LENGTH) { "Source name is too long." }
        PatchSourceUrlValidator.validate(cleanUrl)?.let { throw IllegalArgumentException(it) }

        return synchronized(lock) {
            val current = readSourcesLocked()
            if (current.any { it.url.equals(cleanUrl, ignoreCase = true) }) {
                throw IllegalArgumentException("This catalog source is already added.")
            }

            val source = PatchSource(
                id = UUID.randomUUID().toString(),
                name = cleanName,
                url = cleanUrl,
            )
            writeSourcesLocked(current + source)
            source
        }
    }

    fun setSourceEnabled(sourceId: String, enabled: Boolean): Boolean = synchronized(lock) {
        val current = readSourcesLocked()
        if (current.none { it.id == sourceId }) return@synchronized false
        writeSourcesLocked(current.map { if (it.id == sourceId) it.copy(enabled = enabled) else it })
        true
    }

    fun removeSource(sourceId: String): Boolean = synchronized(lock) {
        val current = readSourcesLocked()
        if (current.none { it.id == sourceId }) return@synchronized false

        val signerPinKey = SharedPreferencesBundleSignerPinStore.storageKeyForSource(sourceId)
            ?: return@synchronized false
        preferences.edit()
            .putString(SOURCES_KEY, encodeSources(current.filterNot { it.id == sourceId }))
            .remove(cacheKey(sourceId))
            .remove(signerPinKey)
            .apply()
        true
    }

    fun loadCachedCatalogs(): List<CachedPatchCatalog> = synchronized(lock) {
        readSourcesLocked()
            .filter(PatchSource::enabled)
            .mapNotNull { source ->
                val rawCatalog = preferences.getString(cacheKey(source.id), null) ?: return@mapNotNull null
                val parsed = PatchCatalogParser.parse(rawCatalog)
                val catalog = parsed.catalog ?: return@mapNotNull null
                CachedPatchCatalog(source, catalog)
            }
    }

    suspend fun refreshSource(sourceId: String): CachedPatchCatalog = withContext(Dispatchers.IO) {
        val source = getSources().firstOrNull { it.id == sourceId }
            ?: throw PatchSourceException("Catalog source no longer exists.")
        if (!source.enabled) {
            throw PatchSourceException("Enable this catalog source before refreshing it.")
        }

        val rawCatalog = downloadCatalog(source.url)
        val parsed = PatchCatalogParser.parse(rawCatalog)
        val catalog = parsed.catalog ?: throw PatchSourceException(
            "Catalog validation failed: " + parsed.errors.joinToString("; "),
        )
        val fetchedAt = System.currentTimeMillis()
        val updatedSource = source.copy(lastFetchedAt = fetchedAt)

        synchronized(lock) {
            val latest = readSourcesLocked()
            if (latest.none { it.id == sourceId }) {
                throw PatchSourceException("Catalog source was removed during refresh.")
            }
            writeSourcesLocked(latest.map {
                if (it.id == sourceId) updatedSource else it
            })
            preferences.edit().putString(cacheKey(sourceId), rawCatalog).apply()
        }

        CachedPatchCatalog(updatedSource, catalog)
    }

    private fun downloadCatalog(sourceUrl: String): String {
        PatchSourceUrlValidator.validate(sourceUrl)?.let {
            throw PatchSourceException("Catalog URL rejected: $it")
        }

        val connection = try {
            URL(sourceUrl).openConnection() as? HttpsURLConnection
                ?: throw PatchSourceException("Catalog source must use HTTPS.")
        } catch (exception: Exception) {
            throw PatchSourceException("Could not open catalog source.", exception)
        }

        try {
            connection.instanceFollowRedirects = false
            connection.connectTimeout = CONNECT_TIMEOUT_MS
            connection.readTimeout = READ_TIMEOUT_MS
            connection.requestMethod = "GET"
            connection.setRequestProperty("Accept", "application/json")
            connection.setRequestProperty("User-Agent", USER_AGENT)

            val responseCode = connection.responseCode
            if (responseCode != HttpsURLConnection.HTTP_OK) {
                throw PatchSourceException("Catalog server returned HTTP $responseCode.")
            }
            if (connection.contentLengthLong > MAX_CATALOG_BYTES) {
                throw PatchSourceException("Catalog exceeds the 1 MiB download limit.")
            }

            val output = ByteArrayOutputStream()
            connection.inputStream.buffered().use { input ->
                val buffer = ByteArray(COPY_BUFFER_SIZE)
                var totalBytes = 0
                while (true) {
                    val count = input.read(buffer)
                    if (count < 0) break
                    totalBytes += count
                    if (totalBytes > MAX_CATALOG_BYTES) {
                        throw PatchSourceException("Catalog exceeds the 1 MiB download limit.")
                    }
                    output.write(buffer, 0, count)
                }
            }

            val bytes = output.toByteArray()
            if (bytes.isEmpty()) throw PatchSourceException("Catalog response is empty.")
            return String(bytes, StandardCharsets.UTF_8).removePrefix("\uFEFF")
        } catch (exception: PatchSourceException) {
            throw exception
        } catch (exception: Exception) {
            throw PatchSourceException("Catalog download failed: " + (exception.message ?: "network error"), exception)
        } finally {
            connection.disconnect()
        }
    }

    private fun readSourcesLocked(): List<PatchSource> {
        val raw = preferences.getString(SOURCES_KEY, "[]") ?: "[]"
        val array = runCatching { JSONArray(raw) }.getOrNull() ?: return emptyList()
        val sources = mutableListOf<PatchSource>()

        for (index in 0 until array.length()) {
            val item = array.optJSONObject(index) ?: continue
            val id = item.optString("id").trim()
            val name = item.optString("name").trim()
            val url = item.optString("url").trim()
            if (id.isBlank() || name.isBlank() || url.isBlank()) continue
            if (PatchSourceUrlValidator.validate(url) != null) continue

            val lastFetched = item.optLong("lastFetchedAt", 0L).takeIf { it > 0L }
            sources += PatchSource(
                id = id,
                name = name,
                url = url,
                enabled = item.optBoolean("enabled", true),
                lastFetchedAt = lastFetched,
            )
        }
        return sources.distinctBy(PatchSource::id)
    }

    private fun writeSourcesLocked(sources: List<PatchSource>) {
        preferences.edit().putString(SOURCES_KEY, encodeSources(sources)).apply()
    }

    private fun encodeSources(sources: List<PatchSource>): String {
        val array = JSONArray()
        sources.forEach { source ->
            val item = JSONObject()
                .put("id", source.id)
                .put("name", source.name)
                .put("url", source.url)
                .put("enabled", source.enabled)
            source.lastFetchedAt?.let { item.put("lastFetchedAt", it) }
            array.put(item)
        }
        return array.toString()
    }

    private fun cacheKey(sourceId: String) = CACHE_PREFIX + sourceId

    private companion object {
        const val PREFERENCES_NAME = "kirin_patch_sources"
        const val SOURCES_KEY = "sources"
        const val CACHE_PREFIX = "catalog_cache_"
        const val MAX_SOURCE_NAME_LENGTH = 80
        const val MAX_CATALOG_BYTES = 1_048_576
        const val COPY_BUFFER_SIZE = 16 * 1024
        const val CONNECT_TIMEOUT_MS = 10_000
        const val READ_TIMEOUT_MS = 15_000
        const val USER_AGENT = "KirinManager/0.1"
        val lock = Any()
    }
}
