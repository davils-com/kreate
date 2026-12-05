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
package com.davils.kreate.settings.verification

import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.CodingErrorAction
import java.nio.charset.StandardCharsets

private const val NUL: Byte = 0

private const val UTF8_ENCODING: String = "UTF-8"

private const val NOT_UTF8: String =
    "it is not encoded in UTF-8. The pipeline removes the trust rule for local builds by its UTF-8 text, " +
        "so the file has to be UTF-8, without a byte order mark of another encoding."

private const val ENTITY_IN_TRUST: String =
    "a <trust> entry is written with a character or entity reference. The pipeline removes the trust rule " +
        "for local builds by its exact text, so every <trust> has to be written without references."

private val FOREIGN_BYTE_ORDER_MARKS: List<ByteArray> = listOf(
    byteArrayOf(0xFE.toByte(), 0xFF.toByte()),
    byteArrayOf(0xFF.toByte(), 0xFE.toByte())
)

private val DECLARED_ENCODING: Regex = Regex("""^﻿?<\?xml[^>]*?\bencoding\s*=\s*["']([^"']*)["']""")

private val TRUST_TAG_START: Regex = Regex("""<trust(?=[\s/>])""")

internal fun rawTextProblemOf(bytes: ByteArray): String? {
    val text = utf8TextOf(bytes) ?: return NOT_UTF8
    val declared = DECLARED_ENCODING.find(text)?.groupValues?.get(1)
    val declaresOther = declared != null && !declared.equals(UTF8_ENCODING, ignoreCase = true)
    if (declaresOther) return NOT_UTF8

    val hasReference = TRUST_TAG_START.findAll(text).any { start -> '&' in tagAt(text, start.range.first) }
    return ENTITY_IN_TRUST.takeIf { hasReference }
}

private fun utf8TextOf(bytes: ByteArray): String? {
    val hasForeignMark = FOREIGN_BYTE_ORDER_MARKS.any { mark -> startsWith(bytes, mark) }
    if (hasForeignMark || NUL in bytes) return null

    val decoder = StandardCharsets.UTF_8.newDecoder()
    decoder.onMalformedInput(CodingErrorAction.REPORT)
    decoder.onUnmappableCharacter(CodingErrorAction.REPORT)
    return try {
        decoder.decode(ByteBuffer.wrap(bytes)).toString()
    } catch (ignored: CharacterCodingException) {
        null
    }
}

private fun startsWith(bytes: ByteArray, prefix: ByteArray): Boolean =
    bytes.size >= prefix.size && prefix.indices.all { index -> bytes[index] == prefix[index] }

private fun tagAt(text: String, start: Int): String {
    var quote: Char? = null
    var index = start
    while (index < text.length) {
        val character = text[index]
        val closesTag = quote == null && character == '>'
        if (closesTag) return text.substring(start, index + 1)
        quote = quoteAfter(quote, character)
        index++
    }
    return text.substring(start)
}

private fun quoteAfter(quote: Char?, character: Char): Char? {
    val isQuote = character == '"' || character == '\''
    if (!isQuote) return quote
    if (quote == null) return character
    if (quote == character) return null
    return quote
}
