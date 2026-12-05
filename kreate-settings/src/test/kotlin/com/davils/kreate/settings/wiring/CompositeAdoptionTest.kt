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
import com.davils.kreate.settings.KreateSettingsPlugin
import com.davils.kreate.settings.local.SETTINGS_PLUGIN_ID
import com.davils.kreate.settings.local.TRUST_RULE_REASON
import com.davils.kreate.settings.local.TRUST_RULE_XML
import com.davils.kreate.settings.local.fakeProviders
import com.davils.kreate.settings.local.freshDirectory
import io.kotest.assertions.throwables.shouldNotThrowAny
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.engine.spec.tempdir
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.gradle.api.GradleException
import org.gradle.api.Plugin
import org.gradle.api.initialization.Settings
import org.gradle.api.internal.GradleInternal
import org.gradle.api.invocation.Gradle
import org.gradle.internal.build.BuildState
import org.gradle.internal.build.RootBuildState
import java.io.File

class CompositeAdoptionTest : FunSpec({

    val workspace = tempdir()

    fun metadataIn(directory: File, trust: String): File {
        val metadata = File(directory, "gradle/verification-metadata.xml")
        metadata.parentFile.mkdirs()
        metadata.writeText(
            "<verification-metadata><configuration><trusted-artifacts>$trust</trusted-artifacts>" +
                "</configuration></verification-metadata>"
        )
        return directory
    }

    fun build(name: String, trust: String = "", parent: GradleInternal? = null): FakeSettings {
        val directory = metadataIn(workspace.freshDirectory(name), trust)
        return FakeSettings(fakeProviders(), workspace.freshDirectory("home"), directory, parent = parent)
    }

    fun watchOver(rootDirectory: File): BuildTreeWatch {
        val watch = mockk<BuildTreeWatch>(relaxed = true)
        every { watch.rootDirectory } returns rootDirectory
        return watch
    }

    val rules = CompositeRules { null }

    context("a root build") {

        test("whose metadata admits local builds starts the watch over its composite") {
            val root = build("root", TRUST_RULE_XML)
            val watch = watchOver(root.settings.settingsDir)

            root.settings.governComposite(rules) { watch }

            verify { watch.start(rules) }
        }

        test("whose metadata carries a variant of the rule starts it as well") {
            val root = build("root", TRUST_RULE_XML.replace(TRUST_RULE_REASON, "r"))
            val watch = watchOver(root.settings.settingsDir)

            root.settings.governComposite(rules) { watch }

            verify { watch.start(rules) }
        }

        test("whose metadata does not admit local builds starts nothing") {
            val root = build("root")
            val watch = watchOver(File("elsewhere"))

            root.settings.governComposite(rules) { watch }

            verify(exactly = 0) { watch.start(any()) }
        }

        test("fails when the build registry of Gradle cannot be reached") {
            val root = build("root", TRUST_RULE_XML)

            val failure = shouldThrow<GradleException> { root.settings.governComposite(rules) { null } }

            failure.message.orEmpty() shouldContain "cannot reach the build"
            failure.message.orEmpty() shouldContain root.settings.settingsDir.path
        }

        test("reaches the build registry of Gradle by default") {
            val root = build("root", TRUST_RULE_XML)

            shouldNotThrowAny { root.settings.governComposite(rules) }
        }
    }

    context("any other build") {

        test("starts the watch when the root build admits local builds") {
            val root = build("root", TRUST_RULE_XML)
            val library = build("library", parent = mockk())
            val watch = watchOver(root.settings.settingsDir)

            library.settings.governComposite(rules) { watch }

            verify { watch.start(rules) }
        }

        test("leaves the composite alone when the root build does not admit local builds") {
            val root = build("root")
            val library = build("library", TRUST_RULE_XML, parent = mockk())
            val watch = watchOver(root.settings.settingsDir)

            library.settings.governComposite(rules) { watch }

            verify(exactly = 0) { watch.start(any()) }
        }

        test("leaves the composite alone when the build registry cannot be reached") {
            val library = build("library", TRUST_RULE_XML, parent = mockk())

            shouldNotThrowAny { library.settings.governComposite(rules) { null } }
        }
    }

    context("the root of a build tree") {

        test("is a build without a parent") {
            build("root").gradle.isBuildTreeRoot() shouldBe true
        }

        test("is a build whose owner roots a nested build tree, as a GradleBuild task runs") {
            val nested = build("nested", parent = mockk())
            every { nested.gradle.owner } returns mockk<RootBuildState>()

            nested.gradle.isBuildTreeRoot() shouldBe true
        }

        test("is no included build") {
            val library = build("library", parent = mockk())
            every { library.gradle.owner } returns mockk<BuildState>()

            library.gradle.isBuildTreeRoot() shouldBe false
        }

        test("falls back to the parent outside Gradle's own types") {
            val gradle = mockk<Gradle>()
            every { gradle.parent } returns mockk()

            gradle.isBuildTreeRoot() shouldBe false
        }
    }

    context("a build that protects itself") {

        test("applies this very settings plugin") {
            val library = build("library", parent = mockk())
            library.appliedPlugins[SETTINGS_PLUGIN_ID] = KreateSettingsPlugin()

            library.settings.appliesProtectingPlugin() shouldBe true
        }

        test("does not when it applies no settings plugin of that id") {
            build("library", parent = mockk()).settings.appliesProtectingPlugin() shouldBe false
        }

        test("does not when another plugin claims the id") {
            val library = build("library", parent = mockk())
            library.appliedPlugins[SETTINGS_PLUGIN_ID] = Plugin<Settings> { }

            library.settings.appliesProtectingPlugin() shouldBe false
        }

        test("needs Kreate 5.7.0 or later") {
            isProtectingVersion("5.7.0") shouldBe true
            isProtectingVersion("5.7.0-local-SNAPSHOT") shouldBe true
            isProtectingVersion("5.7.1") shouldBe true
            isProtectingVersion("5.10.0") shouldBe true
            isProtectingVersion("6") shouldBe true
            isProtectingVersion("5.6.3") shouldBe false
            isProtectingVersion("5.7") shouldBe true
            isProtectingVersion("4.9.9") shouldBe false
            isProtectingVersion("snapshot") shouldBe false
        }
    }

    context("the plugin repositories of a build") {

        test("have to be declared when its metadata admits local builds") {
            val root = build("root", TRUST_RULE_XML)
            every { root.pluginRepositories.isEmpty() } returns true

            val failure = shouldThrow<GradleException> { root.settings.requirePluginRepositories() }

            failure.message.orEmpty() shouldContain "declares no plugin repositories"
        }

        test("pass when declared") {
            val root = build("root", TRUST_RULE_XML)
            every { root.pluginRepositories.isEmpty() } returns false

            shouldNotThrowAny { root.settings.requirePluginRepositories() }
        }

        test("may stay implicit when its metadata does not admit local builds") {
            val root = build("root")
            every { root.pluginRepositories.isEmpty() } returns true

            shouldNotThrowAny { root.settings.requirePluginRepositories() }
        }
    }
})
