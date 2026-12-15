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

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.gradle.api.GradleException
import org.gradle.api.artifacts.DependencySubstitution
import org.gradle.api.artifacts.DependencySubstitutions
import org.gradle.api.artifacts.component.ComponentSelector
import org.gradle.api.artifacts.component.ModuleComponentSelector
import org.gradle.api.artifacts.component.ProjectComponentSelector

private const val LOCAL: String = "1.1.0-local-SNAPSHOT"

class LocalSubstitutionTest : FunSpec({

    val substitutions = hashMapOf("com.example:used" to LOCAL)

    val module = mockk<ComponentSelector>()
    val target = mockk<ComponentSelector>()
    val selectors = mockk<DependencySubstitutions>()
    every { selectors.module("com.example:used:$LOCAL") } returns module
    every { selectors.variant(module, any()) } returns target

    val skipped = mutableListOf<String>()

    fun local(stateWrite: LocalStateWrite? = null) =
        LocalSubstitution(substitutions, stateWrite, selectors, LocalDowngradeReport("substitution-test", skipped::add))

    fun substitution(group: String, name: String, version: String): DependencySubstitution {
        val requested = mockk<ModuleComponentSelector>()
        every { requested.group } returns group
        every { requested.module } returns name
        every { requested.version } returns version
        val substitution = mockk<DependencySubstitution>(relaxed = true)
        every { substitution.requested } returns requested
        return substitution
    }

    fun projectSubstitution(): DependencySubstitution {
        val requested = mockk<ProjectComponentSelector>()
        every { requested.projectPath } returns ":used"
        val substitution = mockk<DependencySubstitution>(relaxed = true)
        every { substitution.requested } returns requested
        return substitution
    }

    context("outside a state write") {

        test("resolves a module published locally from the local build and says why") {
            val substitution = substitution("com.example", "used", "1.1.0")

            local().execute(substitution)

            verify { substitution.useTarget(target, LOCAL_BUILD_REASON) }
        }

        test("keeps the variant the dependency requested") {
            val substitution = substitution("com.example", "used", "1.1.0")

            local().execute(substitution)

            verify { selectors.variant(module, ofType<RequestedVariant>()) }
            verify(exactly = 0) { substitution.useTarget(any<String>(), any()) }
        }

        test("leaves every module that was not published locally alone") {
            val substitution = substitution("com.example", "unused", "1.1.0")

            local().execute(substitution)

            verify(exactly = 0) { substitution.useTarget(any(), any()) }
        }

        test("leaves a local version declared outright to the origin check") {
            val substitution = substitution("com.example", "declared", LOCAL)

            local().execute(substitution)

            verify(exactly = 0) { substitution.useTarget(any(), any()) }
        }

        test("leaves a request without a version alone") {
            val substitution = substitution("com.example", "unused", "")

            local().execute(substitution)

            verify(exactly = 0) { substitution.useTarget(any(), any()) }
        }

        test("leaves a dependency on a project of the build alone") {
            val substitution = projectSubstitution()

            local().execute(substitution)

            verify(exactly = 0) { substitution.useTarget(any(), any()) }
        }

        test("keeps the release when the local build is older than the declared version") {
            val substitution = substitution("com.example", "used", "2.0.0")

            local().execute(substitution)

            verify(exactly = 0) { substitution.useTarget(any(), any()) }
            skipped.last() shouldContain "keeps com.example:used:2.0.0"
        }

        test("substitutes a local build of the declared version or later") {
            val substitution = substitution("com.example", "used", "1.0.5")

            local().execute(substitution)

            verify { substitution.useTarget(target, LOCAL_BUILD_REASON) }
        }

        test("substitutes a local build for a range it cannot compare") {
            val substitution = substitution("com.example", "used", "[2.0,3.0)")

            local().execute(substitution)

            verify { substitution.useTarget(target, LOCAL_BUILD_REASON) }
        }
    }

    context("during a state write") {

        test("refuses a module published locally and names only that module") {
            val substitution = substitution("com.example", "used", "1.1.0")

            val failure = shouldThrow<GradleException> {
                local(LocalStateWrite.LOCKS).execute(substitution)
            }

            failure.message.orEmpty() shouldContain "Refusing --write-locks"
            failure.message.orEmpty() shouldContain "com.example:used:$LOCAL"
            failure.message.orEmpty() shouldNotContain "unused"
        }

        test("refuses a local version declared outright") {
            val substitution = substitution("com.example", "declared", LOCAL)

            val failure = shouldThrow<GradleException> {
                local(LocalStateWrite.VERIFICATION_METADATA).execute(substitution)
            }

            failure.message.orEmpty() shouldContain "Refusing --write-verification-metadata"
            failure.message.orEmpty() shouldContain "com.example:declared:$LOCAL"
        }

        test("lets a local build older than the declared version through, as it keeps the release") {
            val substitution = substitution("com.example", "used", "3.0.0")

            local(LocalStateWrite.LOCKS).execute(substitution)

            verify(exactly = 0) { substitution.useTarget(any(), any()) }
        }

        test("lets every other module through") {
            val substitution = substitution("com.example", "unused", "1.1.0")

            local(LocalStateWrite.LOCKS).execute(substitution)

            verify(exactly = 0) { substitution.useTarget(any(), any()) }
        }

        test("lets a dependency on a project of the build through") {
            val substitution = projectSubstitution()

            local(LocalStateWrite.LOCKS).execute(substitution)

            verify(exactly = 0) { substitution.useTarget(any(), any()) }
        }
    }
})
