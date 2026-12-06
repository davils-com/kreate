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
import com.davils.kreate.settings.verification.VerificationMetadataDocument
import com.davils.kreate.settings.verification.VerificationMetadataReading
import com.davils.kreate.settings.verification.readVerificationMetadata

private val HIDDEN_SECTIONS: Regex = Regex("""<!--.*?-->|<!\[CDATA\[.*?]]>|<\?.*?\?>""", RegexOption.DOT_MATCHES_ALL)

/**
 * Checks that removing the trust rule for local builds by its exact text, as the pipeline does
 * before every CI build, leaves nothing that still admits a local build.
 *
 * The rule has to be written exactly as [TRUST_RULE_XML], outside any comment or `CDATA` section,
 * once for every entry Gradle reads as the rule, and the file without it has to carry neither the
 * rule nor a variant of it. A file that neither carries nor mentions the rule has nothing to remove;
 * a variant in it is reported on its own.
 *
 * @param bytes The content of the file.
 * @param document What Gradle reads from it.
 * @return Why removing the rule would leave it in force, or `null` when removing it is safe.
 * @since 5.7.0
 */
@InternalKreateApi
public fun ruleStrippingProblemOf(bytes: ByteArray, document: VerificationMetadataDocument): String? {
    val text = String(bytes, Charsets.UTF_8)
    val occurrences = occurrencesOf(text)
    val parsed = document.trustEntries.count(::isLocalTrustRule)
    if (occurrences.isEmpty() && parsed == 0) return null

    val sections = HIDDEN_SECTIONS.findAll(text)
    val hidden = sections.map { section -> section.range }.toList()
    val isHidden = occurrences.any { index -> hidden.any { range -> index in range } }
    if (isHidden) {
        return "the trust rule for local builds is written inside a comment, a CDATA section " +
            "or a processing instruction"
    }

    if (parsed != occurrences.size) {
        return "Gradle reads the trust rule for local builds $parsed time(s), but it is written exactly " +
            "as required ${occurrences.size} time(s)"
    }

    val stripped = text.replace(TRUST_RULE_XML, "").toByteArray(Charsets.UTF_8)
    val reading = readVerificationMetadata(stripped)
    val remaining = reading as? VerificationMetadataReading.Read
        ?: return "the file can no longer be read once the trust rule for local builds is removed"
    val expected = document.copy(trustEntries = document.trustEntries.filterNot(::isLocalTrustRule))
    if (remaining.document != expected) {
        return "removing the trust rule for local builds by its exact text changes more of the file than the rule"
    }
    val entries = remaining.document.trustEntries
    val admitsLocalBuilds = entries.any { entry -> isLocalTrustRule(entry) || isLocalTrustRuleVariant(entry) }
    return "the file still admits local builds once the trust rule is removed by its exact text".takeIf {
        admitsLocalBuilds
    }
}

private fun occurrencesOf(text: String): List<Int> {
    val found = mutableListOf<Int>()
    var index = text.indexOf(TRUST_RULE_XML)
    while (index >= 0) {
        found.add(index)
        index = text.indexOf(TRUST_RULE_XML, index + TRUST_RULE_XML.length)
    }
    return found
}
