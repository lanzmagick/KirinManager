package com.lanzmagick.kirinmanager.patch.engine

import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.lanzmagick.kirinmanager.patch.api.AppTargetRegistry
import com.lanzmagick.kirinmanager.patch.api.PatchBundleDescriptor
import com.lanzmagick.kirinmanager.patch.api.PatchBundleInspectionResult
import com.lanzmagick.kirinmanager.patch.api.PatchBundlePayload
import com.lanzmagick.kirinmanager.patch.api.PatchBundleTrustState
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.charset.CodingErrorAction
import java.nio.charset.StandardCharsets
import java.security.KeyFactory
import java.security.MessageDigest
import java.security.Signature
import java.security.interfaces.ECPublicKey
import java.security.spec.X509EncodedKeySpec
import java.util.Base64
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream

/**
 * Inspects a signed patch archive without extracting or executing its payload.
 *
 * This is an interim Kirin-owned archive contract. Payloads remain inert data
 * until a separately reviewed patch runtime is selected and integrated.
 */
object PatchBundleArchiveInspector {
    const val MANIFEST_PATH = "META-INF/kirin/manifest.json"
    const val SIGNATURE_PATH = "META-INF/kirin/signature.json"
    const val PATCH_API_VERSION = 1

    const val MAX_ARCHIVE_BYTES = 256L * 1024L * 1024L
    const val MAX_MANIFEST_BYTES = 256 * 1024
    const val MAX_SIGNATURE_BYTES = 16 * 1024
    const val MAX_PAYLOAD_BYTES = 64L * 1024L * 1024L
    const val MAX_TOTAL_PAYLOAD_BYTES = 192L * 1024L * 1024L
    const val MAX_ENTRY_COUNT = 512
    const val MAX_PAYLOAD_COUNT = 256

    private const val MANIFEST_SCHEMA_VERSION = 1
    private const val MAX_BUNDLE_NAME_LENGTH = 120
    private const val MAX_BUNDLE_VERSION_LENGTH = 64
    private const val MAX_PATH_LENGTH = 240
    private const val MAX_PUBLIC_KEY_BYTES = 8 * 1024
    private const val MAX_SIGNATURE_RAW_BYTES = 8 * 1024
    private const val COPY_BUFFER_SIZE = 16 * 1024
    private const val SHA_256 = "SHA-256"
    private const val SIGNATURE_ALGORITHM = "SHA256withECDSA"
    private const val KEY_ALGORITHM = "EC"

    private val bundleIdPattern = Regex("[a-z0-9][a-z0-9._-]{0,95}")
    private val payloadPathPattern = Regex("payload/[A-Za-z0-9._/-]{1,233}")
    private val fingerprintPattern = Regex("[A-Fa-f0-9]{64}")

    fun inspect(
        archiveFile: File,
        expectedSignerFingerprint: String? = null,
    ): PatchBundleInspectionResult {
        if (!archiveFile.isFile) return rejected("Patch bundle file does not exist.")
        if (archiveFile.length() <= 0L) return rejected("Patch bundle file is empty.")
        if (archiveFile.length() > MAX_ARCHIVE_BYTES) {
            return rejected("Patch bundle exceeds the archive size limit.")
        }

        return try {
            inspectArchive(archiveFile, expectedSignerFingerprint)
        } catch (exception: InvalidBundleException) {
            rejected(exception.message ?: "Patch bundle is invalid.")
        } catch (exception: Exception) {
            rejected("Patch bundle could not be read: " + (exception.message ?: "archive error"))
        }
    }

    private fun inspectArchive(
        archiveFile: File,
        expectedSignerFingerprint: String?,
    ): PatchBundleInspectionResult {
        val contents = readArchiveContents(archiveFile)
        val manifestBytes = contents.manifestBytes
        val manifestText = decodeUtf8(manifestBytes)
            ?: fail("Patch bundle manifest is not valid UTF-8.")
        val manifest = parseManifest(manifestText)

        val expectedPayloadPaths = manifest.payloads.map(PatchBundlePayload::path).toSet()
        val actualPayloadPaths = contents.payloadDigests.keys
        val undeclared = actualPayloadPaths - expectedPayloadPaths
        val missing = expectedPayloadPaths - actualPayloadPaths
        if (undeclared.isNotEmpty()) {
            fail("Patch bundle contains undeclared payloads: " + undeclared.sorted().joinToString())
        }
        if (missing.isNotEmpty()) {
            fail("Patch bundle is missing declared payloads: " + missing.sorted().joinToString())
        }

        manifest.payloads.forEach { payload ->
            val actual = contents.payloadDigests[payload.path]
                ?: fail("Payload '" + payload.path + "' is missing.")
            if (actual.first != payload.sizeBytes) {
                fail("Payload '" + payload.path + "' size does not match its manifest.")
            }
            if (!actual.second.equals(payload.sha256, ignoreCase = true)) {
                fail("Payload '" + payload.path + "' SHA-256 does not match its manifest.")
            }
        }

        val signatureText = decodeUtf8(contents.signatureBytes)
            ?: fail("Patch bundle signature metadata is not valid UTF-8.")
        val signatureMetadata = parseSignature(signatureText)

        val publicKey = try {
            KeyFactory.getInstance(KEY_ALGORITHM).generatePublic(
                X509EncodedKeySpec(signatureMetadata.publicKeyBytes),
            ) as? ECPublicKey
        } catch (_: Exception) {
            null
        } ?: fail("Patch bundle public key is invalid.")

        if (publicKey.params.curve.field.fieldSize < 256) {
            fail("Patch bundle signing key uses an EC curve weaker than 256 bits.")
        }

        val fingerprint = sha256(publicKey.encoded)
        if (expectedSignerFingerprint != null) {
            val pinnedFingerprint = expectedSignerFingerprint.replace(":", "").trim()
            if (!fingerprint.equals(pinnedFingerprint, ignoreCase = true)) {
                fail("Patch bundle signer does not match the source's pinned key.")
            }
        }

        val isSignatureValid = try {
            Signature.getInstance(SIGNATURE_ALGORITHM).run {
                initVerify(publicKey)
                update(manifestBytes)
                verify(signatureMetadata.signatureBytes)
            }
        } catch (_: Exception) {
            false
        }
        if (!isSignatureValid) {
            fail("Patch bundle manifest signature is invalid.")
        }

        val descriptor = PatchBundleDescriptor(
            id = manifest.id,
            name = manifest.name,
            version = manifest.version,
            patchApiVersion = manifest.patchApiVersion,
            catalog = manifest.catalog,
            payloads = manifest.payloads,
        )
        val trustState = if (expectedSignerFingerprint == null) {
            PatchBundleTrustState.TRUST_REQUIRED
        } else {
            PatchBundleTrustState.TRUSTED
        }

        return PatchBundleInspectionResult(
            state = trustState,
            bundle = descriptor,
            signerFingerprint = fingerprint,
            errors = emptyList(),
        )
    }

    /**
     * Streams every ZIP entry and keeps only the two bounded metadata files and
     * payload digests in memory. No archive member is extracted to disk.
     */
    private fun readArchiveContents(archiveFile: File): ArchiveContents {
        var manifestBytes: ByteArray? = null
        var signatureBytes: ByteArray? = null
        val payloadDigests = linkedMapOf<String, Pair<Long, String>>()
        val seenPaths = mutableSetOf<String>()
        var totalPayloadBytes = 0L
        var entryCount = 0

        try {
            ZipInputStream(archiveFile.inputStream().buffered()).use { zip ->
                while (true) {
                    val entry = zip.nextEntry ?: break
                    entryCount++
                    if (entryCount > MAX_ENTRY_COUNT) {
                        fail("Patch bundle contains more than " + MAX_ENTRY_COUNT + " entries.")
                    }
                    if (entry.isDirectory) {
                        fail("Patch bundle directory entries are not allowed.")
                    }
                    if (!isSafeArchivePath(entry.name)) {
                        fail("Patch bundle contains an unsafe path: '" + entry.name + "'.")
                    }
                    if (!seenPaths.add(entry.name)) {
                        fail("Patch bundle contains a duplicate entry: '" + entry.name + "'.")
                    }

                    when (entry.name) {
                        MANIFEST_PATH -> {
                            if (manifestBytes != null) fail("Patch bundle manifest is duplicated.")
                            manifestBytes = readBoundedEntry(zip, entry, MAX_MANIFEST_BYTES.toLong())
                        }

                        SIGNATURE_PATH -> {
                            if (signatureBytes != null) fail("Patch bundle signature is duplicated.")
                            signatureBytes = readBoundedEntry(zip, entry, MAX_SIGNATURE_BYTES.toLong())
                        }

                        else -> {
                            if (!entry.name.startsWith("payload/")) {
                                fail("Patch bundle contains an unsupported entry: '" + entry.name + "'.")
                            }
                            if (payloadDigests.size >= MAX_PAYLOAD_COUNT) {
                                fail("Patch bundle contains more than " + MAX_PAYLOAD_COUNT + " payloads.")
                            }
                            if (entry.size > MAX_PAYLOAD_BYTES) {
                                fail("Payload '" + entry.name + "' exceeds the per-file size limit.")
                            }
                            val digest = hashCurrentEntry(zip, entry, MAX_PAYLOAD_BYTES)
                            totalPayloadBytes += digest.first
                            if (totalPayloadBytes > MAX_TOTAL_PAYLOAD_BYTES) {
                                fail("Patch bundle payloads exceed the total size limit.")
                            }
                            payloadDigests[entry.name] = digest
                        }
                    }
                    zip.closeEntry()
                }
            }
        } catch (exception: InvalidBundleException) {
            throw exception
        } catch (exception: Exception) {
            fail("Patch bundle ZIP stream is invalid: " + (exception.message ?: "read error"))
        }

        return ArchiveContents(
            manifestBytes = manifestBytes ?: fail("Patch bundle manifest is missing."),
            signatureBytes = signatureBytes ?: fail("Patch bundle signature metadata is missing."),
            payloadDigests = payloadDigests,
        )
    }

    private fun isSafeArchivePath(path: String): Boolean {
        if (path.isBlank() || path.length > MAX_PATH_LENGTH) return false
        if (path.startsWith("/") || path.startsWith("\\") || path.contains('\\') ||
            path.contains(':') || path.contains('\u0000')
        ) {
            return false
        }
        if (path == MANIFEST_PATH || path == SIGNATURE_PATH) return true
        if (!payloadPathPattern.matches(path)) return false

        val segments = path.split('/')
        return segments.size >= 2 &&
            segments.none { it.isBlank() || it == "." || it == ".." }
    }

    private fun readBoundedEntry(
        zip: ZipInputStream,
        entry: ZipEntry,
        maximumBytes: Long,
    ): ByteArray {
        if (entry.size > maximumBytes) {
            fail("Archive entry '" + entry.name + "' exceeds its size limit.")
        }

        val output = ByteArrayOutputStream()
        var total = 0L
        val buffer = ByteArray(COPY_BUFFER_SIZE)
        while (true) {
            val count = zip.read(buffer)
            if (count < 0) break
            total += count
            if (total > maximumBytes) {
                fail("Archive entry '" + entry.name + "' exceeds its decompressed size limit.")
            }
            output.write(buffer, 0, count)
        }
        if (entry.size >= 0L && total != entry.size) {
            fail("Archive entry '" + entry.name + "' has an inconsistent size.")
        }
        return output.toByteArray()
    }

    private fun hashCurrentEntry(
        zip: ZipInputStream,
        entry: ZipEntry,
        maximumBytes: Long,
    ): Pair<Long, String> {
        val digest = MessageDigest.getInstance(SHA_256)
        var total = 0L
        val buffer = ByteArray(COPY_BUFFER_SIZE)
        while (true) {
            val count = zip.read(buffer)
            if (count < 0) break
            total += count
            if (total > maximumBytes) {
                fail("Payload '" + entry.name + "' exceeds its decompressed size limit.")
            }
            digest.update(buffer, 0, count)
        }
        if (entry.size >= 0L && total != entry.size) {
            fail("Payload '" + entry.name + "' has an inconsistent ZIP size.")
        }
        return total to digest.digest().toHexString()
    }

    private fun parseManifest(text: String): ManifestData {
        val root = parseJsonObject(text, "Patch bundle manifest")
        val allowedFields = setOf(
            "schemaVersion",
            "bundleId",
            "name",
            "version",
            "patchApiVersion",
            "patches",
            "payloads",
        )
        val unknown = root.keySet() - allowedFields
        if (unknown.isNotEmpty()) {
            fail("Manifest contains unsupported fields: " + unknown.sorted().joinToString())
        }

        val schemaVersion = readInt(root, "schemaVersion")
        if (schemaVersion != MANIFEST_SCHEMA_VERSION) {
            fail("Unsupported patch bundle manifest schema: " + schemaVersion + ".")
        }

        val id = readString(root, "bundleId", 96)
        if (!bundleIdPattern.matches(id)) {
            fail("Manifest bundleId contains unsupported characters.")
        }
        val name = readString(root, "name", MAX_BUNDLE_NAME_LENGTH)
        val version = readString(root, "version", MAX_BUNDLE_VERSION_LENGTH)
        val patchApiVersion = readInt(root, "patchApiVersion")
        if (name.isBlank() || version.isBlank()) {
            fail("Manifest name and version must not be blank.")
        }
        if (patchApiVersion != PATCH_API_VERSION) {
            fail(
                "Bundle requires patch API " + patchApiVersion +
                    "; this Manager supports " + PATCH_API_VERSION + ".",
            )
        }

        val patchesElement = root.get("patches")
        if (patchesElement == null || !patchesElement.isJsonArray) {
            fail("Manifest patches must be an array.")
        }
        val catalogRoot = JsonObject().apply {
            addProperty("schemaVersion", PatchCatalogParser.SUPPORTED_SCHEMA_VERSION)
            addProperty("name", name + " patches")
            add("patches", patchesElement)
        }
        val catalogResult = PatchCatalogParser.parse(catalogRoot.toString())
        val catalog = catalogResult.catalog ?: fail(
            "Manifest patch metadata is invalid: " + catalogResult.errors.joinToString("; "),
        )
        if (catalog.patches.isEmpty()) {
            fail("Patch bundle must contain at least one patch definition.")
        }

        catalog.patches.forEach { patch ->
            if (AppTargetRegistry.findByPackageName(patch.targetPackage) == null) {
                fail(
                    "Patch '" + patch.id + "' targets an unsupported package: '" +
                        patch.targetPackage + "'.",
                )
            }
        }

        val payloadsElement = root.get("payloads")
        if (payloadsElement == null || !payloadsElement.isJsonArray) {
            fail("Manifest payloads must be an array.")
        }
        val payloadArray = payloadsElement.asJsonArray
        if (payloadArray.isEmpty() || payloadArray.size() > MAX_PAYLOAD_COUNT) {
            fail("Manifest must declare 1–" + MAX_PAYLOAD_COUNT + " payload files.")
        }

        val payloads = mutableListOf<PatchBundlePayload>()
        val seenPaths = mutableSetOf<String>()
        var declaredTotal = 0L
        payloadArray.forEachIndexed { index, item ->
            if (!item.isJsonObject) {
                fail("Manifest payloads[" + index + "] must be an object.")
            }
            val payload = item.asJsonObject
            val unknownPayloadFields = payload.keySet() - setOf("path", "sizeBytes", "sha256")
            if (unknownPayloadFields.isNotEmpty()) {
                fail(
                    "Manifest payloads[" + index + "] contains unsupported fields: " +
                        unknownPayloadFields.sorted().joinToString(),
                )
            }

            val path = readString(payload, "path", MAX_PATH_LENGTH)
            if (!isSafeArchivePath(path) || !path.startsWith("payload/")) {
                fail("Manifest payloads[" + index + "] has an unsafe payload path.")
            }
            if (!seenPaths.add(path)) {
                fail("Manifest declares duplicate payload path '" + path + "'.")
            }

            val sizeBytes = readLong(payload, "sizeBytes")
            if (sizeBytes <= 0L || sizeBytes > MAX_PAYLOAD_BYTES) {
                fail("Manifest payload '" + path + "' has an invalid size.")
            }
            declaredTotal += sizeBytes
            if (declaredTotal > MAX_TOTAL_PAYLOAD_BYTES) {
                fail("Manifest payload sizes exceed the total bundle limit.")
            }

            val sha256 = readString(payload, "sha256", 64)
            if (!fingerprintPattern.matches(sha256)) {
                fail("Manifest payload '" + path + "' has an invalid SHA-256 digest.")
            }
            payloads += PatchBundlePayload(path, sizeBytes, sha256.uppercase())
        }

        return ManifestData(
            id = id,
            name = name,
            version = version,
            patchApiVersion = patchApiVersion,
            catalog = catalog,
            payloads = payloads,
        )
    }

    private fun parseSignature(text: String): SignatureData {
        val root = parseJsonObject(text, "Patch bundle signature")
        val allowedFields = setOf("algorithm", "publicKey", "signature")
        val unknown = root.keySet() - allowedFields
        if (unknown.isNotEmpty()) {
            fail("Signature metadata contains unsupported fields: " + unknown.sorted().joinToString())
        }

        val algorithm = readString(root, "algorithm", 64)
        if (algorithm != SIGNATURE_ALGORITHM) {
            fail("Unsupported patch bundle signature algorithm.")
        }
        val encodedKey = readString(root, "publicKey", MAX_PUBLIC_KEY_BYTES * 2)
        val encodedSignature = readString(root, "signature", MAX_SIGNATURE_RAW_BYTES * 2)

        val publicKey = try {
            Base64.getDecoder().decode(encodedKey)
        } catch (_: IllegalArgumentException) {
            fail("Signature publicKey is not valid Base64.")
        }
        if (publicKey.isEmpty() || publicKey.size > MAX_PUBLIC_KEY_BYTES) {
            fail("Signature publicKey has an invalid size.")
        }

        val signature = try {
            Base64.getDecoder().decode(encodedSignature)
        } catch (_: IllegalArgumentException) {
            fail("Signature value is not valid Base64.")
        }
        if (signature.isEmpty() || signature.size > MAX_SIGNATURE_RAW_BYTES) {
            fail("Signature value has an invalid size.")
        }

        return SignatureData(publicKey, signature)
    }

    private fun parseJsonObject(text: String, label: String): JsonObject {
        val parsed = try {
            JsonParser.parseString(text)
        } catch (exception: Exception) {
            fail(label + " is malformed JSON: " + (exception.message ?: "parse error"))
        }
        if (!parsed.isJsonObject) fail(label + " root must be an object.")
        return parsed.asJsonObject
    }

    private fun readString(
        root: JsonObject,
        key: String,
        maxLength: Int,
    ): String {
        val element = root.get(key)
        if (element == null || !element.isJsonPrimitive || !element.asJsonPrimitive.isString) {
            fail("Field '" + key + "' must be a string.")
        }
        val value = element.asString.trim()
        if (value.isBlank() || value.length > maxLength) {
            fail("Field '" + key + "' has an invalid length.")
        }
        return value
    }

    private fun readInt(root: JsonObject, key: String): Int {
        val value = readLong(root, key)
        if (value !in Int.MIN_VALUE.toLong()..Int.MAX_VALUE.toLong()) {
            fail("Field '" + key + "' is outside the supported integer range.")
        }
        return value.toInt()
    }

    private fun readLong(root: JsonObject, key: String): Long {
        val element: JsonElement = root.get(key)
            ?: fail("Required field '" + key + "' is missing.")
        if (!element.isJsonPrimitive || !element.asJsonPrimitive.isNumber) {
            fail("Field '" + key + "' must be an integer.")
        }
        return element.asString.toLongOrNull()
            ?: fail("Field '" + key + "' must be an integer.")
    }

    private fun decodeUtf8(bytes: ByteArray): String? =
        try {
            StandardCharsets.UTF_8.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT)
                .decode(ByteBuffer.wrap(bytes))
                .toString()
        } catch (_: Exception) {
            null
        }

    private fun sha256(bytes: ByteArray): String =
        MessageDigest.getInstance(SHA_256).digest(bytes).toHexString()

    private fun ByteArray.toHexString(): String =
        joinToString(separator = "") { byte ->
            (byte.toInt() and 0xff).toString(16).padStart(2, '0')
        }

    private fun rejected(message: String) = PatchBundleInspectionResult(
        state = PatchBundleTrustState.REJECTED,
        bundle = null,
        signerFingerprint = null,
        errors = listOf(message),
    )

    private fun fail(message: String): Nothing = throw InvalidBundleException(message)

    private data class ArchiveContents(
        val manifestBytes: ByteArray,
        val signatureBytes: ByteArray,
        val payloadDigests: Map<String, Pair<Long, String>>,
    )

    private data class ManifestData(
        val id: String,
        val name: String,
        val version: String,
        val patchApiVersion: Int,
        val catalog: com.lanzmagick.kirinmanager.patch.api.PatchCatalog,
        val payloads: List<PatchBundlePayload>,
    )

    private data class SignatureData(
        val publicKeyBytes: ByteArray,
        val signatureBytes: ByteArray,
    )

    private class InvalidBundleException(message: String) : IOException(message)
}
