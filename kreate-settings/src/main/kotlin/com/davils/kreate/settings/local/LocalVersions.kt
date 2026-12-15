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
import java.math.BigInteger

private val EXACT_VERSION: Regex = Regex("\\d+(\\.\\d+)*(-[0-9A-Za-z][0-9A-Za-z.-]*)?")

private const val PART_SEPARATOR: Char = '.'

/**
 * Whether a local build is older than the version a build declares for it.
 *
 * Local mode substitutes a local build only when its base version, the version without
 * [LOCAL_VERSION_SUFFIX], is at least the declared one, so that a stale local build never
 * downgrades a library. Only the numeric part of exact versions is compared: a range, a dynamic
 * version or a version without a number is never older, and local mode keeps its substitution.
 *
 * @param localVersion The version of the local build, with or without [LOCAL_VERSION_SUFFIX].
 * @param declaredVersion The version the build declares.
 * @return `true` if both versions are exact and the local build is the older one.
 * @since 5.12.0
 */
@InternalKreateApi
public fun isOlderThanDeclared(localVersion: String, declaredVersion: String): Boolean {
    val local = numericPartsOf(localVersion.removeSuffix(LOCAL_VERSION_SUFFIX))
    val declared = numericPartsOf(declaredVersion)
    val isComparable = local != null && declared != null
    return isComparable && comparisonOf(local, declared) < 0
}

private fun numericPartsOf(version: String): List<BigInteger>? {
    if (!EXACT_VERSION.matches(version)) return null

    val prefix = version.takeWhile { character -> character.isDigit() || character == PART_SEPARATOR }
    val parts = prefix.trimEnd(PART_SEPARATOR).split(PART_SEPARATOR)
    return parts.map { part -> part.toBigInteger() }
}

private fun comparisonOf(left: List<BigInteger>, right: List<BigInteger>): Int {
    val width = maxOf(left.size, right.size)
    val comparisons = (0 until width).map { index -> partOf(left, index).compareTo(partOf(right, index)) }
    return comparisons.firstOrNull { comparison -> comparison != 0 } ?: 0
}

private fun partOf(parts: List<BigInteger>, index: Int): BigInteger = parts.getOrElse(index) { BigInteger.ZERO }
