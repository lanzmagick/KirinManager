package com.lanzmagick.kirinmanager.data

import android.content.Context
import android.content.SharedPreferences
import android.net.Uri
import com.lanzmagick.kirinmanager.patch.api.PatchBundleInspectionResult
import com.lanzmagick.kirinmanager.patch.api.PatchBundleTrustState
import com.lanzmagick.kirinmanager.patch.engine.BundleSignerTrustAction
import com.lanzmagick.kirinmanager.patch.engine.BundleSignerTrustManager
import com.lanzmagick.kirinmanager.patch.engine.PatchBundleArchiveInspector
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.util.Locale
import java.util.UUID

enum class BundleCandidateState { TRUST_REQUIRED, TRUSTED, SIGNER_CHANGED, REJECTED }
enum class BundleInstallState { INSTALLED, TRUST_REQUIRED, SIGNER_CHANGED, REJECTED, PERSISTENCE_FAILURE }

data class PatchBundleCandidate(
    val fileToken: String,
    val inspection: PatchBundleInspectionResult,
    val state: BundleCandidateState,
    val pinnedFingerprint: String?,
    val fileSizeBytes: Long,
) {
    val bundleId: String? get() = inspection.bundle?.id
    val patchCount: Int get() = inspection.bundle?.catalog?.patches?.size ?: 0
}

data class InstalledPatchBundle(
    val bundleId: String,
    val name: String,
    val version: String,
    val fileName: String,
    val signerFingerprint: String,
    val installedAt: Long,
    val fileSizeBytes: Long,
    val inspection: PatchBundleInspectionResult,
) {
    val patchCount: Int get() = inspection.bundle?.catalog?.patches?.size ?: 0
}

data class BundleInstallResult(
    val state: BundleInstallState,
    val candidate: PatchBundleCandidate?,
    val installedBundle: InstalledPatchBundle? = null,
    val message: String? = null,
)

class PatchBundleRepositoryException(message: String, cause: Throwable? = null) : IOException(message, cause)

/** Local bundle quarantine and metadata library. Payloads are never extracted or executed. */
class PatchBundleRepository(context: Context) {
    private val appContext = context.applicationContext
    private val preferences: SharedPreferences = appContext.getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE)
    private val trustManager = BundleSignerTrustManager(SharedPreferencesBundleSignerPinStore(appContext))
    private val root = File(appContext.filesDir, ROOT_DIRECTORY)
    private val pending = File(root, PENDING_DIRECTORY)
    private val installed = File(root, INSTALLED_DIRECTORY)

    suspend fun importCandidate(uri: Uri): PatchBundleCandidate = withContext(Dispatchers.IO) {
        ensureDirectories()
        val count = pending.listFiles().orEmpty().count { it.isFile && it.name.matches(PENDING_PATTERN) }
        if (count >= MAX_PENDING) throw PatchBundleRepositoryException("Too many pending bundles.")

        val file = File.createTempFile(PENDING_PREFIX, EXTENSION, pending)
        try {
            copyUriBounded(uri, file)
            val candidate = inspectCandidate(file)
            if (candidate.state == BundleCandidateState.REJECTED) {
                throw PatchBundleRepositoryException(
                    candidate.inspection.errors.joinToString("; ").ifBlank { "Patch bundle validation failed." },
                )
            }
            candidate
        } catch (cancelled: CancellationException) {
            file.delete()
            throw cancelled
        } catch (failure: Exception) {
            file.delete()
            if (failure is PatchBundleRepositoryException) throw failure
            throw PatchBundleRepositoryException("Could not import patch bundle: " + (failure.message ?: "read error"), failure)
        }
    }

    suspend fun listPendingCandidates(): List<PatchBundleCandidate> = withContext(Dispatchers.IO) {
        ensureDirectories()
        pending.listFiles().orEmpty()
            .filter { it.isFile && it.name.matches(PENDING_PATTERN) }
            .sortedBy(File::lastModified)
            .mapNotNull { file -> runCatching { inspectCandidate(file) }.getOrNull() }
    }

    suspend fun listInstalledBundles(): List<InstalledPatchBundle> = withContext(Dispatchers.IO) {
        ensureDirectories()
        readRecords().mapNotNull { record ->
            val file = installedFile(record.fileName) ?: return@mapNotNull null
            if (!file.isFile || file.length() !in 1L..PatchBundleArchiveInspector.MAX_ARCHIVE_BYTES) {
                return@mapNotNull null
            }
            val pin = trustManager.pinnedFingerprint(record.bundleId) ?: return@mapNotNull null
            val inspection = PatchBundleArchiveInspector.inspect(file, pin)
            val descriptor = inspection.bundle
            if (!inspection.isTrusted || descriptor == null ||
                descriptor.id != record.bundleId || descriptor.version != record.version
            ) return@mapNotNull null

            InstalledPatchBundle(
                descriptor.id,
                descriptor.name,
                descriptor.version,
                record.fileName,
                inspection.signerFingerprint.orEmpty(),
                record.installedAt,
                file.length(),
                inspection,
            )
        }
    }

    suspend fun installCandidate(fileToken: String, confirmedByUser: Boolean): BundleInstallResult =
        withContext(Dispatchers.IO) {
            val file = pendingFile(fileToken) ?: return@withContext rejected("Pending bundle not found.")
            val candidate = inspectCandidate(file)
            val descriptor = candidate.inspection.bundle
                ?: return@withContext rejected(candidate.inspection.errors.joinToString("; "), candidate)

            when (candidate.state) {
                BundleCandidateState.REJECTED ->
                    rejected(candidate.inspection.errors.joinToString("; "), candidate)

                BundleCandidateState.SIGNER_CHANGED ->
                    BundleInstallResult(
                        BundleInstallState.SIGNER_CHANGED,
                        candidate,
                        message = "Signer differs from the pinned key. Review key rotation separately.",
                    )

                BundleCandidateState.TRUSTED -> storeVerified(file, candidate)

                BundleCandidateState.TRUST_REQUIRED -> {
                    if (!confirmedByUser) {
                        BundleInstallResult(
                            BundleInstallState.TRUST_REQUIRED,
                            candidate,
                            message = "Confirm trust for this signing key before installation.",
                        )
                    } else {
                        val trust = trustManager.trustFirstUse(descriptor.id, candidate.inspection.signerFingerprint)
                        if (trust.action != BundleSignerTrustAction.TRUST_FIRST_USE) {
                            BundleInstallResult(
                                if (trust.action == BundleSignerTrustAction.PIN_CONFLICT) {
                                    BundleInstallState.SIGNER_CHANGED
                                } else {
                                    BundleInstallState.PERSISTENCE_FAILURE
                                },
                                candidate,
                                message = "Could not pin signer: " + trust.action,
                            )
                        } else {
                            storeVerified(file, candidate) { trustManager.revokePin(descriptor.id) }
                        }
                    }
                }
            }
        }

    suspend fun rotateCandidateAndInstall(
        fileToken: String,
        expectedCurrentFingerprint: String,
        confirmedByUser: Boolean,
    ): BundleInstallResult = withContext(Dispatchers.IO) {
        val file = pendingFile(fileToken) ?: return@withContext rejected("Pending bundle not found.")
        val candidate = inspectCandidate(file)
        val descriptor = candidate.inspection.bundle
            ?: return@withContext rejected(candidate.inspection.errors.joinToString("; "), candidate)
        if (candidate.state != BundleCandidateState.SIGNER_CHANGED) {
            return@withContext rejected("This bundle does not require a signer rotation.", candidate)
        }
        if (!confirmedByUser) {
            return@withContext BundleInstallResult(
                BundleInstallState.SIGNER_CHANGED,
                candidate,
                message = "Explicit approval is required before changing the pinned signer.",
            )
        }

        val oldPin = trustManager.pinnedFingerprint(descriptor.id)
        val expected = normalizeFingerprint(expectedCurrentFingerprint)
        if (oldPin == null || expected == null || oldPin != expected || candidate.pinnedFingerprint != oldPin) {
            return@withContext BundleInstallResult(
                BundleInstallState.SIGNER_CHANGED,
                candidate,
                message = "The current signer pin changed. Re-inspect this candidate.",
            )
        }

        val newPin = candidate.inspection.signerFingerprint
        val trust = trustManager.rotateKey(descriptor.id, oldPin, newPin)
        if (trust.action != BundleSignerTrustAction.KEY_ROTATION) {
            return@withContext BundleInstallResult(
                BundleInstallState.PERSISTENCE_FAILURE,
                candidate,
                message = "Could not rotate signer: " + trust.action,
            )
        }
        storeVerified(file, candidate) {
            trustManager.rotateKey(descriptor.id, newPin.orEmpty(), oldPin)
        }
    }

    suspend fun removePendingCandidate(fileToken: String): Boolean = withContext(Dispatchers.IO) {
        pendingFile(fileToken)?.delete() ?: false
    }

    suspend fun removeInstalledBundle(bundleId: String): Boolean = withContext(Dispatchers.IO) {
        if (!BUNDLE_ID_PATTERN.matches(bundleId)) return@withContext false
        val removed = removeRecordsAtomically(bundleId)
        if (removed.isEmpty()) return@withContext false
        removed.forEach { installedFile(it.fileName)?.delete() }
        trustManager.revokePin(bundleId)
        true
    }

    private fun inspectCandidate(file: File): PatchBundleCandidate {
        val raw = PatchBundleArchiveInspector.inspect(file)
        val descriptor = raw.bundle
        val pin = descriptor?.let { trustManager.pinnedFingerprint(it.id) }
        val state = when {
            raw.state == PatchBundleTrustState.REJECTED || descriptor == null -> BundleCandidateState.REJECTED
            pin == null -> BundleCandidateState.TRUST_REQUIRED
            pin == normalizeFingerprint(raw.signerFingerprint) -> BundleCandidateState.TRUSTED
            else -> BundleCandidateState.SIGNER_CHANGED
        }
        val inspection = when (state) {
            BundleCandidateState.TRUSTED -> raw.copy(state = PatchBundleTrustState.TRUSTED, errors = emptyList())
            BundleCandidateState.TRUST_REQUIRED -> raw.copy(state = PatchBundleTrustState.TRUST_REQUIRED, errors = emptyList())
            BundleCandidateState.SIGNER_CHANGED -> raw.copy(
                state = PatchBundleTrustState.REJECTED,
                errors = listOf(
                    "Signer changed. Pinned: $pin; candidate: " +
                        (raw.signerFingerprint ?: "unavailable") + ".",
                ),
            )
            BundleCandidateState.REJECTED -> raw
        }
        return PatchBundleCandidate(file.name, inspection, state, pin, file.length())
    }

    private fun storeVerified(
        source: File,
        candidate: PatchBundleCandidate,
        rollbackPin: () -> Unit = {},
    ): BundleInstallResult {
        val descriptor = candidate.inspection.bundle ?: return rejected("Bundle metadata is missing.", candidate)
        val pin = trustManager.pinnedFingerprint(descriptor.id)
            ?: return persistenceFailure(candidate, "Signer pin is missing.", rollbackPin)

        val beforeMove = PatchBundleArchiveInspector.inspect(source, pin)
        if (!beforeMove.isTrusted || beforeMove.bundle?.id != descriptor.id) {
            rollbackPin()
            return rejected(
                beforeMove.errors.joinToString("; ").ifBlank { "Bundle failed signer verification." },
                candidate,
            )
        }

        ensureDirectories()
        val destination = File(installed, descriptor.id + "-" + UUID.randomUUID() + EXTENSION)
        if (!moveFile(source, destination)) {
            rollbackPin()
            return persistenceFailure(candidate, "Could not move the verified bundle into private storage.")
        }

        val stored = PatchBundleArchiveInspector.inspect(destination, pin)
        if (!stored.isTrusted || stored.bundle?.id != descriptor.id) {
            restorePending(destination, source)
            rollbackPin()
            return rejected(
                stored.errors.joinToString("; ").ifBlank { "Stored bundle failed verification." },
                candidate,
            )
        }

        val record = BundleRecord(descriptor.id, descriptor.version, destination.name, System.currentTimeMillis())
        val update = try {
            replaceRecordAtomically(record)
        } catch (failure: Exception) {
            restorePending(destination, source)
            rollbackPin()
            return persistenceFailure(candidate, failure.message ?: "Installed bundle index is invalid.")
        }
        if (!update.committed) {
            restorePending(destination, source)
            rollbackPin()
            return persistenceFailure(candidate, "Could not commit the installed bundle index.")
        }

        // Keep the previous verified file until the replacement is stored and indexed.
        update.replacedFiles.forEach { installedFile(it.fileName)?.delete() }
        val storedBundle = InstalledPatchBundle(
            descriptor.id,
            descriptor.name,
            descriptor.version,
            destination.name,
            stored.signerFingerprint.orEmpty(),
            record.installedAt,
            destination.length(),
            stored,
        )
        return BundleInstallResult(BundleInstallState.INSTALLED, candidate, storedBundle)
    }

    private fun copyUriBounded(uri: Uri, destination: File) {
        val input = appContext.contentResolver.openInputStream(uri)
            ?: throw PatchBundleRepositoryException("Android could not open the selected bundle.")
        var total = 0L
        input.buffered().use { source ->
            FileOutputStream(destination, false).buffered().use { output ->
                val buffer = ByteArray(COPY_BUFFER_SIZE)
                while (true) {
                    val count = source.read(buffer)
                    if (count < 0) break
                    total += count
                    if (total > PatchBundleArchiveInspector.MAX_ARCHIVE_BYTES) {
                        throw PatchBundleRepositoryException("Patch bundle exceeds the 256 MiB import limit.")
                    }
                    output.write(buffer, 0, count)
                }
                output.flush()
            }
        }
        if (total == 0L) throw PatchBundleRepositoryException("Selected patch bundle is empty.")
    }

    private fun ensureDirectories() {
        if (!root.exists() && !root.mkdirs()) throw PatchBundleRepositoryException("Cannot create bundle storage.")
        if (!pending.exists() && !pending.mkdirs()) throw PatchBundleRepositoryException("Cannot create pending storage.")
        if (!installed.exists() && !installed.mkdirs()) throw PatchBundleRepositoryException("Cannot create installed storage.")
        val filesRoot = appContext.filesDir.canonicalFile
        if (!root.isDirectory || !pending.isDirectory || !installed.isDirectory ||
            root.canonicalFile.parentFile != filesRoot ||
            pending.canonicalFile.parentFile != root.canonicalFile ||
            installed.canonicalFile.parentFile != root.canonicalFile
        ) throw PatchBundleRepositoryException("Bundle storage path failed its safety check.")
    }

    private fun pendingFile(token: String): File? {
        if (!token.matches(PENDING_PATTERN)) return null
        val directory = runCatching { pending.canonicalFile }.getOrNull() ?: return null
        val file = runCatching { File(pending, token).canonicalFile }.getOrNull() ?: return null
        return file.takeIf { it.parentFile == directory }
    }

    private fun installedFile(name: String): File? {
        if (!name.matches(INSTALLED_PATTERN)) return null
        val directory = runCatching { installed.canonicalFile }.getOrNull() ?: return null
        val file = runCatching { File(installed, name).canonicalFile }.getOrNull() ?: return null
        return file.takeIf { it.parentFile == directory }
    }

    private fun moveFile(source: File, destination: File): Boolean {
        if (source.renameTo(destination)) return true
        return runCatching {
            source.copyTo(destination, overwrite = false)
            if (source.length() == destination.length() && source.delete()) true
            else {
                destination.delete()
                false
            }
        }.getOrDefault(false)
    }

    private fun restorePending(stored: File, original: File) {
        if (!stored.exists() || original.exists()) return
        if (!stored.renameTo(original)) {
            runCatching {
                stored.copyTo(original, overwrite = false)
                stored.delete()
            }
        }
    }

    private fun readRecords(): List<BundleRecord> = synchronized(lock) { readRecordsLocked() }

    private fun readRecordsLocked(): List<BundleRecord> {
        val raw = preferences.getString(RECORDS_KEY, "[]") ?: "[]"
        val array = try {
            JSONArray(raw)
        } catch (failure: Exception) {
            throw PatchBundleRepositoryException("Installed bundle index is malformed.", failure)
        }
        val records = (0 until array.length()).map { index ->
            val item = array.optJSONObject(index)
                ?: throw PatchBundleRepositoryException("Installed bundle index contains an invalid entry.")
            val id = item.optString("bundleId").trim()
            val version = item.optString("version").trim()
            val fileName = item.optString("fileName").trim()
            val installedAt = item.optLong("installedAt", 0L)
            if (!BUNDLE_ID_PATTERN.matches(id) || version.isBlank() ||
                !fileName.matches(INSTALLED_PATTERN) || installedAt <= 0L
            ) throw PatchBundleRepositoryException("Installed bundle index contains invalid metadata.")
            BundleRecord(id, version, fileName, installedAt)
        }
        if (records.map(BundleRecord::bundleId).distinct().size != records.size) {
            throw PatchBundleRepositoryException("Installed bundle index contains duplicate IDs.")
        }
        return records
    }

    private fun writeRecordsLocked(records: List<BundleRecord>): Boolean {
        val array = JSONArray()
        records.forEach { record ->
            array.put(
                JSONObject()
                    .put("bundleId", record.bundleId)
                    .put("version", record.version)
                    .put("fileName", record.fileName)
                    .put("installedAt", record.installedAt),
            )
        }
        return preferences.edit().putString(RECORDS_KEY, array.toString()).commit()
    }

    private fun replaceRecordAtomically(record: BundleRecord): RecordUpdate = synchronized(lock) {
        val current = readRecordsLocked()
        val replaced = current.filter { it.bundleId == record.bundleId }
        val next = current.filterNot { it.bundleId == record.bundleId } + record
        RecordUpdate(writeRecordsLocked(next), replaced)
    }

    private fun removeRecordsAtomically(bundleId: String): List<BundleRecord> = synchronized(lock) {
        val current = readRecordsLocked()
        val removed = current.filter { it.bundleId == bundleId }
        if (removed.isEmpty() || !writeRecordsLocked(current.filterNot { it.bundleId == bundleId })) {
            emptyList()
        } else {
            removed
        }
    }

    private fun rejected(message: String, candidate: PatchBundleCandidate? = null) =
        BundleInstallResult(BundleInstallState.REJECTED, candidate, message = message)

    private fun persistenceFailure(
        candidate: PatchBundleCandidate,
        message: String,
        rollbackPin: () -> Unit = {},
    ): BundleInstallResult {
        rollbackPin()
        return BundleInstallResult(BundleInstallState.PERSISTENCE_FAILURE, candidate, message = message)
    }

    private fun normalizeFingerprint(value: String): String? =
        value.replace(":", "").trim().uppercase(Locale.ROOT).takeIf(FINGERPRINT_PATTERN::matches)

    private data class BundleRecord(
        val bundleId: String,
        val version: String,
        val fileName: String,
        val installedAt: Long,
    )
    private data class RecordUpdate(
        val committed: Boolean,
        val replacedFiles: List<BundleRecord>,
    )

    private companion object {
        const val PREFERENCES_NAME = "kirin_patch_bundles"
        const val RECORDS_KEY = "installed_bundles"
        const val ROOT_DIRECTORY = "patch-bundles"
        const val PENDING_DIRECTORY = "pending"
        const val INSTALLED_DIRECTORY = "installed"
        const val PENDING_PREFIX = "pending-"
        const val EXTENSION = ".kpb"
        const val COPY_BUFFER_SIZE = 16 * 1024
        const val MAX_PENDING = 20
        val BUNDLE_ID_PATTERN = Regex("[a-z0-9][a-z0-9._-]{0,95}")
        val PENDING_PATTERN = Regex("pending-[A-Za-z0-9_-]{6,32}\\.kpb")
        val INSTALLED_PATTERN = Regex("[a-z0-9][a-z0-9._-]{0,95}-[0-9a-fA-F-]{36}\\.kpb")
        val FINGERPRINT_PATTERN = Regex("[A-F0-9]{64}")
        val lock = Any()
    }
}
