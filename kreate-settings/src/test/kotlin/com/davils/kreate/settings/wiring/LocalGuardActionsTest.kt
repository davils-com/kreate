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

import com.davils.kreate.settings.local.LocalVersionGuard
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import org.gradle.api.Action
import org.gradle.api.Project
import org.gradle.api.artifacts.Configuration
import org.gradle.api.artifacts.ConfigurationContainer
import org.gradle.api.artifacts.ResolvableDependencies
import org.gradle.api.initialization.dsl.ScriptHandler
import org.gradle.api.plugins.ExtensionContainer
import org.gradle.api.plugins.ExtraPropertiesExtension

class LocalGuardActionsTest : FunSpec({

    context("the CI guard") {

        test("checks every configuration after it resolved") {
            val configurations = mockk<ConfigurationContainer>()
            val each = slot<Action<in Configuration>>()
            every { configurations.configureEach(capture(each)) } returns Unit
            val buildscriptConfigurations = mockk<ConfigurationContainer>()
            val buildscriptEach = slot<Action<in Configuration>>()
            every { buildscriptConfigurations.configureEach(capture(buildscriptEach)) } returns Unit
            val buildscript = mockk<ScriptHandler>()
            every { buildscript.configurations } returns buildscriptConfigurations
            val project = mockk<Project>()
            every { project.configurations } returns configurations
            every { project.buildscript } returns buildscript

            LocalCiGuardAction("CI").execute(project)

            buildscriptEach.captured shouldBe each.captured

            val configuration = mockk<Configuration>()
            val incoming = mockk<ResolvableDependencies>()
            val guard = slot<Action<in ResolvableDependencies>>()
            every { configuration.incoming } returns incoming
            every { incoming.afterResolve(capture(guard)) } returns Unit
            each.captured.execute(configuration)
            guard.captured.shouldBeInstanceOf<LocalVersionGuard>()
        }
    }

    context("the route") {

        fun project(path: String): Pair<Project, ExtraPropertiesExtension> {
            val extra = mockk<ExtraPropertiesExtension>(relaxed = true)
            val extensions = mockk<ExtensionContainer>()
            every { extensions.extraProperties } returns extra
            val project = mockk<Project>()
            every { project.path } returns path
            every { project.extensions } returns extensions
            return project to extra
        }

        test("is shared with the root project") {
            val (root, extra) = project(":")

            LocalRouteAction("SETTINGS", true).execute(root)

            verify { extra.set("kreate.local.repository.route", "SETTINGS") }
            verify { extra.set("kreate.local.active", "true") }
        }

        test("is not shared with any other project") {
            val (child, extra) = project(":child")

            LocalRouteAction("SETTINGS", false).execute(child)

            verify(exactly = 0) { extra.set(any(), any()) }
        }
    }
})
