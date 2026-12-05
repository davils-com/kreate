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

import com.davils.kreate.settings.local.TRUST_RULE_XML

internal sealed interface TrustProblem {
    val summary: String

    val fix: String

    data class Unreadable(val problem: String) : TrustProblem {
        override val summary: String = "The file cannot be read: $problem"
        override val fix: String = "Restore it from version control, or regenerate it with local mode off."
    }

    data class Ambiguous(val problem: String) : TrustProblem {
        override val summary: String = "The file is refused, because $problem"
        override val fix: String =
            "Keep the structure Gradle writes: one <configuration>, one <components>, no namespaced " +
                "or unknown elements and attributes."
    }

    data object RuleMissing : TrustProblem {
        override val summary: String = "Local mode is on, but the trust rule for local builds is missing."
        override val fix: String = "Add inside <trusted-artifacts>: $TRUST_RULE_XML"
    }

    data class RuleVariant(val entry: String) : TrustProblem {
        override val summary: String = "$entry is a variant of the trust rule for local builds."
        override val fix: String =
            "Replace it with the exact rule, which the pipeline removes by its text before Gradle runs: " +
                TRUST_RULE_XML
    }

    data class RuleNotStrippable(val problem: String) : TrustProblem {
        override val summary: String =
            "Removing the trust rule for local builds by its exact text would not remove it: $problem."
        override val fix: String =
            "Write it once, on one line, outside any comment, without character references, exactly as: " +
                TRUST_RULE_XML
    }

    data object StrayLocalText : TrustProblem {
        override val summary: String = "The file mentions -local-SNAPSHOT outside the trust rule for local builds."
        override val fix: String =
            "Remove every other mention. The pipeline removes the rule and fails on any -local-SNAPSHOT that remains."
    }

    data class BroaderException(val entry: String, val reason: String) : TrustProblem {
        override val summary: String = "$entry $reason"
        override val fix: String =
            "Remove the entry, or restrict it to a literal group outside com.davils. A com.davils artifact " +
                "other than a local build has to be verified by its signature."
    }

    data class VerificationOff(val element: String) : TrustProblem {
        override val summary: String = "<$element> is not true."
        override val fix: String = "Set <$element>true</$element>."
    }

    data class ForeignKey(val entry: String, val expected: String) : TrustProblem {
        override val summary: String = "$entry trusts a key other than the Davils key for com.davils artifacts."
        override val fix: String =
            "Trust only the key $expected for com.davils, or restrict the entry to a literal group outside it."
    }

    data class ShortKeyId(val entry: String, val expected: String) : TrustProblem {
        override val summary: String = "$entry names the Davils key by its long id instead of its fingerprint."
        override val fix: String = "Name the key by its full fingerprint, $expected."
    }

    data class InvalidFingerprint(val value: String) : TrustProblem {
        override val summary: String = "kreate.local.signingKeyFingerprint is '$value', not a fingerprint."
        override val fix: String = "Set it to the 40 hexadecimal characters of the key's fingerprint."
    }

    data class DavilsComponent(val component: String, val artifacts: String) : TrustProblem {
        override val summary: String =
            "The com.davils component $component records checksums or keys of its own: $artifacts."
        override val fix: String =
            "Remove its <component> entry. Gradle accepts an artifact on such an entry alone, while a " +
                "com.davils artifact has to be verified by the trusted Davils key."
    }

    data class IgnoredSigningKey(val location: String, val key: String) : TrustProblem {
        override val summary: String = "$location ignores the Davils signing key $key."
        override val fix: String =
            "Remove the <ignored-key>. With the key ignored, Gradle accepts a com.davils artifact on its " +
                "checksum alone."
    }

    data class LocalChecksums(val component: String) : TrustProblem {
        override val summary: String = "Checksums of the local build $component are recorded."
        override val fix: String =
            "Remove its <component> entry. A local build exists on one machine and its checksums on no other."
    }

    data class LenientProperty(val value: String) : TrustProblem {
        override val summary: String = "gradle.properties sets org.gradle.dependency.verification=$value."
        override val fix: String = "Remove the property, or set it to strict."
    }

    data class NotStrictInCi(val mode: String) : TrustProblem {
        override val summary: String = "Dependency verification runs in mode $mode in CI."
        override val fix: String = "Run CI with strict dependency verification: drop --dependency-verification."
    }
}
