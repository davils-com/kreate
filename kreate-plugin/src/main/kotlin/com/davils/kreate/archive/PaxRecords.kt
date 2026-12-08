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

private const val SPACE: Byte = 0x20

private const val NEWLINE: Byte = 0x0A

private const val KEY_SEPARATOR: Char = '='

private const val DECIMAL_BASE: Int = 10

private val DECIMAL_DIGITS: CharRange = '0'..'9'

internal object PaxRecords {
    fun parse(content: ByteArray): Map<String, String> {
        val records = mutableMapOf<String, String>()
        var offset = 0
        while (offset < content.size) {
            val spaceIndex = spaceAfterLength(content, offset)
            val end = offset + lengthOf(content, offset, spaceIndex)
            val bodyStart = spaceIndex + 1
            val fitsContent = end in bodyStart + 1..content.size
            if (!fitsContent || content[end - 1] != NEWLINE) malformed()
            val body = String(content, bodyStart, end - 1 - bodyStart, Charsets.UTF_8)
            val key = body.substringBefore(KEY_SEPARATOR, missingDelimiterValue = "")
            if (key.isEmpty()) malformed()
            records[key] = body.substringAfter(KEY_SEPARATOR)
            offset = end
        }
        return records
    }

    private fun spaceAfterLength(content: ByteArray, offset: Int): Int {
        var index = offset
        while (index < content.size && Char(content[index].toInt()) in DECIMAL_DIGITS) index++
        val hasDigits = index > offset
        if (!hasDigits || index >= content.size || content[index] != SPACE) malformed()
        return index
    }

    private fun lengthOf(content: ByteArray, offset: Int, spaceIndex: Int): Int {
        val digits = String(content, offset, spaceIndex - offset, Charsets.US_ASCII)
        return digits.fold(0) { length, digit ->
            if (length > content.size) malformed()
            length * DECIMAL_BASE + digit.digitToInt()
        }
    }

    private fun malformed(): Nothing = throw ArchiveException.Malformed("A PAX header holds a malformed record.")
}
