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
package com.davils.kreate.local.verification

import com.davils.kreate.settings.verification.TrustEntry

private const val REASON: String = "reason"

private const val REGEX_ENABLED: String = "true"

private const val GROUP: String = "group"

private const val FILE: String = "file"

private const val REGEX: String = "regex"

private const val GRADLE: String = "gradle"

private const val JAVADOC_FILES: String = ".*-javadoc[.]jar"

private const val SOURCES_FILES: String = ".*-sources[.]jar"

private const val OUTSIDE_DAVILS: String = "^(?!com[.]davils).*"

private val SAFE_FORMS: Set<Map<String, String>> = setOf(
    mapOf(FILE to JAVADOC_FILES, REGEX to REGEX_ENABLED),
    mapOf(FILE to SOURCES_FILES, REGEX to REGEX_ENABLED),
    mapOf(GROUP to GRADLE, "name" to GRADLE, FILE to "gradle-.*-src[.]zip", REGEX to REGEX_ENABLED),
    mapOf(GROUP to OUTSIDE_DAVILS, FILE to JAVADOC_FILES, REGEX to REGEX_ENABLED),
    mapOf(GROUP to OUTSIDE_DAVILS, FILE to SOURCES_FILES, REGEX to REGEX_ENABLED)
)

internal fun isSafeTrustForm(entry: TrustEntry): Boolean = entry.attributes - REASON in SAFE_FORMS
