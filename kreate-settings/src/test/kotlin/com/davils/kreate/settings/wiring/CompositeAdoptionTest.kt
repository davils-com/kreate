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

import com.davils.kreate.settings.FakeSettings
import com.davils.kreate.settings.local.TRUST_RULE_XML
import com.davils.kreate.settings.local.fakeProviders
import com.davils.kreate.settings.local.freshDirectory
import io.kotest.assertions.throwables.shouldNotThrowAny
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.engine.spec.tempdir
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.string.shouldContain
import io.mockk.every
import io.mockk.mockk
import org.gradle.api.GradleException
import org.gradle.api.initialization.IncludedBuild
import java.io.File

class CompositeAdoptionTest : FunSpec({

    val workspace = tempdir()

    fun admitting(directory: File, admits: Boolean = true): File {
        val trust = TRUST_RULE_XML.takeIf { admits }.orEmpty()
        val metadata = File(directory, "gradle/verification-metadata.xml")
        metadata.parentFile.mkdirs()
        metadata.writeText(
            "<verification-metadata><configuration><trusted-artifacts>$trust</trusted-artifacts>" +
                "</configuration></verification-metadata>"
        )
        return directory
    }

    fun root(admits: Boolean = true): FakeSettings {
        val directory = admitting(workspace.freshDirectory("root"), admits)
        return FakeSettings(fakeProviders(), workspace.freshDirectory("home"), directory)
    }

    fun included(root: FakeSettings, directory: File): FakeSettings {
        val build = mockk<IncludedBuild>()
        every { build.projectDir } returns directory
        root.includedBuilds.add(build)
        return FakeSettings(fakeProviders(), workspace.freshDirectory("home"), directory, parent = root.gradle)
    }

    context("every build of a composite that admits local builds") {

        test("has to apply the settings plugin") {
            val root = root()
            val library = workspace.freshDirectory("library")
            included(root, library)

            root.settings.requirePluginInEveryBuild()

            val failure = shouldThrow<GradleException> { root.evaluateProjects() }
            failure.message.orEmpty() shouldContain library.path
            failure.message.orEmpty() shouldContain """id("com.davils.kreate.settings")"""
        }

        test("passes once each of them recorded the plugin") {
            val root = root()
            val library = included(root, workspace.freshDirectory("library"))

            library.settings.recordSettingsPlugin()
            root.settings.requirePluginInEveryBuild()

            shouldNotThrowAny { root.evaluateProjects() }
        }

        test("includes buildSrc") {
            val root = root()
            File(root.settings.settingsDir, "buildSrc").mkdirs()

            root.settings.requirePluginInEveryBuild()

            val failure = shouldThrow<GradleException> { root.evaluateProjects() }
            failure.message.orEmpty() shouldContain "buildSrc"
        }

        test("is not checked from an included build") {
            val root = root()
            val library = included(root, admitting(workspace.freshDirectory("library")))

            library.settings.requirePluginInEveryBuild()

            library.projectsEvaluated.shouldBeEmpty()
        }

        test("is not checked where the root does not admit local builds") {
            val root = root(admits = false)
            included(root, workspace.freshDirectory("library"))

            root.settings.requirePluginInEveryBuild()

            root.projectsEvaluated.shouldBeEmpty()
        }
    }

    context("the plugin repositories of a build that admits local builds") {

        test("have to be declared, because the implicit portal cannot be excluded") {
            val root = root()
            every { root.pluginRepositories.isEmpty() } returns true

            val failure = shouldThrow<GradleException> { root.settings.requirePluginRepositories() }

            failure.message.orEmpty() shouldContain "gradlePluginPortal()"
        }

        test("pass when declared") {
            val root = root()
            every { root.pluginRepositories.isEmpty() } returns false

            shouldNotThrowAny { root.settings.requirePluginRepositories() }
        }

        test("may stay implicit where the build does not admit local builds") {
            val root = root(admits = false)
            every { root.pluginRepositories.isEmpty() } returns true

            shouldNotThrowAny { root.settings.requirePluginRepositories() }
        }
    }
})
