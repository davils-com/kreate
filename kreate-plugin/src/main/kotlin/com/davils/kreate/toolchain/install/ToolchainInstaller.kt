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
package com.davils.kreate.toolchain.install

import com.davils.kreate.archive.ArchiveException
import com.davils.kreate.archive.ArchiveExtractor
import com.davils.kreate.toolchain.konan.isSafeArchiveSegment
import java.io.IOException
import java.nio.channels.FileChannel
import java.nio.channels.FileLock
import java.nio.channels.OverlappingFileLockException
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.Path
import java.nio.file.StandardOpenOption
import kotlin.io.path.ExperimentalPathApi
import kotlin.io.path.deleteRecursively
import kotlin.io.path.listDirectoryEntries

private const val ZIP_SUFFIX: String = ".zip"

private const val STAGING_PREFIX: String = ".kreate-"

private const val PREVIOUS_DIRECTORY: String = ".previous"

private const val LOCK_FILE: String = ".kreate-install.lock"

private const val LOCK_RETRY_MILLIS: Long = 100

internal class ToolchainInstaller(private val dependencies: Path, private val extractor: ArchiveExtractor) {
    fun install(archives: List<ResolvedArchive>): List<String> {
        Files.createDirectories(dependencies)
        val lockFile = dependencies.resolve(LOCK_FILE)
        return FileChannel.open(lockFile, StandardOpenOption.CREATE, StandardOpenOption.WRITE).use { channel ->
            lockWaiting(channel).use { installHoldingLock(archives) }
        }
    }

    private fun lockWaiting(channel: FileChannel): FileLock {
        var lock: FileLock? = null
        while (lock == null) {
            lock = channel.lockUnlessThisJvmHoldsIt()
            if (lock == null) Thread.sleep(LOCK_RETRY_MILLIS)
        }
        return lock
    }

    private fun FileChannel.lockUnlessThisJvmHoldsIt(): FileLock? =
        try {
            lock()
        } catch (_: OverlappingFileLockException) {
            null
        }

    private fun installHoldingLock(archives: List<ResolvedArchive>): List<String> {
        var installed = InstalledToolchain.read(dependencies).presentIn(dependencies)
        val removed = removeForeign(installed)
        installed.write(dependencies)

        archives.filterNot(installed::matches).forEach { archive ->
            extract(archive)
            installed = installed.with(archive)
            installed.write(dependencies)
        }
        return removed
    }

    private fun removeForeign(installed: InstalledToolchain): List<String> {
        val listed = InstalledToolchain.linesOf(dependencies.resolve(EXTRACTED_LIST))
        val foreign = listed.filter { name -> name !in installed.names && isSafeArchiveSegment(name) }
        foreign.forEach { name -> deleteIfPresent(dependencies.resolve(name)) }
        return foreign
    }

    private fun extract(archive: ResolvedArchive) {
        val staging = dependencies.resolve(STAGING_PREFIX + archive.name)
        try {
            extractArchive(archive, staging)
            val content = staging.resolve(archive.name)
            val holdsOnlyItsDirectory = staging.listDirectoryEntries() == listOf(content)
            if (!holdsOnlyItsDirectory || !Files.isDirectory(content, LinkOption.NOFOLLOW_LINKS)) {
                throw ArchiveException.Malformed(
                    "The toolchain archive ${archive.name} does not hold its own directory."
                )
            }
            replace(dependencies.resolve(archive.name), content, staging.resolve(PREVIOUS_DIRECTORY))
        } finally {
            deleteIfPresent(staging)
        }
    }

    private fun extractArchive(archive: ResolvedArchive, staging: Path) {
        val fileName = archive.file.fileName.toString()
        if (fileName.endsWith(ZIP_SUFFIX)) {
            extractor.extractZip(archive.file, staging)
            return
        }
        extractor.extractTarGz(archive.file, staging)
    }

    private fun replace(target: Path, content: Path, previous: Path) {
        val hadPrevious = Files.exists(target, LinkOption.NOFOLLOW_LINKS)
        if (hadPrevious) Files.move(target, previous)
        try {
            Files.move(content, target)
        } catch (cause: IOException) {
            if (hadPrevious) Files.move(previous, target)
            throw cause
        }
    }

    @OptIn(ExperimentalPathApi::class)
    private fun deleteIfPresent(directory: Path) {
        if (Files.exists(directory, LinkOption.NOFOLLOW_LINKS)) directory.deleteRecursively()
    }
}
