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
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import io.mockk.every
import io.mockk.mockk
import org.gradle.api.GradleException
import org.gradle.api.initialization.IncludedBuild
import java.io.File

class CompositeAdoptionTest : FunSpec({

    val workspace = tempdir()

    fun admitting(directory: File, admits: Boolean): File {
        val trust = TRUST_RULE_XML.takeIf { admits }.orEmpty()
        val metadata = File(directory, "gradle/verification-metadata.xml")
        metadata.parentFile.mkdirs()
        metadata.writeText(
            "<verification-metadata><configuration><trusted-artifacts>$trust</trusted-artifacts>" +
                "</configuration></verification-metadata>"
        )
        return directory
    }

    class Composite {
        val builds: MutableList<FakeSettings> = mutableListOf()

        fun run() {
            builds.forEach { build -> build.loadProjects() }
            builds.first().evaluateProjects()
        }
    }

    fun Composite.build(
        name: String,
        parent: FakeSettings? = null,
        admits: Boolean = false,
        appliesPlugin: Boolean = true,
        declaresPluginRepositories: Boolean = true
    ): FakeSettings {
        val directory = admitting(workspace.freshDirectory(name), admits)
        val build = FakeSettings(fakeProviders(), workspace.freshDirectory("home"), directory, parent = parent?.gradle)
        if (parent != null) {
            val included = mockk<IncludedBuild>()
            every { included.projectDir } returns directory
            parent.includedBuilds.add(included)
        }
        every { build.pluginRepositories.isEmpty() } returns !declaresPluginRepositories
        builds.add(build)
        if (!appliesPlugin) return build

        build.settings.recordSettingsPlugin()
        build.settings.requirePluginRepositories()
        build.settings.requirePluginInEveryBuild()
        return build
    }

    context("every build of a composite whose root admits local builds") {

        test("has to apply the settings plugin") {
            val composite = Composite()
            val root = composite.build("root", admits = true)
            val library = composite.build("library", root, appliesPlugin = false)

            val failure = shouldThrow<GradleException> { composite.run() }

            failure.message.orEmpty() shouldContain library.settings.settingsDir.path
            failure.message.orEmpty() shouldContain """id("com.davils.kreate.settings")"""
        }

        test("has to apply it when it is included by an included build") {
            val composite = Composite()
            val root = composite.build("root", admits = true)
            val library = composite.build("library", root)
            val nested = composite.build("nested", library, appliesPlugin = false)

            val failure = shouldThrow<GradleException> { composite.run() }

            failure.message.orEmpty() shouldContain nested.settings.settingsDir.path
        }

        test("has to apply it when an included build includes it for its plugins") {
            val composite = Composite()
            val root = composite.build("root", admits = true)
            val library = composite.build("library", root)
            val plugins = composite.build("plugins", library, appliesPlugin = false)

            val failure = shouldThrow<GradleException> { composite.run() }

            failure.message.orEmpty() shouldContain plugins.settings.settingsDir.path
        }

        test("is checked by an included build as soon as its projects are loaded") {
            val composite = Composite()
            val root = composite.build("root", admits = true)
            val library = composite.build("library", root)
            val nested = composite.build("nested", library, appliesPlugin = false)

            val failure = shouldThrow<GradleException> { library.loadProjects() }

            failure.message.orEmpty() shouldContain nested.settings.settingsDir.path
            root.projectsEvaluated.size shouldBe 1
        }

        test("passes once each of them applies the plugin") {
            val composite = Composite()
            val root = composite.build("root", admits = true)
            val library = composite.build("library", root)
            composite.build("nested", library)

            shouldNotThrowAny { composite.run() }
        }

        test("includes the buildSrc of every build") {
            val composite = Composite()
            val root = composite.build("root", admits = true)
            val library = File(workspace.freshDirectory("library"), "buildSrc")
            library.mkdirs()
            val included = FakeSettings(
                fakeProviders(),
                workspace.freshDirectory("home"),
                library.parentFile,
                parent = root.gradle
            )
            val build = mockk<IncludedBuild>()
            every { build.projectDir } returns library.parentFile
            root.includedBuilds.add(build)
            included.settings.recordSettingsPlugin()
            included.settings.requirePluginInEveryBuild()
            composite.builds.add(included)

            val failure = shouldThrow<GradleException> { composite.run() }

            failure.message.orEmpty() shouldContain "buildSrc"
        }

        test("is not checked where the root does not admit local builds") {
            val composite = Composite()
            val root = composite.build("root")
            val library = composite.build("library", root)
            composite.build("nested", library, appliesPlugin = false)

            shouldNotThrowAny { composite.run() }
        }
    }

    context("the plugin repositories of a build governed by local builds") {

        test("have to be declared, because the implicit portal cannot be excluded") {
            val composite = Composite()

            val failure = shouldThrow<GradleException> {
                composite.build("root", admits = true, declaresPluginRepositories = false)
            }

            failure.message.orEmpty() shouldContain "gradlePluginPortal()"
        }

        test("have to be declared in an included build whose root admits local builds") {
            val composite = Composite()
            val root = composite.build("root", admits = true)

            val failure = shouldThrow<GradleException> {
                composite.build("library", root, declaresPluginRepositories = false)
            }

            failure.message.orEmpty() shouldContain "library"
            failure.message.orEmpty() shouldContain "gradlePluginPortal()"
        }

        test("are checked by the root when an included build applied its plugin before the root") {
            val composite = Composite()
            val root = composite.build("root", admits = true, appliesPlugin = false)
            composite.build("library", root, declaresPluginRepositories = false)
            root.settings.recordSettingsPlugin()
            root.settings.requirePluginRepositories()
            root.settings.requirePluginInEveryBuild()

            val failure = shouldThrow<GradleException> { composite.run() }

            failure.message.orEmpty() shouldContain "declare no plugin repositories"
        }

        test("pass when declared") {
            val composite = Composite()
            val root = composite.build("root", admits = true)
            composite.build("library", root)

            shouldNotThrowAny { composite.run() }
        }

        test("may stay implicit where no build admits local builds") {
            val composite = Composite()
            val root = composite.build("root", declaresPluginRepositories = false)
            composite.build("library", root, declaresPluginRepositories = false)

            shouldNotThrowAny { composite.run() }
        }

        test("name only the builds that lack them") {
            val composite = Composite()
            val root = composite.build("root", admits = true)
            val library = composite.build("library", root)

            shouldNotThrowAny { composite.run() }
            library.settings.settingsDir.path shouldNotContain "\n"
        }
    }
})
