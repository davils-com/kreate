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
import org.gradle.api.artifacts.DependencyResolveDetails
import org.gradle.api.artifacts.ModuleVersionSelector

private const val LOCAL: String = "1.1.0-local-SNAPSHOT"

class LocalSubstitutionTest : FunSpec({

    val substitutions = hashMapOf("com.example:used" to LOCAL)

    fun details(group: String, name: String, version: String?): DependencyResolveDetails {
        val requested = mockk<ModuleVersionSelector>()
        every { requested.group } returns group
        every { requested.name } returns name
        every { requested.version } returns version
        val details = mockk<DependencyResolveDetails>(relaxed = true)
        every { details.requested } returns requested
        return details
    }

    context("outside a state write") {

        test("resolves a module published locally from the local build and says why") {
            val details = details("com.example", "used", "1.1.0")

            LocalSubstitution(substitutions, null).execute(details)

            verify { details.useVersion(LOCAL) }
            verify { details.because(LOCAL_BUILD_REASON) }
        }

        test("leaves every module that was not published locally alone") {
            val details = details("com.example", "unused", "1.1.0")

            LocalSubstitution(substitutions, null).execute(details)

            verify(exactly = 0) { details.useVersion(any()) }
            verify(exactly = 0) { details.because(any()) }
        }

        test("leaves a local version declared outright to the origin check") {
            val details = details("com.example", "declared", LOCAL)

            LocalSubstitution(substitutions, null).execute(details)

            verify(exactly = 0) { details.useVersion(any()) }
        }

        test("leaves a request without a version alone") {
            val details = details("com.example", "unused", null)

            LocalSubstitution(substitutions, null).execute(details)

            verify(exactly = 0) { details.useVersion(any()) }
        }
    }

    context("during a state write") {

        test("refuses a module published locally and names only that module") {
            val details = details("com.example", "used", "1.1.0")

            val failure = shouldThrow<GradleException> {
                LocalSubstitution(substitutions, LocalStateWrite.LOCKS).execute(details)
            }

            failure.message.orEmpty() shouldContain "Refusing --write-locks"
            failure.message.orEmpty() shouldContain "com.example:used:$LOCAL"
            failure.message.orEmpty() shouldNotContain "unused"
        }

        test("refuses a local version declared outright") {
            val details = details("com.example", "declared", LOCAL)

            val failure = shouldThrow<GradleException> {
                LocalSubstitution(substitutions, LocalStateWrite.VERIFICATION_METADATA).execute(details)
            }

            failure.message.orEmpty() shouldContain "Refusing --write-verification-metadata"
            failure.message.orEmpty() shouldContain "com.example:declared:$LOCAL"
        }

        test("lets every other module through") {
            val details = details("com.example", "unused", "1.1.0")

            LocalSubstitution(substitutions, LocalStateWrite.LOCKS).execute(details)

            verify(exactly = 0) { details.useVersion(any()) }
        }
    }
})
