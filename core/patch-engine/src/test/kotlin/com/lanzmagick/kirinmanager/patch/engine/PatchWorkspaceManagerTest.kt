package com.lanzmagick.kirinmanager.patch.engine

import java.io.IOException
import java.nio.file.FileVisitResult
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.Path
import java.nio.file.SimpleFileVisitor
import java.nio.file.attribute.BasicFileAttributes
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class PatchWorkspaceManagerTest {

    private val temporaryRoots = mutableListOf<Path>()

    @AfterTest
    fun cleanUpTemporaryRoots() {
        temporaryRoots.forEach(::deleteTreeForTest)
        temporaryRoots.clear()
    }

    @Test
    fun createsDistinctWorkspaceDirectories() {
        val (root, manager) = newManager()
        val first = manager.createWorkspace("youtube")
        val second = manager.createWorkspace("instagram")

        assertEquals(root.toRealPath(), first.parent)
        assertTrue(Files.isDirectory(first))
        assertTrue(Files.isDirectory(second))
        assertFalse(first == second)
    }

    @Test
    fun rejectsUnsafeJobIds() {
        val (_, manager) = newManager()

        listOf("", ".", "..", "../outside", "bad/name", "bad\\name", "a".repeat(65)).forEach { id ->
            assertFailsWith<IllegalArgumentException> {
                manager.createWorkspace(id)
            }
        }
    }

    @Test
    fun rejectsDuplicateWorkspaceIds() {
        val (_, manager) = newManager()
        manager.createWorkspace("same")

        assertFailsWith<java.nio.file.FileAlreadyExistsException> {
            manager.createWorkspace("same")
        }
    }

    @Test
    fun resolvesNestedFilesOnlyInsideWorkspace() {
        val (_, manager) = newManager()
        val workspace = manager.createWorkspace("resolve")
        val resolved = manager.resolveFile(workspace, "patch/output/classes.dex")

        assertEquals(workspace.resolve("patch/output/classes.dex"), resolved)
        assertTrue(resolved.startsWith(workspace))
    }

    @Test
    fun rejectsAbsoluteAndTraversalPaths() {
        val (_, manager) = newManager()
        val workspace = manager.createWorkspace("traversal")

        listOf(
            "",
            " ",
            "/tmp/outside.dex",
            "../outside.dex",
            "patch/../../outside.dex",
            ".",
            "patch/./output.dex",
            "C:/outside.dex",
            "patch\\\\outside.dex",
        ).forEach { path ->
            assertFailsWith<IllegalArgumentException> {
                manager.resolveFile(workspace, path)
            }
        }
    }

    @Test
    fun refusesWorkspacesOutsideItsRoot() {
        val (_, manager) = newManager()
        manager.createWorkspace("root-ready")
        val outside = Files.createTempDirectory("kirin-outside-")
        temporaryRoots.add(outside)

        assertFailsWith<IllegalArgumentException> {
            manager.cleanupWorkspace(outside)
        }
    }

    @Test
    fun rejectsSymbolicLinkWorkspaceRoots() {
        val (root, manager) = newManager()
        manager.createWorkspace("root-ready")
        val outside = Files.createTempDirectory("kirin-linked-root-")
        temporaryRoots.add(outside)
        val link = root.resolve("job-linked")
        Files.createSymbolicLink(link, outside)

        assertFailsWith<IOException> {
            manager.cleanupWorkspace(link)
        }
        assertTrue(Files.isDirectory(outside))
    }

    @Test
    fun rejectsSymbolicLinksDuringFileResolution() {
        val (_, manager) = newManager()
        val workspace = manager.createWorkspace("linked-file")
        val outside = Files.createTempFile("kirin-outside-file-", ".txt")
        temporaryRoots.add(outside)

        Files.createSymbolicLink(workspace.resolve("external.txt"), outside)

        assertFailsWith<IOException> {
            manager.resolveFile(workspace, "external.txt")
        }
    }

    @Test
    fun cleanupDeletesOnlySelectedWorkspace() {
        val (_, manager) = newManager()
        val first = manager.createWorkspace("first")
        val second = manager.createWorkspace("second")
        Files.writeString(first.resolve("data.bin"), "temporary")
        Files.writeString(second.resolve("keep.bin"), "keep")

        manager.cleanupWorkspace(first)

        assertFalse(Files.exists(first, LinkOption.NOFOLLOW_LINKS))
        assertTrue(Files.exists(second.resolve("keep.bin")))
    }

    @Test
    fun cleanupDeletesSymlinkWithoutDeletingItsExternalTarget() {
        val (root, manager) = newManager()
        val workspace = manager.createWorkspace("symlink-cleanup")
        val outside = root.resolve("outside")
        Files.createDirectory(outside)
        val externalFile = outside.resolve("preserve.txt")
        Files.writeString(externalFile, "do not delete")
        val link = workspace.resolve("external")
        Files.createSymbolicLink(link, outside)

        manager.cleanupWorkspace(workspace)

        assertFalse(Files.exists(workspace, LinkOption.NOFOLLOW_LINKS))
        assertFalse(Files.exists(link, LinkOption.NOFOLLOW_LINKS))
        assertTrue(Files.exists(externalFile))
    }

    private fun newManager(): Pair<Path, PatchWorkspaceManager> {
        val temporary = Files.createTempDirectory("kirin-workspace-test-")
        temporaryRoots.add(temporary)
        val root = temporary.resolve("workspaces")
        return root to PatchWorkspaceManager(root)
    }

    private fun deleteTreeForTest(path: Path) {
        if (!Files.exists(path, LinkOption.NOFOLLOW_LINKS)) return

        Files.walkFileTree(
            path,
            object : SimpleFileVisitor<Path>() {
                override fun visitFile(
                    file: Path,
                    attributes: BasicFileAttributes,
                ): FileVisitResult {
                    Files.delete(file)
                    return FileVisitResult.CONTINUE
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
}
