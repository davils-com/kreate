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

    data object Unreadable : TrustProblem {
        override val summary: String = "The file is not readable dependency verification metadata."
        override val fix: String = "Restore it from version control, or regenerate it with local mode off."
    }

    data object RuleMissing : TrustProblem {
        override val summary: String = "The trust rule for local builds is missing."
        override val fix: String = "Add inside <trusted-artifacts>: $TRUST_RULE_XML"
    }

    data class BroaderException(val entry: String, val reason: String) : TrustProblem {
        override val summary: String = "$entry $reason"
        override val fix: String =
            "Remove the entry. A com.davils artifact other than a local build has to be verified by its signature."
    }

    data class LocalChecksums(val component: String) : TrustProblem {
        override val summary: String = "Checksums of the local build $component are recorded."
        override val fix: String =
            "Remove its <component> entry. A local build exists on one machine and its checksums on no other."
    }
}
