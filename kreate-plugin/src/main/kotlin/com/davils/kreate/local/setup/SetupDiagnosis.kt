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

package com.davils.kreate.local.setup

import com.davils.kreate.settings.local.LOCAL_PROPERTY
import com.davils.kreate.settings.local.LOCAL_REPOSITORY_SNIPPET
import com.davils.kreate.settings.local.LOCAL_VARIABLE
import com.davils.kreate.settings.local.LocalRepositoryRoute
import com.davils.kreate.settings.local.SETTINGS_PLUGIN_ID

private const val EXCLUSIVE_CONTENT: String = "exclusiveContent"

private const val LOCAL_REPOSITORY_METHOD: String = "kreateSettings.localRepository("

private const val PROJECT_SWITCH_FIX: String = "Remove $LOCAL_PROPERTY=false from gradle.properties."

private const val MACHINE_SWITCH_FIX: String =
    "Remove $LOCAL_PROPERTY=false from ~/.gradle/gradle.properties and the command line, and unset $LOCAL_VARIABLE."

internal fun diagnoseSetup(facts: SetupFacts): List<SetupCheck> = listOf(
    rootPluginCheck(facts),
    rootRepositoryCheck(facts),
    buildLogicPluginCheck(facts),
    buildLogicRepositoryCheck(facts),
    trustRuleCheck(facts),
    switchCheck(facts)
)

private fun pluginSnippet(facts: SetupFacts): String =
    """
        plugins {
            id("$SETTINGS_PLUGIN_ID") version "${facts.kreateVersion}"
        }
    """.trimIndent()

private fun rootPluginCheck(facts: SetupFacts): SetupCheck {
    val settings = facts.rootSettingsName
    val subject = "The settings plugin is applied in $settings"
    if (facts.route != null) return SetupCheck(subject, null)
    return SetupCheck(subject, "Add to $settings:\n${pluginSnippet(facts)}")
}

private fun rootRepositoryCheck(facts: SetupFacts): SetupCheck {
    val settings = facts.rootSettingsName
    val subject = "The local repository is declared in the exclusiveContent block of $settings"
    val repositoryFix = "Declare it in $settings:\n$LOCAL_REPOSITORY_SNIPPET"
    val route = facts.route ?: return SetupCheck(subject, repositoryFix)

    val isDeclared = route == LocalRepositoryRoute.SETTINGS.name
    if (isDeclared) return SetupCheck(subject, null)

    val isProjectRepository = route == LocalRepositoryRoute.PROJECT.name
    if (isProjectRepository) {
        val allowed = "The local repository is added to every project, the build allows project repositories"
        return SetupCheck(allowed, null)
    }
    return SetupCheck(subject, repositoryFix)
}

private fun buildLogicPluginCheck(facts: SetupFacts): SetupCheck {
    val settings = facts.buildLogicSettings ?: return SetupCheck("There is no build-logic settings script", null)
    val name = facts.buildLogicSettingsName.orEmpty()
    val subject = "The settings plugin is applied in $name"
    if (SETTINGS_PLUGIN_ID in settings) return SetupCheck(subject, null)
    return SetupCheck(subject, "Add to $name:\n${pluginSnippet(facts)}")
}

private fun buildLogicRepositoryCheck(facts: SetupFacts): SetupCheck {
    val settings = facts.buildLogicSettings
        ?: return SetupCheck("There is no build-logic to reach Kreate through", null)
    val name = facts.buildLogicSettingsName.orEmpty()
    val subject = "The local repository is declared in the exclusiveContent block of $name"

    val declares = LOCAL_REPOSITORY_METHOD in settings && EXCLUSIVE_CONTENT in settings
    if (declares) return SetupCheck(subject, null)
    return SetupCheck(subject, "Declare it in $name:\n$LOCAL_REPOSITORY_SNIPPET")
}

private fun trustRuleCheck(facts: SetupFacts): SetupCheck {
    val subject = "gradle/verification-metadata.xml admits local builds and nothing broader"
    val problems = facts.trustProblems ?: return SetupCheck("There is no gradle/verification-metadata.xml", null)
    if (problems.isEmpty()) return SetupCheck(subject, null)

    val fixes = problems.map { problem -> "${problem.summary}\n${problem.fix}" }
    return SetupCheck(subject, fixes.joinToString("\n"))
}

private fun switchCheck(facts: SetupFacts): SetupCheck {
    val subject = "$LOCAL_PROPERTY=false is not set"
    val source = facts.localSwitchedOff ?: return SetupCheck(subject, null)
    val fix = when (source) {
        SwitchOffSource.PROJECT_PROPERTIES -> PROJECT_SWITCH_FIX
        SwitchOffSource.ELSEWHERE -> MACHINE_SWITCH_FIX
    }
    return SetupCheck(subject, fix)
}
