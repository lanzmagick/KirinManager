package com.lanzmagick.kirinmanager.patch.engine

import java.net.URI
import java.net.URLDecoder
import java.nio.charset.StandardCharsets

/** Limits patch catalogs to HTTPS raw GitHub content URLs. */
object PatchSourceUrlValidator {
    fun validate(value: String): String? {
        val input = value.trim()
        if (input.isBlank()) return "Source URL is required."
        val uri = runCatching { URI(input) }.getOrNull()
            ?: return "Source URL is not a valid URL."
        val scheme = uri.scheme ?: return "Only HTTPS source URLs are allowed."
        if (!scheme.equals("https", ignoreCase = true)) return "Only HTTPS source URLs are allowed."

        val host = uri.host ?: return "Source URL host is missing."
        if (!host.equals(ALLOWED_HOST, ignoreCase = true)) {
            return "Only raw.githubusercontent.com catalog URLs are supported."
        }
        if (uri.userInfo != null || uri.port !in listOf(-1, 443)) {
            return "Source URL must not contain credentials or a custom port."
        }
        if (uri.query != null || uri.fragment != null) {
            return "Source URL must not contain query parameters or fragments."
        }

        val rawPath = uri.rawPath.orEmpty()
        if (ENCODED_SEPARATOR_PATTERN.containsMatchIn(rawPath)) {
            return "Encoded path separators are not allowed."
        }
        val decodedPath = runCatching {
            URLDecoder.decode(rawPath, StandardCharsets.UTF_8.name())
        }.getOrNull() ?: return "Source URL path is invalid."
        val segments = decodedPath.split('/').filter(String::isNotBlank)
        if (segments.size < 4 || segments.any { it == "." || it == ".." || '\\' in it }) {
            return "Source URL must point to a file inside a GitHub repository."
        }
        if (!segments.last().endsWith(".json", ignoreCase = true)) {
            return "Source URL must point to a .json catalog file."
        }
        return null
    }

    private const val ALLOWED_HOST = "raw.githubusercontent.com"
    private val ENCODED_SEPARATOR_PATTERN = Regex("%2f|%5c", RegexOption.IGNORE_CASE)
}
