package com.lanzmagick.kirinmanager.patch.engine

import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.google.gson.JsonPrimitive
import com.lanzmagick.kirinmanager.patch.api.PatchCatalog
import com.lanzmagick.kirinmanager.patch.api.PatchDescriptor

data class CatalogParseResult(
    val catalog: PatchCatalog?,
    val errors: List<String>,
) {
    val isSuccess: Boolean
        get() = catalog != null && errors.isEmpty()
}

/** Parses bounded declarative catalogs and rejects fields outside schema v1. */
object PatchCatalogParser {
    const val SUPPORTED_SCHEMA_VERSION = 1
    const val MAX_CATALOG_CHARS = 1_048_576
    const val MAX_PATCH_COUNT = 500
    private const val MAX_STRING_SET_SIZE = 100
    private val ROOT_FIELDS = setOf("schemaVersion", "name", "patches")
    private val PATCH_FIELDS = setOf(
        "id", "targetPackage", "name", "description", "version",
        "category", "author", "changelog", "supportedAppVersions",
        "dependencies", "conflicts", "enabledByDefault", "compatibility", "options",
    )

    fun parse(content: String): CatalogParseResult {
        if (content.isBlank()) return failure("Catalog is empty.")
        if (content.length > MAX_CATALOG_CHARS) return failure("Catalog exceeds the 1 MiB size limit.")

        val rootElement = try {
            JsonParser.parseString(content)
        } catch (exception: Exception) {
            return failure("Catalog JSON is malformed: " + (exception.message ?: "parse error"))
        }
        if (!rootElement.isJsonObject) return failure("Catalog root must be a JSON object.")

        val root = rootElement.asJsonObject
        val unknownRootFields = root.keySet().filterNot(ROOT_FIELDS::contains)
        if (unknownRootFields.isNotEmpty()) {
            return failure("Catalog contains unsupported field(s): " + unknownRootFields.sorted().joinToString())
        }

        val schemaVersion = root.get("schemaVersion")
            ?.takeIf { it.isJsonPrimitive && it.asJsonPrimitive.isNumber }
            ?.let { runCatching { it.asInt }.getOrNull() }
        if (schemaVersion != SUPPORTED_SCHEMA_VERSION) {
            return failure("Unsupported schemaVersion. Expected " + SUPPORTED_SCHEMA_VERSION + ".")
        }

        val errors = mutableListOf<String>()
        val catalogName = readText(root, "name", "name", errors, false, "Unnamed catalog", 100)
        val patchElement = root.get("patches")
        if (patchElement == null || !patchElement.isJsonArray) {
            return failure("Catalog field 'patches' must be an array.")
        }
        val patchArray = patchElement.asJsonArray
        if (patchArray.size() > MAX_PATCH_COUNT) {
            return failure("Catalog contains more than " + MAX_PATCH_COUNT + " patches.")
        }

        val patches = mutableListOf<PatchDescriptor>()
        patchArray.forEachIndexed { index, element ->
            val path = "patches[$index]"
            if (!element.isJsonObject) {
                errors += "$path must be an object"
                return@forEachIndexed
            }
            val item = element.asJsonObject
            val unknownPatchFields = item.keySet().filterNot(PATCH_FIELDS::contains)
            if (unknownPatchFields.isNotEmpty()) {
                errors += "$path contains unsupported field(s): " + unknownPatchFields.sorted().joinToString()
            }

            val id = readText(item, "id", "$path.id", errors, true, "", 128)
            val targetPackage = readText(item, "targetPackage", "$path.targetPackage", errors, true, "", 255)
            val name = readText(item, "name", "$path.name", errors, true, "", 120)
            val description = readText(item, "description", "$path.description", errors, true, "", 2_000)
            val version = readText(item, "version", "$path.version", errors, true, "", 64)
            val category = readText(item, "category", "$path.category", errors, false, "General", 80)
            val author = readText(item, "author", "$path.author", errors, false, "", 120)
            val changelog = readText(item, "changelog", "$path.changelog", errors, false, "", 2_000)
            val supportedVersions = readStringSet(item, "supportedAppVersions", "$path.supportedAppVersions", errors)
            val dependencies = readStringSet(item, "dependencies", "$path.dependencies", errors)
            val conflicts = readStringSet(item, "conflicts", "$path.conflicts", errors)
            val enabledByDefault = readBoolean(item, "enabledByDefault", "$path.enabledByDefault", errors)
            val compatibilityResult = PatchMetadataParser.parseCompatibility(item.get("compatibility"))
            val optionsResult = PatchMetadataParser.parseOptions(item.get("options"))
            errors += compatibilityResult.errors.map { "$path.$it" }
            errors += optionsResult.errors.map { "$path.$it" }

            patches += PatchDescriptor(
                id = id,
                targetPackage = targetPackage,
                name = name,
                description = description,
                version = version,
                supportedAppVersions = supportedVersions,
                dependencies = dependencies,
                enabledByDefault = enabledByDefault,
                conflicts = conflicts,
                category = category,
                author = author,
                changelog = changelog,
                compatibility = compatibilityResult.value,
                options = optionsResult.value.orEmpty(),
            )
        }

        if (errors.isNotEmpty()) return CatalogParseResult(null, errors.distinct())
        val validationErrors = PatchCatalogValidator.validate(patches)
        if (validationErrors.isNotEmpty()) return CatalogParseResult(null, validationErrors)

        return CatalogParseResult(PatchCatalog(schemaVersion, catalogName, patches), emptyList())
    }

    private fun readText(
        root: JsonObject,
        key: String,
        path: String,
        errors: MutableList<String>,
        required: Boolean,
        fallback: String,
        maxLength: Int,
    ): String {
        val element = root.get(key)
        if (element == null || element.isJsonNull) {
            if (required) errors += "$path is required"
            return fallback
        }
        if (!element.isJsonPrimitive || !element.asJsonPrimitive.isString) {
            errors += "$path must be a string"
            return fallback
        }
        val value = element.asString.trim()
        if (required && value.isBlank()) errors += "$path must not be blank"
        if (value.length > maxLength) errors += "$path exceeds the $maxLength character limit"
        return value
    }

    private fun readStringSet(
        root: JsonObject,
        key: String,
        path: String,
        errors: MutableList<String>,
    ): Set<String> {
        val element = root.get(key) ?: return emptySet()
        if (element.isJsonNull) return emptySet()
        if (!element.isJsonArray) {
            errors += "$path must be an array of strings"
            return emptySet()
        }
        val values = mutableListOf<String>()
        if (element.asJsonArray.size() > MAX_STRING_SET_SIZE) {
            errors += "$path contains too many entries"
            return emptySet()
        }
        element.asJsonArray.forEachIndexed { index, child ->
            if (!child.isJsonPrimitive || !child.asJsonPrimitive.isString) {
                errors += "$path[$index] must be a string"
            } else {
                val value = child.asString.trim()
                if (value.isBlank() || value.length > 128) {
                    errors += "$path[$index] must contain 1–128 non-blank characters"
                } else {
                    values += value
                }
            }
        }
        if (values.size != values.distinct().size) errors += "$path must not contain duplicate values"
        return values.toSet()
    }

    private fun readBoolean(
        root: JsonObject,
        key: String,
        path: String,
        errors: MutableList<String>,
    ): Boolean {
        val element: JsonElement = root.get(key) ?: return false
        if (element.isJsonNull) return false
        if (element is JsonPrimitive && element.isBoolean) return element.asBoolean
        errors += "$path must be a boolean"
        return false
    }

    private fun failure(message: String) = CatalogParseResult(null, listOf(message))
}
