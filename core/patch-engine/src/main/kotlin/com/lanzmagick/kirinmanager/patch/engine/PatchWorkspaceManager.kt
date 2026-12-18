package com.lanzmagick.kirinmanager.patch.engine

import java.io.IOException
import java.nio.file.FileVisitResult
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.Path
import java.nio.file.Paths
import java.nio.file.SimpleFileVisitor
import java.nio.file.attribute.BasicFileAttributes
import java.util.UUID

/**
 * Owns isolated temporary directories used by a single patch job.
 *
 * Workspaces must be direct children of [rootDirectory] and use a generated
 * "job-" directory name. File resolution rejects traversal and symbolic links.
 * Cleanup walks without FOLLOW_LINKS so linked targets outside the workspace
 * are never traversed or deleted.
 *
 * This class provides filesystem containment, not a sandbox for hostile code
 * executing in the same process. Patch implementations must still be trusted.
 */
class PatchWorkspaceManager(rootDirectory: Path) {

    private val configuredRoot = rootDirectory.toAbsolutePath().normalize()

    /**
     * Creates a new private workspace. The optional ID is useful for tests and
     * deterministic job tracking; production callers should normally omit it.
     */
    @Throws(IOException::class)
    fun createWorkspace(jobId: String = UUID.randomUUID().toString()): Path {
        require(isValidJobId(jobId)) { "Invalid patch job ID." }

        val root = ensureRoot(createIfMissing = true)
        val workspace = root.resolve("job-$jobId")

        Files.createDirectory(workspace)
        return workspace
    }

    /**
     * Resolves a relative path inside an existing workspace.
     *
     * Existing symbolic links in any path segment are rejected. The returned
     * path may not exist yet, allowing callers to create an output file safely.
     */
    @Throws(IOException::class)
    fun resolveFile(workspace: Path, relativePath: String): Path {
        val verifiedWorkspace = validateWorkspace(workspace)

        require(relativePath.isNotBlank()) { "Relative path must not be blank." }
        require(!relativePath.startsWith('/')) { "Absolute paths are not allowed." }
        require(!relativePath.contains('\\')) { "Backslashes are not allowed in workspace paths." }
        require(!relativePath.contains(':')) { "Drive-qualified paths are not allowed." }

        val relative = try {
            Paths.get(relativePath)
        } catch (exception: RuntimeException) {
            throw IllegalArgumentException("Invalid workspace-relative path.", exception)
        }

        require(!relative.isAbsolute) { "Absolute paths are not allowed." }
        require(relative.nameCount > 0) { "Relative path must identify a file." }
        require(relative.none { segment ->
            segment.toString().isBlank() || segment.toString() == "." || segment.toString() == ".."
        }) { "Path traversal segments are not allowed." }

        val target = verifiedWorkspace.resolve(relative).normalize()
        require(target != verifiedWorkspace && target.startsWith(verifiedWorkspace)) {
            "Resolved path is outside the patch workspace."
        }

        var current = verifiedWorkspace
        for (segment in relative) {
            current = current.resolve(segment)
            if (Files.isSymbolicLink(current)) {
                throw IOException("Symbolic links are not allowed in patch workspace paths.")
            }
        }

        return target
    }

    /**
     * Removes only the selected direct-child job workspace.
     *
     * Symbolic links within the workspace are deleted as links. Their targets
     * are not followed. Failure to remove any entry is propagated to the caller.
     */
    @Throws(IOException::class)
    fun cleanupWorkspace(workspace: Path) {
        val verifiedWorkspace = validateWorkspace(workspace)

        Files.walkFileTree(
            verifiedWorkspace,
            object : SimpleFileVisitor<Path>() {
                override fun visitFile(
                    file: Path,
                    attributes: BasicFileAttributes,
                ): FileVisitResult {
                    Files.delete(file)
                    return FileVisitResult.CONTINUE
                }

                override fun visitFileFailed(
                    file: Path,
                    exception: IOException,
                ): FileVisitResult {
                    throw exception
                }

                override fun postVisitDirectory(
                    directory: Path,
                    exception: IOException?,
                ): FileVisitResult {
                    if (exception != null) throw exception
                    Files.delete(directory)
                    return FileVisitResult.CONTINUE
                }
            },
        )
    }

    private fun validateWorkspace(candidatePath: Path): Path {
        val root = ensureRoot(createIfMissing = false)
        val candidate = candidatePath.toAbsolutePath().normalize()

        require(candidate.parent == root) {
            "Only direct child patch workspaces can be accessed."
        }
        require(isValidWorkspaceName(candidate.fileName?.toString().orEmpty())) {
            "Path is not a KirinManager patch workspace."
        }

        if (Files.isSymbolicLink(candidate)) {
            throw IOException("Patch workspace must not be a symbolic link.")
        }
        if (!Files.isDirectory(candidate, LinkOption.NOFOLLOW_LINKS)) {
            throw IOException("Patch workspace does not exist or is not a directory.")
        }

        val realWorkspace = candidate.toRealPath()
        if (realWorkspace.parent != root) {
            throw IOException("Patch workspace resolves outside the configured root.")
        }
        return realWorkspace
    }

    private fun ensureRoot(createIfMissing: Boolean): Path {
        if (createIfMissing) {
            Files.createDirectories(configuredRoot)
        }
        if (Files.isSymbolicLink(configuredRoot)) {
            throw IOException("Patch workspace root must not be a symbolic link.")
        }
        if (!Files.isDirectory(configuredRoot, LinkOption.NOFOLLOW_LINKS)) {
            throw IOException("Patch workspace root is not an accessible directory.")
        }

        return configuredRoot.toRealPath()
    }

    private fun isValidWorkspaceName(name: String): Boolean {
        if (!name.startsWith(WORKSPACE_PREFIX)) return false
        return isValidJobId(name.removePrefix(WORKSPACE_PREFIX))
    }

    private fun isValidJobId(jobId: String): Boolean =
        JOB_ID_PATTERN.matches(jobId)

    private companion object {
        const val WORKSPACE_PREFIX = "job-"
        val JOB_ID_PATTERN = Regex("[A-Za-z0-9][A-Za-z0-9._-]{0,63}")
    }
}
