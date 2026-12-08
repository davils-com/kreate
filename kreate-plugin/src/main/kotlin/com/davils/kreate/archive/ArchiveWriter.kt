/*
 * Copyright 2026 Davils
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package com.davils.kreate.archive

import java.io.InputStream
import java.nio.file.FileAlreadyExistsException
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.Path
import java.nio.file.StandardOpenOption
import java.nio.file.attribute.PosixFilePermission

private const val PARENT_SEGMENT: String = ".."

private const val POSIX_VIEW: String = "posix"

private const val KEPT_MODE_BITS: Int = 0x1ED

private const val OWNER_READ_WRITE: Int = 0x180

private const val HIGHEST_PERMISSION_BIT: Int = 8

internal class ArchiveWriter(private val root: Path) {
    private val realRoot: Path = root.toRealPath()
    private val writtenNames = mutableSetOf<String>()
    private val symbolicLinks = linkedMapOf<String, String>()
    private var entries = 0
    private var bytes = 0L

    fun directory(name: String) {
        val path = pathOf(name)
        Files.createDirectories(path)
        record(name)
    }

    fun file(name: String, mode: Int, content: InputStream) {
        val path = writablePathOf(name)
        val written = Files.newOutputStream(path, StandardOpenOption.CREATE_NEW).use(content::copyTo)
        applyMode(path, mode)
        bytes += written
        record(name)
    }

    fun hardLink(name: String, target: String) {
        val existing = pathOf(target)
        if (!Files.isRegularFile(existing, LinkOption.NOFOLLOW_LINKS)) {
            throw ArchiveException.Malformed("A hard link in the archive names no file extracted before it.")
        }

        Files.createLink(writablePathOf(name), existing)
        record(name)
    }

    fun symbolicLink(name: String, target: String) {
        pathOf(name)
        val issue = ArchivePathInspector.inspect(target)
        if (issue != null && issue != ArchivePathIssue.TRAVERSAL) {
            throw ArchiveException.Malformed("A symbolic link in the archive points to an absolute or unsafe path.")
        }

        symbolicLinks[keyOf(name)] = target
        entries++
    }

    fun finish(): ArchiveExtraction {
        checkLinks()
        symbolicLinks.forEach { (name, target) -> createSymbolicLink(name, target) }
        symbolicLinks.keys.forEach { name -> checkResolvedLink(pathOf(name)) }
        return ArchiveExtraction(entries, bytes)
    }

    private fun checkResolvedLink(link: Path) {
        val target = link.parent.resolve(Files.readSymbolicLink(link))
        val existing = generateSequence(target) { path -> path.parent }.first { path -> Files.exists(path) }
        val missing = (existing.nameCount until target.nameCount).map { index -> target.getName(index).toString() }
        val leavesThroughMissing = PARENT_SEGMENT in missing
        if (leavesThroughMissing || !existing.toRealPath().startsWith(realRoot)) {
            throw ArchiveException.Malformed("A symbolic link in the archive resolves outside the target.")
        }
    }

    private fun checkLinks() {
        val resolver = ArchiveLinkResolver(symbolicLinks)
        val names = writtenNames + symbolicLinks.keys
        val belowLink = names.any { name -> parentsOf(name).any(symbolicLinks::containsKey) }
        val replacesEntry = symbolicLinks.keys.any(writtenNames::contains)
        if (belowLink || replacesEntry) {
            throw ArchiveException.Malformed("An archive entry lies below or in place of a symbolic link.")
        }
        if (!symbolicLinks.keys.all(resolver::staysInside)) {
            throw ArchiveException.Malformed("A symbolic link in the archive resolves outside the target.")
        }
    }

    private fun createSymbolicLink(name: String, target: String) {
        val path = pathOf(name)
        val parent = Files.createDirectories(path.parent)
        val expectedParent = realRoot.resolve(root.relativize(parent))
        if (parent.toRealPath() != expectedParent) {
            throw ArchiveException.Malformed("A symbolic link in the archive lies below another link.")
        }

        try {
            Files.createSymbolicLink(path, path.fileSystem.getPath(target))
        } catch (cause: FileAlreadyExistsException) {
            throw ArchiveException.Malformed("A symbolic link in the archive replaces another entry.", cause)
        }
    }

    private fun writablePathOf(name: String): Path {
        val path = pathOf(name)
        if (path == root) throw ArchiveException.Malformed("An archive entry names the target itself.")
        Files.createDirectories(path.parent)
        Files.deleteIfExists(path)
        return path
    }

    private fun pathOf(name: String): Path {
        if (ArchivePathInspector.inspect(name) != null) {
            throw ArchiveException.Malformed("An archive entry has an absolute or unsafe path.")
        }
        return root.resolve(keyOf(name))
    }

    private fun record(name: String) {
        writtenNames += keyOf(name)
        entries++
    }

    private fun applyMode(path: Path, mode: Int) {
        val views = path.fileSystem.supportedFileAttributeViews()
        if (POSIX_VIEW !in views) return

        val bits = mode and KEPT_MODE_BITS or OWNER_READ_WRITE
        val permissions = PosixFilePermission.entries.filter { permission ->
            bits and (1 shl HIGHEST_PERMISSION_BIT - permission.ordinal) != 0
        }
        Files.setPosixFilePermissions(path, permissions.toSet())
    }

    private fun keyOf(name: String): String = archiveSegmentsOf(name).joinToString(ARCHIVE_SEPARATOR)

    private fun parentsOf(name: String): List<String> {
        val segments = name.split(ARCHIVE_SEPARATOR)
        return (1 until segments.size).map { count -> segments.take(count).joinToString(ARCHIVE_SEPARATOR) }
    }
}
