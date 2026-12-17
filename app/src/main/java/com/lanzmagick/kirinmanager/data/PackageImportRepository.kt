package com.lanzmagick.kirinmanager.data

import android.content.Context
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.content.pm.Signature
import android.net.Uri
import android.os.Build
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.util.UUID

data class ImportedPackage(
    val fileName: String,
    val packageName: String,
    val appName: String,
    val versionName: String,
    val versionCode: Long,
    val fileSizeBytes: Long,
    val certificateSha256: List<String>,
    val splitNames: List<String>,
    val importedAt: Long,
)

class PackageImportException(
    message: String,
    cause: Throwable? = null,
) : IOException(message, cause)

/**
 * Copies user-selected APKs into private app storage and reads package metadata.
 *
 * Imported files are never executed by this repository. Package parsing is
 * delegated to Android PackageManager after a bounded copy to local storage.
 */
class PackageImportRepository(context: Context) {

    private val appContext = context.applicationContext
    private val packageManager = appContext.packageManager
    private val importsDirectory = File(appContext.filesDir, IMPORT_DIRECTORY)

    suspend fun importApk(uri: Uri): ImportedPackage = withContext(Dispatchers.IO) {
        ensureImportsDirectory()

        val stagingFile = File.createTempFile("import-", ".tmp", importsDirectory)
        var destinationFile: File? = null

        try {
            val input = appContext.contentResolver.openInputStream(uri)
                ?: throw PackageImportException("The selected file could not be opened.")

            input.use { source ->
                stagingFile.outputStream().buffered().use { output ->
                    val buffer = ByteArray(COPY_BUFFER_SIZE)
                    var totalBytes = 0L

                    while (true) {
                        val count = source.read(buffer)
                        if (count < 0) break

                        totalBytes += count
                        if (totalBytes > MAX_APK_SIZE_BYTES) {
                            throw PackageImportException("APK exceeds the 1 GiB import limit.")
                        }

                        output.write(buffer, 0, count)
                    }
                }
            }

            if (stagingFile.length() == 0L) {
                throw PackageImportException("The selected file is empty.")
            }

            val parsedPackage = inspectApk(stagingFile)
                ?: throw PackageImportException("The selected file is not a valid APK package.")

            val safePackageName = parsedPackage.packageName.replace(
                UNSAFE_FILE_NAME_PATTERN,
                "_",
            )
            val outputName = "$safePackageName-${parsedPackage.versionCode}-${UUID.randomUUID()}.apk"
            destinationFile = File(importsDirectory, outputName)

            if (!stagingFile.renameTo(destinationFile)) {
                stagingFile.copyTo(destinationFile, overwrite = false)
                if (!stagingFile.delete()) {
                    destinationFile.delete()
                    throw PackageImportException("Could not finalize the imported APK file.")
                }
            }

            inspectApk(destinationFile)
                ?: throw PackageImportException("The imported APK could not be verified after copying.")
        } catch (exception: Exception) {
            stagingFile.delete()
            destinationFile?.delete()
            throw exception
        }
    }

    suspend fun listImportedPackages(): List<ImportedPackage> = withContext(Dispatchers.IO) {
        if (!importsDirectory.exists() && !importsDirectory.mkdirs()) {
            return@withContext emptyList()
        }

        importsDirectory.listFiles()
            ?.asSequence()
            ?.filter { file ->
                file.isFile && file.extension.equals(APK_EXTENSION, ignoreCase = true)
            }
            ?.mapNotNull { file ->
                runCatching { inspectApk(file) }.getOrNull()
            }
            ?.sortedByDescending(ImportedPackage::importedAt)
            ?.toList()
            .orEmpty()
    }

    suspend fun removeImportedPackage(fileName: String): Boolean = withContext(Dispatchers.IO) {
        if (fileName.isBlank() || File(fileName).name != fileName) {
            return@withContext false
        }

        val directory = importsDirectory.canonicalFile
        val candidate = File(importsDirectory, fileName).canonicalFile
        if (candidate.parentFile != directory || !candidate.isFile) {
            return@withContext false
        }

        candidate.delete()
    }

    private fun ensureImportsDirectory() {
        if (!importsDirectory.exists() && !importsDirectory.mkdirs()) {
            throw PackageImportException("Could not create the private APK storage directory.")
        }
        if (!importsDirectory.isDirectory) {
            throw PackageImportException("The APK storage path is not a directory.")
        }
    }

    private fun inspectApk(file: File): ImportedPackage? {
        if (!file.isFile || file.length() <= 0L) return null

        val flags = PackageManager.GET_META_DATA or signingFlags()
        val packageInfo = readPackageInfo(file, flags) ?: return null
        val applicationInfo = packageInfo.applicationInfo ?: return null

        applicationInfo.sourceDir = file.absolutePath
        applicationInfo.publicSourceDir = file.absolutePath

        val packageName = packageInfo.packageName
            ?.takeIf(String::isNotBlank)
            ?: return null

        val appName = runCatching {
            applicationInfo.loadLabel(packageManager).toString()
        }.getOrDefault(packageName).ifBlank { packageName }

        val versionCode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            packageInfo.longVersionCode
        } else {
            @Suppress("DEPRECATION")
            packageInfo.versionCode.toLong()
        }

        return ImportedPackage(
            fileName = file.name,
            packageName = packageName,
            appName = appName,
            versionName = packageInfo.versionName.orEmpty().ifBlank { "Unknown" },
            versionCode = versionCode,
            fileSizeBytes = file.length(),
            certificateSha256 = readCertificateDigests(packageInfo),
            splitNames = packageInfo.splitNames?.toList().orEmpty(),
            importedAt = file.lastModified(),
        )
    }

    private fun readPackageInfo(file: File, flags: Int): PackageInfo? {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            packageManager.getPackageArchiveInfo(
                file.absolutePath,
                PackageManager.PackageInfoFlags.of(flags.toLong()),
            )
        } else {
            @Suppress("DEPRECATION")
            packageManager.getPackageArchiveInfo(file.absolutePath, flags)
        }
    }

    private fun signingFlags(): Int {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            PackageManager.GET_SIGNING_CERTIFICATES
        } else {
            @Suppress("DEPRECATION")
            PackageManager.GET_SIGNATURES
        }
    }

    private fun readCertificateDigests(packageInfo: PackageInfo): List<String> {
        val signatures: List<Signature> = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            packageInfo.signingInfo?.apkContentsSigners?.toList().orEmpty()
        } else {
            @Suppress("DEPRECATION")
            packageInfo.signatures?.toList().orEmpty()
        }

        return signatures
            .map { signature ->
                MessageDigest.getInstance(SHA_256)
                    .digest(signature.toByteArray())
                    .joinToString(separator = "") { byte ->
                        (byte.toInt() and 0xff).toString(16).padStart(2, '0').uppercase()
                    }
            }
            .distinct()
            .sorted()
    }

    private companion object {
        const val IMPORT_DIRECTORY = "imported-apks"
        const val APK_EXTENSION = "apk"
        const val SHA_256 = "SHA-256"
        const val COPY_BUFFER_SIZE = 64 * 1024
        const val MAX_APK_SIZE_BYTES = 1024L * 1024L * 1024L

        val UNSAFE_FILE_NAME_PATTERN = Regex("[^A-Za-z0-9._-]")
    }
}
