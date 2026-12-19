package com.lanzmagick.kirinmanager.patch.engine

import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonPrimitive
import com.lanzmagick.kirinmanager.patch.api.ChoicePatchOption
import com.lanzmagick.kirinmanager.patch.api.ColorPatchOption
import com.lanzmagick.kirinmanager.patch.api.PatchApkType
import com.lanzmagick.kirinmanager.patch.api.PatchCompatibility
import com.lanzmagick.kirinmanager.patch.api.PatchFormFactor
import com.lanzmagick.kirinmanager.patch.api.PatchOptionChoice
import com.lanzmagick.kirinmanager.patch.api.PatchOptionDefinition
import com.lanzmagick.kirinmanager.patch.api.PatchOptionValidator
import com.lanzmagick.kirinmanager.patch.api.SliderPatchOption
import com.lanzmagick.kirinmanager.patch.api.TextPatchOption
import com.lanzmagick.kirinmanager.patch.api.TogglePatchOption
import java.util.Locale

data class PatchMetadataParseResult<T>(
    val value: T?,
    val errors: List<String>,
) {
    val isSuccess: Boolean
        get() = value != null && errors.isEmpty()
}

/** Parses bounded, declarative compatibility and typed-option metadata. */
object PatchMetadataParser {
    private val compatibilityFields = setOf(
        "minVersionCode",
        "maxVersionCode",
        "versionNames",
        "signerSha256",
        "minAndroidSdk",
        "maxAndroidSdk",
        "supportedAbis",
        "supportedApkTypes",
        "supportedFormFactors",
    )

    private val optionCommonFields = setOf("id", "label", "description", "type", "defaultValue")

    fun parseCompatibility(element: JsonElement?): PatchMetadataParseResult<PatchCompatibility?> {
        if (element == null || element.isJsonNull) {
            return PatchMetadataParseResult(null, emptyList())
        }
        if (!element.isJsonObject) {
            return PatchMetadataParseResult(null, listOf("compatibility must be an object."))
        }

        val root = element.asJsonObject
        val errors = mutableListOf<String>()
        rejectUnknownFields(root, compatibilityFields, "compatibility", errors)

        val minVersionCode = readLong(root, "minVersionCode", errors)
        val maxVersionCode = readLong(root, "maxVersionCode", errors)
        val versionNames = readStringSet(root, "versionNames", errors, 100, 128)
        val signerSha256 = readStringSet(root, "signerSha256", errors, 20, 64)
            .map { it.uppercase(Locale.ROOT) }
            .toSet()
        val minAndroidSdk = readInt(root, "minAndroidSdk", errors)
        val maxAndroidSdk = readInt(root, "maxAndroidSdk", errors)
        val supportedAbis = readStringSet(root, "supportedAbis", errors, 32, 40)
        val supportedApkTypes = readEnumSet(root, "supportedApkTypes", errors, PatchApkType.entries.toTypedArray())
        val supportedFormFactors = readEnumSet(root, "supportedFormFactors", errors, PatchFormFactor.entries.toTypedArray())

        if (minVersionCode != null && minVersionCode < 0L) {
            errors += "compatibility.minVersionCode must not be negative."
        }
        if (maxVersionCode != null && maxVersionCode < 0L) {
            errors += "compatibility.maxVersionCode must not be negative."
        }
        if (minVersionCode != null && maxVersionCode != null && minVersionCode > maxVersionCode) {
            errors += "compatibility.minVersionCode must not exceed maxVersionCode."
        }
        if (minAndroidSdk != null && minAndroidSdk !in 1..10_000) {
            errors += "compatibility.minAndroidSdk is outside the allowed range."
        }
        if (maxAndroidSdk != null && maxAndroidSdk !in 1..10_000) {
            errors += "compatibility.maxAndroidSdk is outside the allowed range."
        }
        if (minAndroidSdk != null && maxAndroidSdk != null && minAndroidSdk > maxAndroidSdk) {
            errors += "compatibility.minAndroidSdk must not exceed maxAndroidSdk."
        }
        signerSha256.forEachIndexed { index, fingerprint ->
            if (!FINGERPRINT_PATTERN.matches(fingerprint)) {
                errors += "compatibility.signerSha256[$index] must be a 64-character SHA-256 hex fingerprint."
            }
        }

        if (errors.isNotEmpty()) return PatchMetadataParseResult(null, errors.distinct())

        return PatchMetadataParseResult(
            PatchCompatibility(
                minVersionCode = minVersionCode,
                maxVersionCode = maxVersionCode,
                versionNames = versionNames,
                signerSha256 = signerSha256,
                minAndroidSdk = minAndroidSdk,
                maxAndroidSdk = maxAndroidSdk,
                supportedAbis = supportedAbis,
                supportedApkTypes = supportedApkTypes,
                supportedFormFactors = supportedFormFactors,
            ),
            emptyList(),
        )
    }

    fun parseOptions(element: JsonElement?): PatchMetadataParseResult<List<PatchOptionDefinition>> {
        if (element == null || element.isJsonNull) {
            return PatchMetadataParseResult(emptyList(), emptyList())
        }
        if (!element.isJsonArray) {
            return PatchMetadataParseResult(null, listOf("options must be an array."))
        }
        val array = element.asJsonArray
        if (array.size() > MAX_OPTIONS) {
            return PatchMetadataParseResult(null, listOf("options contains more than $MAX_OPTIONS entries."))
        }

        val errors = mutableListOf<String>()
        val options = mutableListOf<PatchOptionDefinition>()
        array.forEachIndexed { index, child ->
            val path = "options[$index]"
            if (!child.isJsonObject) {
                errors += "$path must be an object."
                return@forEachIndexed
            }
            val root = child.asJsonObject
            val type = readText(root, "type", "$path.type", errors, required = true, maxLength = 20)
            val allowedFields = when (type) {
                "toggle" -> optionCommonFields
                "text" -> optionCommonFields + setOf("minLength", "maxLength")
                "choice" -> optionCommonFields + "choices"
                "slider" -> optionCommonFields + setOf("minValue", "maxValue", "step")
                "color" -> optionCommonFields
                else -> optionCommonFields
            }
            rejectUnknownFields(root, allowedFields, path, errors)

            val id = readText(root, "id", "$path.id", errors, required = true, maxLength = 80)
            val label = readText(root, "label", "$path.label", errors, required = true, maxLength = 120)
            val description = readText(root, "description", "$path.description", errors, required = false, maxLength = 1_000)
            val defaultElement = root.get("defaultValue")

            val option = when (type) {
                "toggle" -> {
                    val defaultValue = readBoolean(defaultElement, "$path.defaultValue", errors)
                    TogglePatchOption(id, label, description, defaultValue)
                }

                "text" -> {
                    val defaultValue = readString(defaultElement, "$path.defaultValue", errors)
                    val minLength = readOptionalInt(root, "minLength", 0, errors)
                    val maxLength = readOptionalInt(root, "maxLength", 256, errors)
                    TextPatchOption(id, label, description, defaultValue, minLength, maxLength)
                }

                "choice" -> {
                    val choices = readChoices(root.get("choices"), "$path.choices", errors)
                    val defaultValue = readString(defaultElement, "$path.defaultValue", errors)
                    ChoicePatchOption(id, label, description, choices, defaultValue)
                }

                "slider" -> {
                    val minValue = readDouble(root, "minValue", errors)
                    val maxValue = readDouble(root, "maxValue", errors)
                    val step = readDouble(root, "step", errors)
                    val defaultValue = readDoubleElement(defaultElement, "$path.defaultValue", errors)
                    SliderPatchOption(id, label, description, minValue, maxValue, step, defaultValue)
                }

                "color" -> {
                    val defaultValue = readString(defaultElement, "$path.defaultValue", errors)
                    ColorPatchOption(id, label, description, defaultValue)
                }

                else -> {
                    errors += "$path.type must be one of: toggle, text, choice, slider, color."
                    null
                }
            }

            if (option != null) options += option
        }

        errors += PatchOptionValidator.validateDefinitions(options).errors
        if (errors.isNotEmpty()) return PatchMetadataParseResult(null, errors.distinct())
        return PatchMetadataParseResult(options, emptyList())
    }

    private fun rejectUnknownFields(
        root: JsonObject,
        allowed: Set<String>,
        path: String,
        errors: MutableList<String>,
    ) {
        root.keySet().filterNot(allowed::contains).sorted().forEach {
            errors += "$path contains unsupported field '$it'."
        }
    }

    private fun readText(
        root: JsonObject,
        key: String,
        path: String,
        errors: MutableList<String>,
        required: Boolean,
        maxLength: Int,
    ): String {
        val element = root.get(key)
        if (element == null || element.isJsonNull) {
            if (required) errors += "$path is required."
            return ""
        }
        if (!element.isJsonPrimitive || !element.asJsonPrimitive.isString) {
            errors += "$path must be a string."
            return ""
        }
        val value = element.asString.trim()
        if (required && value.isBlank()) errors += "$path must not be blank."
        if (value.length > maxLength) errors += "$path exceeds $maxLength characters."
        return value
    }

    private fun readString(
        element: JsonElement?,
        path: String,
        errors: MutableList<String>,
    ): String {
        if (element == null || !element.isJsonPrimitive || !element.asJsonPrimitive.isString) {
            errors += "$path must be a string."
            return ""
        }
        return element.asString
    }

    private fun readBoolean(
        element: JsonElement?,
        path: String,
        errors: MutableList<String>,
    ): Boolean {
        if (element is JsonPrimitive && element.isBoolean) return element.asBoolean
        errors += "$path must be a boolean."
        return false
    }

    private fun readLong(
        root: JsonObject,
        key: String,
        errors: MutableList<String>,
    ): Long? {
        val element = root.get(key) ?: return null
        val value = element.asLongOrNull()
        if (value == null) errors += "compatibility.$key must be an integer."
        return value
    }

    private fun readInt(
        root: JsonObject,
        key: String,
        errors: MutableList<String>,
    ): Int? {
        val element = root.get(key) ?: return null
        val value = element.asLongOrNull()
        if (value == null || value !in Int.MIN_VALUE.toLong()..Int.MAX_VALUE.toLong()) {
            errors += "compatibility.$key must be an integer."
            return null
        }
        return value.toInt()
    }

    private fun readOptionalInt(
        root: JsonObject,
        key: String,
        fallback: Int,
        errors: MutableList<String>,
    ): Int {
        val element = root.get(key) ?: return fallback
        val value = element.asLongOrNull()
        if (value == null || value !in Int.MIN_VALUE.toLong()..Int.MAX_VALUE.toLong()) {
            errors += "option.$key must be an integer."
            return fallback
        }
        return value.toInt()
    }

    private fun readDouble(
        root: JsonObject,
        key: String,
        errors: MutableList<String>,
    ): Double {
        val element = root.get(key)
        return readDoubleElement(element, "option.$key", errors)
    }

    private fun readDoubleElement(
        element: JsonElement?,
        path: String,
        errors: MutableList<String>,
    ): Double {
        val value = element?.takeIf { it.isJsonPrimitive && it.asJsonPrimitive.isNumber }
            ?.let { runCatching { it.asDouble }.getOrNull() }
        if (value == null || !value.isFinite()) {
            errors += "$path must be a finite number."
            return 0.0
        }
        return value
    }

    private fun readStringSet(
        root: JsonObject,
        key: String,
        errors: MutableList<String>,
        maxEntries: Int,
        maxLength: Int,
    ): Set<String> {
        val element = root.get(key) ?: return emptySet()
        if (!element.isJsonArray) {
            errors += "compatibility.$key must be an array of strings."
            return emptySet()
        }
        if (element.asJsonArray.size() > maxEntries) {
            errors += "compatibility.$key has too many entries."
            return emptySet()
        }

        val values = mutableListOf<String>()
        element.asJsonArray.forEachIndexed { index, item ->
            if (!item.isJsonPrimitive || !item.asJsonPrimitive.isString) {
                errors += "compatibility.$key[$index] must be a string."
            } else {
                val value = item.asString.trim()
                if (value.isBlank() || value.length > maxLength) {
                    errors += "compatibility.$key[$index] has an invalid length."
                } else {
                    values += value
                }
            }
        }
        if (values.distinct().size != values.size) {
            errors += "compatibility.$key must not contain duplicates."
        }
        return values.toSet()
    }

    private fun <T : Enum<T>> readEnumSet(
        root: JsonObject,
        key: String,
        errors: MutableList<String>,
        values: Array<T>,
    ): Set<T> {
        val element = root.get(key) ?: return emptySet()
        if (!element.isJsonArray) {
            errors += "compatibility.$key must be an array of enum names."
            return emptySet()
        }
        if (element.asJsonArray.size() > 32) {
            errors += "compatibility.$key contains too many entries."
            return emptySet()
        }
        val parsed = mutableListOf<T>()
        element.asJsonArray.forEachIndexed { index, child ->
            if (!child.isJsonPrimitive || !child.asJsonPrimitive.isString) {
                errors += "compatibility.$key[$index] must be a string."
            } else {
                val name = child.asString.uppercase(Locale.ROOT)
                val match = values.firstOrNull { it.name == name }
                if (match == null) errors += "compatibility.$key[$index] has an unknown value."
                else parsed += match
            }
        }
        if (parsed.distinct().size != parsed.size) {
            errors += "compatibility.$key must not contain duplicates."
        }
        return parsed.toSet()
    }

    private fun readChoices(
        element: JsonElement?,
        path: String,
        errors: MutableList<String>,
    ): List<PatchOptionChoice> {
        if (element == null || !element.isJsonArray) {
            errors += "$path must be an array."
            return emptyList()
        }
        if (element.asJsonArray.size() > MAX_CHOICES) {
            errors += "$path contains too many choices."
            return emptyList()
        }
        return element.asJsonArray.mapIndexedNotNull { index, child ->
            if (!child.isJsonObject) {
                errors += "$path[$index] must be an object."
                return@mapIndexedNotNull null
            }
            val choice = child.asJsonObject
            rejectUnknownFields(choice, setOf("value", "label"), "$path[$index]", errors)
            val value = readText(choice, "value", "$path[$index].value", errors, true, 128)
            val label = readText(choice, "label", "$path[$index].label", errors, true, 120)
            PatchOptionChoice(value, label)
        }
    }

    private fun JsonElement.asLongOrNull(): Long? {
        if (!isJsonPrimitive || !asJsonPrimitive.isNumber) return null
        return runCatching { asString.toLong() }.getOrNull()
    }

    private const val MAX_OPTIONS = 100
    private const val MAX_CHOICES = 100
    private val FINGERPRINT_PATTERN = Regex("[A-Fa-f0-9]{64}")
}
