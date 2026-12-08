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

import java.io.BufferedInputStream
import java.io.IOException
import java.io.InputStream
import java.nio.file.Files
import java.nio.file.Path
import kotlin.io.path.ExperimentalPathApi
import kotlin.io.path.deleteRecursively

private const val STAGING_SUFFIX: String = "-extracting-"

private const val RETIRED_SUFFIX: String = "-replaced-"

internal class ArchiveExtractor(private val limits: ArchiveLimits) {
    fun extractTarGz(archive: Path, target: Path): ArchiveExtraction = extractInto(target) { writer ->
        val reader = TarArchiveReader(ArchiveBudget(limits))
        Files.newInputStream(archive).use { raw ->
            reader.forEachStreamedGzipEntry(BufferedInputStream(raw)) { header, content ->
                write(writer, header, content)
            }
        }
    }

    private fun extractInto(target: Path, extract: (ArchiveWriter) -> Unit): ArchiveExtraction {
        val absoluteTarget = target.toAbsolutePath()
        val parent = Files.createDirectories(absoluteTarget.parent)
        val staging = Files.createTempDirectory(parent, "${absoluteTarget.fileName}$STAGING_SUFFIX")
        try {
            val writer = ArchiveWriter(staging)
            extract(writer)
            val extraction = writer.finish()
            replace(absoluteTarget, staging)
            return extraction
        } finally {
            deleteIfPresent(staging)
        }
    }

    private fun write(writer: ArchiveWriter, header: TarHeader, content: InputStream) {
        when (header.kind) {
            ArchiveEntryKind.FILE -> writer.file(header.name, header.mode, content)
            ArchiveEntryKind.DIRECTORY -> writer.directory(header.name)
            ArchiveEntryKind.SYMBOLIC_LINK -> writer.symbolicLink(header.name, linkTargetOf(header))
            ArchiveEntryKind.HARD_LINK -> writer.hardLink(header.name, linkTargetOf(header))
            ArchiveEntryKind.SPECIAL -> throw ArchiveException.Malformed("The archive holds a device or a pipe.")
        }
    }

    private fun linkTargetOf(header: TarHeader): String =
        header.linkTarget ?: throw ArchiveException.Malformed("A link in the archive names no target.")

    private fun replace(target: Path, staging: Path) {
        if (Files.notExists(target)) {
            Files.move(staging, target)
            return
        }

        val retired = Files.createTempDirectory(target.parent, "${target.fileName}$RETIRED_SUFFIX")
        try {
            val previous = retired.resolve(target.fileName)
            Files.move(target, previous)
            moveOrRestore(staging, target, previous)
        } finally {
            deleteIfPresent(retired)
        }
    }

    private fun moveOrRestore(staging: Path, target: Path, previous: Path) {
        try {
            Files.move(staging, target)
        } catch (cause: IOException) {
            Files.move(previous, target)
            throw cause
        }
    }

    @OptIn(ExperimentalPathApi::class)
    private fun deleteIfPresent(directory: Path) {
        if (Files.exists(directory)) directory.deleteRecursively()
    }
}
