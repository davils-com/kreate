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
import com.davils.kreate.settings.local.fakeProviders
import com.davils.kreate.settings.local.freshDirectory
import io.kotest.assertions.throwables.shouldNotThrowAny
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.engine.spec.tempdir
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.types.shouldBeInstanceOf
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.gradle.api.GradleException
import org.gradle.api.IsolatedAction
import org.gradle.api.Project
import java.io.File

class CompositeRulesTest : FunSpec({

    val workspace = tempdir()

    fun child(): FakeSettings =
        FakeSettings(
            fakeProviders(),
            workspace.freshDirectory("home"),
            workspace.freshDirectory("child"),
            parent = mockk()
        )

    fun beforeProjectActions(fake: FakeSettings): List<IsolatedAction<in Project>> {
        val captured = mutableListOf<IsolatedAction<in Project>>()
        verify(atLeast = 0) { fake.lifecycle.beforeProject(capture(captured)) }
        return captured
    }

    context("protecting a build") {

        test("excludes local versions from the repositories of its settings script, plugins and dependencies") {
            val build = child()

            CompositeRules { null }.protect(build.settings)

            build.buildscriptExclusion.captured.shouldBeInstanceOf<RemoteRepositoryExclusion>()
            build.pluginExclusion.captured.shouldBeInstanceOf<RemoteRepositoryExclusion>()
            build.resolutionExclusion.captured.shouldBeInstanceOf<RemoteRepositoryExclusion>()
            beforeProjectActions(build).filterIsInstance<ProjectRepositoryExclusionAction>().size shouldBe 1
        }

        test("checks where every local version it resolves came from, its script plugins included") {
            val build = child()

            CompositeRules { null }.protect(build.settings)

            build.listeners.filterIsInstance<LocalOriginCheck>().size shouldBe 1
        }

        test("guards its projects against local versions in CI") {
            val build = child()

            CompositeRules { "GITHUB_ACTIONS" }.protect(build.settings)

            beforeProjectActions(build).filterIsInstance<LocalCiGuardAction>().size shouldBe 1
        }

        test("leaves the CI guard out outside CI") {
            val build = child()

            CompositeRules { null }.protect(build.settings)

            val guards = beforeProjectActions(build).filterIsInstance<LocalCiGuardAction>()
            guards.shouldBeEmpty()
        }
    }

    context("checking a build once its settings are evaluated") {

        test("passes when it declares plugin repositories, whatever settings plugin it applies") {
            val build = child()
            every { build.pluginRepositories.isEmpty() } returns false

            shouldNotThrowAny { CompositeRules { null }.check(build.settings) }
        }

        test("fails when it leaves its plugin repositories implicit") {
            val build = child()
            every { build.pluginRepositories.isEmpty() } returns true

            val failure = shouldThrow<GradleException> { CompositeRules { null }.check(build.settings) }

            failure.message.orEmpty() shouldContain "declares no plugin repositories"
            failure.message.orEmpty() shouldContain build.settings.settingsDir.path
        }
    }

    context("checking a build Gradle configured before the watch began") {

        test("passes when it protected itself with the settings plugin") {
            val build = child()
            build.appliedPlugins[SETTINGS_PLUGIN_ID] = KreateSettingsPlugin()
            every { build.pluginRepositories.isEmpty() } returns false

            shouldNotThrowAny { CompositeRules { null }.checkConfigured(build.settings) }
        }

        test("fails when it did not") {
            val build = child()
            every { build.pluginRepositories.isEmpty() } returns false

            val failure = shouldThrow<GradleException> { CompositeRules { null }.checkConfigured(build.settings) }

            failure.message.orEmpty() shouldContain "was configured before Kreate could protect it"
            failure.message.orEmpty() shouldContain SETTINGS_PLUGIN_ID
        }

        test("still needs its plugin repositories") {
            val build = child()
            build.appliedPlugins[SETTINGS_PLUGIN_ID] = KreateSettingsPlugin()
            every { build.pluginRepositories.isEmpty() } returns true

            val failure = shouldThrow<GradleException> { CompositeRules { null }.checkConfigured(build.settings) }

            failure.message.orEmpty() shouldContain "declares no plugin repositories"
        }
    }

    context("checking the root build of a composite another build protects") {

        test("passes when the root build applies the settings plugin itself") {
            val root = child()
            root.appliedPlugins[SETTINGS_PLUGIN_ID] = KreateSettingsPlugin()

            shouldNotThrowAny { CompositeRules { null }.checkRoot(root.settings) }
        }

        test("fails when the root build carries the rule without the settings plugin") {
            val root = child()

            val failure = shouldThrow<GradleException> { CompositeRules { null }.checkRoot(root.settings) }

            failure.message.orEmpty() shouldContain "does not apply the Kreate settings"
            failure.message.orEmpty() shouldContain root.settings.settingsDir.path
        }
    }

    context("checking what a build's settings script already resolved") {

        fun foreignLocal(build: FakeSettings) {
            val local = moduleOf("com.davils", "victim", "1.1.0-local-SNAPSHOT")
            val cache = workspace.freshDirectory("cache")
            val jar = File(cache, "victim-1.1.0-local-SNAPSHOT.jar")
            build.resolvesClasspath(resolvedDependencies(listOf(local), mapOf(local to listOf(jar))))
        }

        test("refuses a local version another repository served to a build configured before the watch began") {
            val build = child()
            build.appliedPlugins[SETTINGS_PLUGIN_ID] = KreateSettingsPlugin()
            every { build.pluginRepositories.isEmpty() } returns false
            foreignLocal(build)

            val failure = shouldThrow<GradleException> { CompositeRules { null }.checkConfigured(build.settings) }

            failure.message.orEmpty() shouldContain "com.davils:victim:1.1.0-local-SNAPSHOT"
        }

        test("refuses a local version another repository served to the root build") {
            val root = child()
            root.appliedPlugins[SETTINGS_PLUGIN_ID] = KreateSettingsPlugin()
            foreignLocal(root)

            val failure = shouldThrow<GradleException> { CompositeRules { null }.checkRoot(root.settings) }

            failure.message.orEmpty() shouldContain "did not install into the local repository"
        }

        test("refuses any local version in CI") {
            val root = child()
            root.appliedPlugins[SETTINGS_PLUGIN_ID] = KreateSettingsPlugin()
            foreignLocal(root)

            val failure = shouldThrow<GradleException> { CompositeRules { "CI" }.checkRoot(root.settings) }

            failure.message.orEmpty() shouldContain "refuses to resolve a local build in CI"
        }
    }
})
