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
package com.davils.kreate.toolchain.konan

import com.davils.kreate.archive.ArchiveBudget
import com.davils.kreate.archive.ArchiveLimits
import com.davils.kreate.archive.TarArchiveReader
import com.davils.kreate.archive.TarHeader
import com.davils.kreate.archive.archiveSegmentsOf
import java.io.BufferedInputStream
import java.io.ByteArrayInputStream
import java.nio.file.Files
import java.nio.file.Path
import java.util.zip.ZipEntry
import java.util.zip.ZipFile

private const val ZIP_SUFFIX: String = ".zip"

private const val PROPERTIES_DIRECTORY: String = "konan"

private const val PROPERTIES_FILE: String = "konan.properties"

private const val PROPERTIES_DEPTH: Int = 3

private const val MAX_PROPERTIES_BYTES: Int = 1024 * 1024

private const val MAX_DISTRIBUTION_BYTES: Long = 16L * 1024 * 1024 * 1024

private const val MAX_DISTRIBUTION_ENTRIES: Int = 1_000_000

private val DISTRIBUTION_LIMITS: ArchiveLimits = ArchiveLimits(
    maxExtractedBytes = MAX_DISTRIBUTION_BYTES,
    maxEntries = MAX_DISTRIBUTION_ENTRIES,
    maxBufferedBytes = MAX_PROPERTIES_BYTES
)

internal object KonanDistribution {
    fun propertiesOf(distribution: Path): KonanProperties {
        val bytes = requireNotNull(propertiesBytesOf(distribution)) {
            "The Kotlin/Native distribution holds no konan/konan.properties."
        }
        return KonanProperties.read(ByteArrayInputStream(bytes))
    }

    private fun propertiesBytesOf(distribution: Path): ByteArray? {
        val fileName = distribution.fileName.toString()
        if (fileName.endsWith(ZIP_SUFFIX)) return ZipFile(distribution.toFile()).use(::zipPropertiesOf)

        val reader = TarArchiveReader(ArchiveBudget(DISTRIBUTION_LIMITS))
        val entry = Files.newInputStream(distribution).use { stream ->
            reader.findGzipEntry(BufferedInputStream(stream), ::isPropertiesEntry)
        }
        return entry?.bytes
    }

    private fun zipPropertiesOf(zip: ZipFile): ByteArray? {
        val entries = zip.entries()
        val entry = entries.asSequence().firstOrNull { candidate -> isPropertiesFile(candidate.name) }
        return entry?.let { found -> readZipEntry(zip, found) }
    }

    private fun readZipEntry(zip: ZipFile, entry: ZipEntry): ByteArray {
        require(entry.size in 0..MAX_PROPERTIES_BYTES) { "konan.properties of the distribution is too large." }
        return zip.getInputStream(entry).use { stream -> stream.readNBytes(MAX_PROPERTIES_BYTES) }
    }

    private fun isPropertiesEntry(header: TarHeader): Boolean = isPropertiesFile(header.name)

    private fun isPropertiesFile(name: String): Boolean {
        val segments = archiveSegmentsOf(name)
        val isInKonanDirectory = segments.getOrNull(1) == PROPERTIES_DIRECTORY
        return segments.size == PROPERTIES_DEPTH && isInKonanDirectory && segments.last() == PROPERTIES_FILE
    }
}
