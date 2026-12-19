package com.lanzmagick.kirinmanager.patch.engine

import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.lanzmagick.kirinmanager.patch.api.PatchBundleTrustState
import java.io.File
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.MessageDigest
import java.security.Signature
import java.util.Base64
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class PatchBundleArchiveInspectorTest {
    @Test
    fun acceptsValidBundleOnlyWhenItsSignerIsPinned() {
        val fixture = createBundle()
        try {
            val result = PatchBundleArchiveInspector.inspect(
                fixture.file,
                expectedSignerFingerprint = fixture.fingerprint,
            )

            assertEquals(PatchBundleTrustState.TRUSTED, result.state, result.errors.joinToString())
            assertTrue(result.isTrusted)
            assertEquals("youtube.sample", result.bundle?.catalog?.patches?.single()?.id)
            assertEquals(1, result.bundle?.payloads?.size)
            assertEquals(fixture.fingerprint, result.signerFingerprint)
        } finally {
            fixture.file.delete()
        }
    }

    @Test
    fun validSignatureWithoutPinnedKeyRequiresUserTrust() {
        val fixture = createBundle()
        try {
            val result = PatchBundleArchiveInspector.inspect(fixture.file)

            assertEquals(PatchBundleTrustState.TRUST_REQUIRED, result.state)
            assertTrue(result.requiresUserTrust)
            assertNotNull(result.signerFingerprint)
        } finally {
            fixture.file.delete()
        }
    }

    @Test
    fun rejectsSignerThatDiffersFromPinnedSourceKey() {
        val fixture = createBundle()
        try {
            val result = PatchBundleArchiveInspector.inspect(
                fixture.file,
                expectedSignerFingerprint = "0".repeat(64),
            )

            assertEquals(PatchBundleTrustState.REJECTED, result.state)
            assertFalse(result.isTrusted)
            assertTrue(result.errors.any { "pinned key" in it })
        } finally {
            fixture.file.delete()
        }
    }

    @Test
    fun rejectsPayloadThatDoesNotMatchItsManifestDigest() {
        val fixture = createBundle(
            manifestPayload = "expected patch payload".toByteArray(),
            archivePayload = "modified patch payload".toByteArray(),
        )
        try {
            val result = PatchBundleArchiveInspector.inspect(
                fixture.file,
                expectedSignerFingerprint = fixture.fingerprint,
            )

            assertEquals(PatchBundleTrustState.REJECTED, result.state)
            assertTrue(result.errors.any { "SHA-256" in it })
        } finally {
            fixture.file.delete()
        }
    }

    @Test
    fun rejectsManifestWithInvalidSignature() {
        val fixture = createBundle(signWrongManifest = true)
        try {
            val result = PatchBundleArchiveInspector.inspect(
                fixture.file,
                expectedSignerFingerprint = fixture.fingerprint,
            )

            assertEquals(PatchBundleTrustState.REJECTED, result.state)
            assertTrue(result.errors.any { "signature is invalid" in it })
        } finally {
            fixture.file.delete()
        }
    }

    @Test
    fun rejectsPayloadPathTraversal() {
        val fixture = createBundle(payloadPath = "payload/../escape.bin")
        try {
            val result = PatchBundleArchiveInspector.inspect(
                fixture.file,
                expectedSignerFingerprint = fixture.fingerprint,
            )

            assertEquals(PatchBundleTrustState.REJECTED, result.state)
            assertTrue(result.errors.any { "unsafe path" in it })
        } finally {
            fixture.file.delete()
        }
    }

    @Test
    fun rejectsPatchForUnknownTargetPackage() {
        val fixture = createBundle(targetPackage = "com.example.unknown")
        try {
            val result = PatchBundleArchiveInspector.inspect(
                fixture.file,
                expectedSignerFingerprint = fixture.fingerprint,
            )

            assertEquals(PatchBundleTrustState.REJECTED, result.state)
            assertTrue(result.errors.any { "unsupported package" in it })
        } finally {
            fixture.file.delete()
        }
    }

    @Test
    fun rejectsUndeclaredArchiveFiles() {
        val fixture = createBundle(
            extraEntry = "payload/undeclared.bin" to "hidden".toByteArray(),
        )
        try {
            val result = PatchBundleArchiveInspector.inspect(
                fixture.file,
                expectedSignerFingerprint = fixture.fingerprint,
            )

            assertEquals(PatchBundleTrustState.REJECTED, result.state)
            assertTrue(result.errors.any { "undeclared files" in it })
        } finally {
            fixture.file.delete()
        }
    }

    private fun createBundle(
        targetPackage: String = "com.google.android.youtube",
        payloadPath: String = "payload/youtube.bin",
        manifestPayload: ByteArray = "expected patch payload".toByteArray(),
        archivePayload: ByteArray = manifestPayload,
        signWrongManifest: Boolean = false,
        extraEntry: Pair<String, ByteArray>? = null,
    ): BundleFixture {
        val keyPair = KeyPairGenerator.getInstance("EC")
            .apply { initialize(256) }
            .generateKeyPair()
        val manifestBytes = buildManifest(
            targetPackage = targetPackage,
            payloadPath = payloadPath,
            payload = manifestPayload,
        )
        val signatureBytes = signManifest(keyPair, manifestBytes, signWrongManifest)
        val signatureJson = JsonObject().apply {
            addProperty("algorithm", "SHA256withECDSA")
            addProperty("publicKey", Base64.getEncoder().encodeToString(keyPair.public.encoded))
            addProperty("signature", Base64.getEncoder().encodeToString(signatureBytes))
        }.toString().toByteArray(StandardCharsets.UTF_8)

        val file = Files.createTempFile("kirin-bundle-test-", ".zip").toFile()
        ZipOutputStream(file.outputStream().buffered()).use { zip ->
            zip.putNextEntry(ZipEntry(PatchBundleArchiveInspector.MANIFEST_PATH))
            zip.write(manifestBytes)
            zip.closeEntry()

            zip.putNextEntry(ZipEntry(PatchBundleArchiveInspector.SIGNATURE_PATH))
            zip.write(signatureJson)
            zip.closeEntry()

            zip.putNextEntry(ZipEntry(payloadPath))
            zip.write(archivePayload)
            zip.closeEntry()

            extraEntry?.let { (path, bytes) ->
                zip.putNextEntry(ZipEntry(path))
                zip.write(bytes)
                zip.closeEntry()
            }
        }

        return BundleFixture(
            file = file,
            fingerprint = sha256(keyPair.public.encoded),
        )
    }

    private fun buildManifest(
        targetPackage: String,
        payloadPath: String,
        payload: ByteArray,
    ): ByteArray {
        val patch = JsonObject().apply {
            addProperty("id", "youtube.sample")
            addProperty("targetPackage", targetPackage)
            addProperty("name", "Sample patch")
            addProperty("description", "A signed test bundle definition.")
            addProperty("version", "1.0.0")
        }
        val payloadEntry = JsonObject().apply {
            addProperty("path", payloadPath)
            addProperty("sizeBytes", payload.size)
            addProperty("sha256", sha256(payload))
        }
        val root = JsonObject().apply {
            addProperty("schemaVersion", 1)
            addProperty("bundleId", "youtube.sample")
            addProperty("name", "YouTube test bundle")
            addProperty("version", "1.0.0")
            addProperty("patchApiVersion", PatchBundleArchiveInspector.PATCH_API_VERSION)
            add("patches", JsonArray().apply { add(patch) })
            add("payloads", JsonArray().apply { add(payloadEntry) })
        }
        return root.toString().toByteArray(StandardCharsets.UTF_8)
    }

    private fun signManifest(
        keyPair: KeyPair,
        manifest: ByteArray,
        signWrongManifest: Boolean,
    ): ByteArray {
        val bytesToSign = if (signWrongManifest) {
            manifest + "tampered".toByteArray(StandardCharsets.UTF_8)
        } else {
            manifest
        }
        return Signature.getInstance("SHA256withECDSA").run {
            initSign(keyPair.private)
            update(bytesToSign)
            sign()
        }
    }

    private fun sha256(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256")
            .digest(bytes)
            .joinToString(separator = "") { byte ->
                (byte.toInt() and 0xff).toString(16).padStart(2, '0')
            }

    private data class BundleFixture(
        val file: File,
        val fingerprint: String,
    )
}
