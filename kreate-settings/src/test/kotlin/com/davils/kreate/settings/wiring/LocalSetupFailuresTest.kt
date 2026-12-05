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

import com.davils.kreate.settings.local.LocalLibrary
import com.davils.kreate.settings.local.LocalModule
import com.davils.kreate.settings.local.LocalTrustRuleState
import com.davils.kreate.settings.local.LocalWorkspace
import com.davils.kreate.settings.local.TRUST_RULE_XML
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.string.shouldContain
import org.gradle.api.initialization.resolve.RepositoriesMode
import java.io.File

class LocalSetupFailuresTest : FunSpec({

    context("an unreachable local repository") {

        test("names the mode that keeps the project repository out") {
            unreachableRepositoryFailure(RepositoriesMode.FAIL_ON_PROJECT_REPOS).message.orEmpty() shouldContain
                "repositoriesMode = FAIL_ON_PROJECT_REPOS\nrejects"
        }

        test("names a mode that ignores the project repository") {
            unreachableRepositoryFailure(RepositoriesMode.PREFER_SETTINGS).message.orEmpty() shouldContain "ignores"
        }

        test("names a mode whose project repository would drop the repositories of the settings script") {
            unreachableRepositoryFailure(RepositoriesMode.PREFER_PROJECT).message.orEmpty() shouldContain
                "would drop every repository of the settings script"
        }

        test("shows the snippet for the settings script") {
            val message = unreachableRepositoryFailure(RepositoriesMode.FAIL_ON_PROJECT_REPOS).message.orEmpty()

            message shouldContain "    dependencyResolutionManagement {"
            message shouldContain "val kreateLocal = kreateSettings.localRepository(this)"
            message shouldContain "build-logic/settings.gradle.kts"
        }
    }

    context("a refused state write") {

        test("names the option, the record and every local version") {
            val workspace = LocalWorkspace(
                listOf(
                    LocalLibrary(
                        library = "core",
                        group = "com.example",
                        repository = File("/workspace/core"),
                        version = "1.0.0-local-SNAPSHOT",
                        publishedAt = null,
                        kreateVersion = "5.7.0",
                        modules = listOf(LocalModule("com.example", "core"), LocalModule("com.example", "api"))
                    )
                )
            )

            val message = stateWriteRefusal("--write-locks", "a committed lock file", workspace).message.orEmpty()

            message shouldContain "Refusing --write-locks"
            message shouldContain "recorded into a committed lock file"
            message shouldContain "    com.example:api:1.0.0-local-SNAPSHOT\n    com.example:core:1.0.0-local-SNAPSHOT"
            message shouldContain "-Pkreate.local=false --write-locks"
        }
    }

    context("a missing trust rule") {

        val metadata = File("/workspace/gradle/verification-metadata.xml")

        test("shows the exact rule") {
            val message = trustRuleFailure(metadata, LocalTrustRuleState.MISSING).message.orEmpty()

            message shouldContain "has no trust rule for local builds"
            message shouldContain "<trusted-artifacts>\n"
            message shouldContain TRUST_RULE_XML
        }

        test("says when the metadata cannot be read") {
            trustRuleFailure(metadata, LocalTrustRuleState.UNREADABLE).message.orEmpty() shouldContain "cannot be read"
        }
    }
})
