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

import com.davils.kreate.local.verification.TrustProblem
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain

class SetupDiagnosisTest : FunSpec({

    val complete = SetupFacts(
        kreateVersion = "5.7.0",
        route = "SETTINGS",
        rootSettingsName = "settings.gradle.kts",
        buildLogicSettingsName = "build-logic/settings.gradle.kts",
        buildLogicSettings = "plugins { id(\"com.davils.kreate.settings\") }\n" +
            "exclusiveContent { forRepositories(kreateSettings.localRepository(this)) }",
        trustProblems = emptyList(),
        localSwitchedOff = null
    )

    fun gapsOf(facts: SetupFacts): List<SetupCheck> = diagnoseSetup(facts).filterNot { check -> check.isSatisfied }

    test("finds no gap in a complete setup") {
        diagnoseSetup(complete) shouldHaveSize 6
        gapsOf(complete) shouldBe emptyList()
    }

    test("accepts the project repository of a build that allows one") {
        gapsOf(complete.copy(route = "PROJECT")) shouldBe emptyList()
    }

    test("names the snippet when the settings script cannot reach the local repository") {
        val gap = gapsOf(complete.copy(route = "UNREACHABLE")).single()

        gap.subject shouldContain "exclusiveContent block of settings.gradle.kts"
        gap.fix.orEmpty() shouldContain "kreateSettings.localRepository(this)"
    }

    test("asks for the plugin and the repository when the settings plugin is missing") {
        val gaps = gapsOf(complete.copy(route = null))

        gaps shouldHaveSize 2
        gaps.first().fix.orEmpty() shouldContain "id(\"com.davils.kreate.settings\") version \"5.7.0\""
    }

    test("needs nothing from a build without build-logic") {
        gapsOf(complete.copy(buildLogicSettings = null)) shouldBe emptyList()
    }

    test("asks build-logic for the repository in its exclusiveContent block") {
        val gap = gapsOf(complete.copy(buildLogicSettings = "plugins { id(\"com.davils.kreate.settings\") }")).single()

        gap.subject shouldContain "build-logic/settings.gradle.kts"
    }

    test("names the Groovy settings scripts a build uses") {
        val groovy = complete.copy(
            route = null,
            rootSettingsName = "settings.gradle",
            buildLogicSettingsName = "build-logic/settings.gradle",
            buildLogicSettings = "plugins { id 'com.davils.kreate.settings' }"
        )

        val gaps = gapsOf(groovy)

        gaps.first().subject shouldContain "applied in settings.gradle"
        gaps.last().subject shouldContain "exclusiveContent block of build-logic/settings.gradle"
    }

    test("recognises the local repository in a Groovy build-logic settings script") {
        val groovy = complete.copy(
            buildLogicSettingsName = "build-logic/settings.gradle",
            buildLogicSettings = "plugins { id 'com.davils.kreate.settings' }\n" +
                "exclusiveContent { forRepositories(kreateSettings.localRepository(delegate)) }"
        )

        gapsOf(groovy) shouldBe emptyList()
    }

    test("needs nothing from a build without verification metadata") {
        gapsOf(complete.copy(trustProblems = null)) shouldBe emptyList()
    }

    test("lists every trust problem with its fix") {
        val checksums = TrustProblem.LocalChecksums("com.davils:kaml:1.0.0-local-SNAPSHOT")
        val problems = listOf(TrustProblem.RuleMissing, checksums)

        val gap = gapsOf(complete.copy(trustProblems = problems)).single()

        gap.fix.orEmpty() shouldContain "the trust rule for local builds is missing."
        gap.fix.orEmpty() shouldContain "com.davils:kaml:1.0.0-local-SNAPSHOT"
    }

    test("points at the switch outside the repository") {
        val gap = gapsOf(complete.copy(localSwitchedOff = SwitchOffSource.ELSEWHERE)).single()

        gap.fix.orEmpty() shouldContain "unset KREATE_LOCAL"
    }
})
