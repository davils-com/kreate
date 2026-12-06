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

import com.davils.kreate.settings.InternalKreateApi

private const val NAMESPACE: String = "com.davils"

private const val NAMESPACE_PREFIX: String = "$NAMESPACE."

private const val START_ANCHOR: String = "^"

private const val END_ANCHOR: String = "$"

private const val ESCAPED_DOT: String = "\\."

private const val CLASS_DOT: String = "[.]"

private const val ALTERNATION: Char = '|'

private const val SUBGROUPS_SUFFIX: String = "($|([.].*))"

private const val OPTIONAL_QUANTIFIERS: String = "?*{"

private const val DOT: Char = '.'

private val LITERAL_CHARACTER: Regex = Regex("[A-Za-z0-9_-]")

/**
 * Whether [group] is `com.davils` or one of its subgroups.
 *
 * @param group A literal group.
 * @return `true` for `com.davils` and every group below it.
 * @since 5.7.0
 */
@InternalKreateApi
public fun isDavilsGroup(group: String): Boolean = group == NAMESPACE || group.startsWith(NAMESPACE_PREFIX)

/**
 * Whether a `<trust>` entry with this [group] may cover a `com.davils` artifact.
 *
 * The answer errs towards `true`: a pattern Kreate cannot prove to stay outside `com.davils`
 * counts as covering it.
 *
 * @param group The `group` attribute, or `null` when the entry has none and so covers every group.
 * @param isRegex Whether Gradle reads [group] as a regular expression.
 * @return `true` when the entry may cover a `com.davils` artifact.
 * @since 5.7.0
 */
@InternalKreateApi
public fun mayMatchDavils(group: String?, isRegex: Boolean): Boolean {
    if (group == null) return true
    if (!isRegex) return isDavilsGroup(group)
    return regexMayMatchDavils(group.removePrefix(START_ANCHOR))
}

private fun regexMayMatchDavils(pattern: String): Boolean {
    val (literal, rest) = literalPrefixOf(pattern)
    val remainder = rest.removeSuffix(END_ANCHOR)
    if (remainder.isEmpty()) return literal.isEmpty() || isDavilsGroup(literal)
    if (remainder == SUBGROUPS_SUFFIX) return namespaceMayMatchDavils(literal)
    if (ALTERNATION in remainder) return true

    val prefix = guaranteedPrefixOf(literal, remainder.first())
    return prefixMayMatchDavils(prefix)
}

private fun guaranteedPrefixOf(literal: String, following: Char): String {
    val isOptional = following in OPTIONAL_QUANTIFIERS
    if (isOptional) return literal.dropLast(1)
    return literal
}

private fun namespaceMayMatchDavils(literal: String): Boolean {
    val coversNamespace = NAMESPACE.startsWith("$literal$DOT")
    return literal.isEmpty() || isDavilsGroup(literal) || coversNamespace
}

private fun prefixMayMatchDavils(prefix: String): Boolean {
    if (prefix.isEmpty()) return true
    return NAMESPACE_PREFIX.startsWith(prefix) || prefix.startsWith(NAMESPACE_PREFIX)
}

private fun literalPrefixOf(pattern: String): Pair<String, String> {
    val literal = StringBuilder()
    var rest = pattern
    while (rest.isNotEmpty()) {
        val token = literalTokenOf(rest) ?: break
        literal.append(token.first)
        rest = rest.substring(token.second)
    }
    return literal.toString() to rest
}

private fun literalTokenOf(pattern: String): Pair<Char, Int>? {
    if (pattern.startsWith(CLASS_DOT)) return DOT to CLASS_DOT.length
    if (pattern.startsWith(ESCAPED_DOT)) return DOT to ESCAPED_DOT.length

    val first = pattern.first()
    val isLiteral = LITERAL_CHARACTER.matches(first.toString())
    if (!isLiteral) return null
    return first to 1
}
