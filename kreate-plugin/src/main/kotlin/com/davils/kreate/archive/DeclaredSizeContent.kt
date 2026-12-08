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

private const val END_OF_STREAM: Int = -1

private const val BYTE_MASK: Int = 0xFF

internal class DeclaredSizeContent(private val content: InputStream, size: Long) : InputStream() {
    private var remaining: Long = size

    override fun read(): Int {
        val single = ByteArray(1)
        val count = read(single, 0, 1)
        if (count == END_OF_STREAM) return END_OF_STREAM
        return single[0].toInt() and BYTE_MASK
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        if (remaining == 0L) return endOfContent()
        val wanted = minOf(length.toLong(), remaining).toInt()
        val count = content.read(buffer, offset, wanted)
        if (count == END_OF_STREAM) {
            throw ArchiveException.Malformed("An archive entry holds less than its declared size.")
        }
        remaining -= count
        return count
    }

    private fun endOfContent(): Int {
        if (content.read() != END_OF_STREAM) {
            throw ArchiveException.Malformed("An archive entry holds more than its declared size.")
        }
        return END_OF_STREAM
    }
}
