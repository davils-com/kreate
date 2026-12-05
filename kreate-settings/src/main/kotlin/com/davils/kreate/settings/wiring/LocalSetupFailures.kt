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

package com.davils.kreate.settings.wiring

import com.davils.kreate.settings.local.LOCAL_PROPERTY
import com.davils.kreate.settings.local.LOCAL_REPOSITORY_SNIPPET
import com.davils.kreate.settings.local.LocalTaskNames
import com.davils.kreate.settings.local.LocalTrustRuleState
import com.davils.kreate.settings.local.LocalWorkspace
import com.davils.kreate.settings.local.TRUST_RULE_SNIPPET
import com.davils.kreate.settings.local.escapedForMessage
import com.davils.kreate.settings.local.indentedSnippet
import com.davils.kreate.settings.local.verificationMetadataProblemOf
import org.gradle.api.GradleException
import org.gradle.api.initialization.resolve.RepositoriesMode
import java.io.File

private const val SNIPPET_INDENTATION: Int = 4

private const val LIST_SEPARATOR: String = "\n    "

private const val MISSING_RULE: String = "has no trust rule for local builds"

internal fun unreachableRepositoryFailure(repositoriesMode: RepositoriesMode): GradleException {
    val effect = when (repositoriesMode) {
        RepositoriesMode.FAIL_ON_PROJECT_REPOS -> "rejects"
        RepositoriesMode.PREFER_SETTINGS -> "ignores"
        RepositoriesMode.PREFER_PROJECT -> "would drop every repository of the settings script for"
    }
    return GradleException(
        """
            |Kreate local mode is on, but this build cannot reach the local repository.
            |
            |The settings script does not declare it, and repositoriesMode = $repositoriesMode
            |$effect the project repository Kreate would add in its place. Declare it in the settings
            |script and pass it to the exclusiveContent block that claims com.davils:
            |
            |${indentedSnippet(LOCAL_REPOSITORY_SNIPPET, SNIPPET_INDENTATION)}
            |
            |Do the same in build-logic/settings.gradle.kts. Switch local mode off for one build with
            |-P$LOCAL_PROPERTY=false.
        """.trimMargin()
    )
}

internal fun stateWriteRefusal(option: String, record: String, workspace: LocalWorkspace): GradleException {
    val substituted = workspace.substitutions.entries.sortedBy { it.key }
    val coordinates = substituted.map { (coordinate, version) -> escapedForMessage("$coordinate:$version") }
    return GradleException(
        """
            |Refusing $option while resolving from the local Maven repository.
            |
            |These versions would have been recorded into $record:
            |
            |    ${coordinates.joinToString(LIST_SEPARATOR)}
            |
            |They exist on this machine only, so the committed file would break every pipeline and
            |every other checkout.
            |
            |Clear the local publications first with ./gradlew ${LocalTaskNames.CLEAN}, or run the
            |build with local mode off: -P$LOCAL_PROPERTY=false $option
        """.trimMargin()
    )
}

internal fun trustRuleInCiFailure(metadata: File, ciVariable: String): GradleException {
    val problem = verificationMetadataProblemOf(metadata) ?: "still carries the trust rule for local builds"
    return GradleException(
        """
            |Kreate refuses to build in CI, detected by ${escapedForMessage(ciVariable)}, while $metadata
            |admits local builds: ${problem.removeSuffix(".")}.
            |
            |The pipeline removes the trust rule for local builds by its exact text before Gradle runs,
            |so a CI build verifies every com.davils artifact by its signature. Whatever is left here
            |would still admit an unsigned artifact. Write the rule exactly as Kreate prints it, once,
            |outside any comment, and remove every variant of it.
        """.trimMargin()
    )
}

internal fun trustRuleFailure(metadata: File, state: LocalTrustRuleState): GradleException {
    val problem = trustRuleProblemOf(metadata, state)
    return GradleException(
        """
            |Kreate local mode is on, but $metadata
            |$problem.
            |
            |Local builds are unsigned, so dependency verification rejects every one of them. Add this
            |rule, exactly as written, inside <configuration>, next to the existing entries of
            |<trusted-artifacts>:
            |
            |${indentedSnippet(TRUST_RULE_SNIPPET, SNIPPET_INDENTATION)}
            |
            |It admits versions ending in -local-SNAPSHOT of com.davils only, which no remote repository
            |may serve. Every other com.davils artifact stays verified by its signature. The pipeline
            |removes the rule by its exact text before Gradle runs. Switch local mode off for one build
            |with -P$LOCAL_PROPERTY=false.
        """.trimMargin()
    )
}

private fun trustRuleProblemOf(metadata: File, state: LocalTrustRuleState): String = when (state) {
    LocalTrustRuleState.UNREADABLE -> "cannot be read: ${verificationMetadataProblemOf(metadata)}"
    LocalTrustRuleState.AMBIGUOUS -> "is refused, because ${verificationMetadataProblemOf(metadata)}"
    LocalTrustRuleState.VARIANT -> "carries a variant of the trust rule for local builds instead of the rule itself"
    LocalTrustRuleState.NOT_STRIPPABLE -> "is refused, because ${verificationMetadataProblemOf(metadata)}"
    LocalTrustRuleState.MISSING -> MISSING_RULE
    LocalTrustRuleState.NO_METADATA -> MISSING_RULE
    LocalTrustRuleState.PRESENT -> MISSING_RULE
}
