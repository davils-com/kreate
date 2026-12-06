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
package com.davils.kreate.settings.local

import com.davils.kreate.settings.InternalKreateApi

private const val ESCAPE_FORMAT: String = "\\u%04X"

/**
 * Escapes every control and format character of a value that is echoed into a message.
 *
 * A file, a property or a version can carry a line break, an escape sequence or a bidirectional
 * override that would rewrite the message around it in a terminal. Each such character is shown as
 * its `\uXXXX` escape instead.
 *
 * @param value The value to echo.
 * @return The value with every control and format character escaped.
 * @since 5.7.0
 */
@InternalKreateApi
public fun escapedForMessage(value: String): String = buildString {
    value.forEach { character -> append(printable(character)) }
}

private fun printable(character: Char): String {
    val isControl = Character.isISOControl(character)
    val isFormat = Character.getType(character) == Character.FORMAT.toInt()
    val isUnpaired = Character.isSurrogate(character)
    val mustEscape = isControl || isFormat || isUnpaired
    if (!mustEscape) return character.toString()
    return ESCAPE_FORMAT.format(character.code)
}
