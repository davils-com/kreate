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

import java.io.IOException
import java.io.InputStream
import java.util.zip.GZIPInputStream

private const val BLOCK_SIZE: Int = 512

internal class TarArchiveReader(private val budget: ArchiveBudget) {
    fun forEachEntry(archive: InputStream, action: (ArchiveEntry) -> Unit) {
        forEachStreamedEntry(archive) { header, content -> action(inMemory(header, content)) }
    }

    fun forEachGzipEntry(archive: InputStream, action: (ArchiveEntry) -> Unit) {
        gunzipped(archive) { stream -> forEachEntry(stream, action) }
    }

    fun forEachStreamedEntry(archive: InputStream, action: (TarHeader, InputStream) -> Unit) {
        scan(archive) { header, content ->
            action(header, content)
            true
        }
    }

    fun forEachStreamedGzipEntry(archive: InputStream, action: (TarHeader, InputStream) -> Unit) {
        gunzipped(archive) { stream -> forEachStreamedEntry(stream, action) }
    }

    fun findGzipEntry(archive: InputStream, matches: (TarHeader) -> Boolean): ArchiveEntry? {
        var found: ArchiveEntry? = null
        gunzipped(archive) { stream ->
            scan(stream) { header, content ->
                val isMatch = header.kind == ArchiveEntryKind.FILE && matches(header)
                if (isMatch) found = inMemory(header, content)
                !isMatch
            }
        }
        return found
    }

    fun readAll(archive: InputStream): List<ArchiveEntry> = buildList { forEachEntry(archive, ::add) }

    private fun gunzipped(archive: InputStream, read: (InputStream) -> Unit) {
        try {
            GZIPInputStream(archive).use(read)
        } catch (cause: IOException) {
            throw ArchiveException.Malformed("The archive is not valid gzip data: $cause", cause)
        }
    }

    private fun scan(archive: InputStream, action: (TarHeader, InputStream) -> Boolean) {
        try {
            readEntries(archive, action)
        } catch (cause: IOException) {
            throw ArchiveException.Malformed("The tar archive could not be read: $cause", cause)
        }
    }

    private fun readEntries(archive: InputStream, action: (TarHeader, InputStream) -> Boolean) {
        var overrides = TarOverrides.NONE
        var block = readBlock(archive)
        while (!isZeroBlock(block)) {
            budget.chargeEntry()
            val header = TarHeader.parse(block)
            budget.chargeBytes(header.size)
            overrides = readExtensionOrEntry(archive, header, overrides, action) ?: return
            block = readBlock(archive)
        }

        if (!overrides.isEmpty) throw ArchiveException.Malformed("A tar extension header precedes no entry.")
        val terminator = readBlock(archive)
        if (!isZeroBlock(terminator)) throw ArchiveException.Malformed("The tar archive ends in a data block.")
    }

    private fun readExtensionOrEntry(
        archive: InputStream,
        header: TarHeader,
        overrides: TarOverrides,
        action: (TarHeader, InputStream) -> Boolean
    ): TarOverrides? {
        val extension = header.extension
        if (extension != null) return overrides.with(extension, readExtension(archive, header))
        return readEntry(archive, overrides.appliedTo(header), action)
    }

    private fun readEntry(
        archive: InputStream,
        header: TarHeader,
        action: (TarHeader, InputStream) -> Boolean
    ): TarOverrides? {
        val content = TarEntryContent(archive, header.size)
        if (!action(header, content)) return null

        content.skipRemaining()
        skipPadding(archive, header.size)
        return TarOverrides.NONE
    }

    private fun readExtension(archive: InputStream, header: TarHeader): ByteArray {
        val maximum = budget.limits.maxHeaderBytes
        if (header.size > maximum) {
            throw ArchiveException.LimitExceeded("A tar extension header is larger than $maximum bytes.")
        }

        val content = readExactly(archive, header.size.toInt())
        skipPadding(archive, header.size)
        return content
    }

    private fun inMemory(header: TarHeader, content: InputStream): ArchiveEntry {
        val maximum = budget.limits.maxBufferedBytes
        if (header.size > maximum) {
            throw ArchiveException.LimitExceeded("The tar entry '${header.name}' is too large to hold in memory.")
        }

        val bytes = content.readAllBytes()
        return ArchiveEntry(header.name, header.kind, bytes, header.mode, header.linkTarget)
    }

    private fun skipPadding(archive: InputStream, size: Long) {
        val padding = (BLOCK_SIZE - size % BLOCK_SIZE) % BLOCK_SIZE
        readExactly(archive, padding.toInt())
    }

    private fun readBlock(archive: InputStream): ByteArray {
        budget.chargeBytes(BLOCK_SIZE.toLong())
        return readExactly(archive, BLOCK_SIZE)
    }

    private fun readExactly(archive: InputStream, length: Int): ByteArray {
        val bytes = archive.readNBytes(length)
        if (bytes.size != length) throw ArchiveException.Malformed("The tar archive is truncated.")
        return bytes
    }

    private fun isZeroBlock(block: ByteArray): Boolean = block.all { byte -> byte == ZERO_BYTE }

    private companion object {
        private const val ZERO_BYTE: Byte = 0
    }
}
