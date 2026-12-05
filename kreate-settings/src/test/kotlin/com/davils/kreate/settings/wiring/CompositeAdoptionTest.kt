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
import com.davils.kreate.settings.local.SETTINGS_PLUGIN_ID
import com.davils.kreate.settings.local.TRUST_RULE_REASON
import com.davils.kreate.settings.local.TRUST_RULE_XML
import com.davils.kreate.settings.local.fakeProviders
import com.davils.kreate.settings.local.freshDirectory
import io.kotest.assertions.throwables.shouldNotThrowAny
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.engine.spec.tempdir
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import org.gradle.api.Action
import org.gradle.api.GradleException
import org.gradle.api.initialization.Settings
import org.gradle.api.internal.GradleInternal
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

    fun build(
        name: String,
        trust: String = "",
        parent: GradleInternal? = null,
        appliesPlugin: Boolean = true,
        declaresPluginRepositories: Boolean = true
    ): FakeSettings {
        val directory = metadataIn(workspace.freshDirectory(name), trust)
        val build = FakeSettings(fakeProviders(), workspace.freshDirectory("home"), directory, parent = parent)
        every { build.pluginRepositories.isEmpty() } returns !declaresPluginRepositories
        if (appliesPlugin) build.appliedPlugins.add(SETTINGS_PLUGIN_ID)
        return build
    }

    fun checkOf(root: FakeSettings): Action<Settings> {
        val watch = mockk<BuildTreeWatch>()
        val check = slot<Action<Settings>>()
        every { watch.eachBuild(capture(check)) } returns Unit
        root.settings.governComposite { watch }
        return check.captured
    }

    context("a root build") {

        test("whose metadata admits local builds watches every build of its composite") {
            val root = build("root", TRUST_RULE_XML)
            val watch = mockk<BuildTreeWatch>(relaxed = true)

            root.settings.governComposite { watch }

            verify { watch.eachBuild(any()) }
        }

        test("whose metadata carries a variant of the rule watches them as well") {
            val root = build("root", TRUST_RULE_XML.replace(TRUST_RULE_REASON, "r"))
            val watch = mockk<BuildTreeWatch>(relaxed = true)

            root.settings.governComposite { watch }

            verify { watch.eachBuild(any()) }
        }

        test("whose metadata does not admit local builds watches nothing") {
            val root = build("root")

            shouldNotThrowAny { root.settings.governComposite { error("watched") } }
        }

        test("fails when the build registry of Gradle cannot be reached") {
            val root = build("root", TRUST_RULE_XML)

            val failure = shouldThrow<GradleException> { root.settings.governComposite { null } }

            failure.message.orEmpty() shouldContain "cannot reach the build"
            failure.message.orEmpty() shouldContain root.settings.settingsDir.path
        }

        test("reaches the build registry of Gradle by default") {
            val root = build("root", TRUST_RULE_XML)

            shouldNotThrowAny { root.settings.governComposite() }
        }
    }

    context("an included build") {

        test("leaves the watch to the root, even when its own metadata admits local builds") {
            val library = build("library", TRUST_RULE_XML, parent = mockk())

            shouldNotThrowAny { library.settings.governComposite { error("watched") } }
        }
    }

    context("every other build of a governed composite") {

        test("passes when it applies the settings plugin and declares its plugin repositories") {
            val check = checkOf(build("root", TRUST_RULE_XML))
            val library = build("library", parent = mockk())

            shouldNotThrowAny { check.execute(library.settings) }
        }

        test("fails without the settings plugin, naming its settings directory") {
            val check = checkOf(build("root", TRUST_RULE_XML))
            val library = build("library", parent = mockk(), appliesPlugin = false)
            every { library.settings.rootDir } returns File(library.settings.settingsDir, "relocated")

            val failure = shouldThrow<GradleException> { check.execute(library.settings) }

            failure.message.orEmpty() shouldContain "does not apply the Kreate"
            failure.message.orEmpty() shouldContain library.settings.settingsDir.path
            failure.message.orEmpty() shouldNotContain "relocated"
            failure.message.orEmpty() shouldContain SETTINGS_PLUGIN_ID
        }

        test("fails without plugin repositories of its own, naming its settings directory") {
            val check = checkOf(build("root", TRUST_RULE_XML))
            val library = build("library", parent = mockk(), declaresPluginRepositories = false)
            every { library.settings.rootDir } returns File(library.settings.settingsDir, "relocated")

            val failure = shouldThrow<GradleException> { check.execute(library.settings) }

            failure.message.orEmpty() shouldContain "declares no plugin repositories"
            failure.message.orEmpty() shouldContain library.settings.settingsDir.path
            failure.message.orEmpty() shouldNotContain "relocated"
            failure.message.orEmpty() shouldContain "gradlePluginPortal()"
        }
    }

    context("the plugin repositories of a build") {

        test("have to be declared when its metadata admits local builds") {
            val root = build("root", TRUST_RULE_XML, declaresPluginRepositories = false)

            val failure = shouldThrow<GradleException> { root.settings.requirePluginRepositories() }

            failure.message.orEmpty() shouldContain "declares no plugin repositories"
        }

        test("pass when declared") {
            val root = build("root", TRUST_RULE_XML)

            shouldNotThrowAny { root.settings.requirePluginRepositories() }
        }

        test("may stay implicit when its metadata does not admit local builds") {
            val root = build("root", declaresPluginRepositories = false)

            shouldNotThrowAny { root.settings.requirePluginRepositories() }
        }
    }
})
