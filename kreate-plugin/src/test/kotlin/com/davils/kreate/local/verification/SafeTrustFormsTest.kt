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
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe

private const val OUTSIDE_DAVILS: String = "^(?!com[.]davils).*"

class SafeTrustFormsTest : FunSpec({

    fun entry(vararg attributes: Pair<String, String>): TrustEntry = TrustEntry(attributes.toMap())

    test("accepts every form the Davils repositories use, with or without a reason") {
        isSafeTrustForm(entry("file" to ".*-javadoc[.]jar", "regex" to "true")) shouldBe true
        isSafeTrustForm(entry("file" to ".*-sources[.]jar", "regex" to "true", "reason" to "Sources")) shouldBe true
        val gradleSources =
            entry("group" to "gradle", "name" to "gradle", "file" to "gradle-.*-src[.]zip", "regex" to "true")
        isSafeTrustForm(gradleSources) shouldBe true
        val foreignJavadoc = entry("group" to OUTSIDE_DAVILS, "file" to ".*-javadoc[.]jar", "regex" to "true")
        isSafeTrustForm(foreignJavadoc) shouldBe true
        val foreignSources = entry("group" to OUTSIDE_DAVILS, "file" to ".*-sources[.]jar", "regex" to "true")
        isSafeTrustForm(foreignSources) shouldBe true
    }

    test("accepts nothing looser") {
        isSafeTrustForm(entry("file" to ".*-javadoc[.]jar", "regex" to "TRUE")) shouldBe false
        isSafeTrustForm(entry("file" to ".*-javadoc.jar", "regex" to "true")) shouldBe false
        isSafeTrustForm(entry("file" to ".*-javadoc[.]jar", "regex" to "true", "version" to ".*")) shouldBe false
        isSafeTrustForm(entry("file" to ".*[.]jar", "regex" to "true")) shouldBe false
    }
})
