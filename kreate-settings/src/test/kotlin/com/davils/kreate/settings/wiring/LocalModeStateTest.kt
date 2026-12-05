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
import com.davils.kreate.settings.KreateSettingsExtension
import com.davils.kreate.settings.local.LocalLibrary
import com.davils.kreate.settings.local.LocalMode
import com.davils.kreate.settings.local.LocalModule
import com.davils.kreate.settings.local.LocalRepositoryRegistry
import com.davils.kreate.settings.local.LocalRepositoryRoute
import com.davils.kreate.settings.local.LocalWorkspace
import com.davils.kreate.settings.local.MAVEN_REPO_LOCAL_PROPERTY
import com.davils.kreate.settings.local.fakeProviders
import com.davils.kreate.settings.local.freshDirectory
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.engine.spec.tempdir
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import io.kotest.matchers.types.shouldBeSameInstanceAs
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.gradle.api.Action
import org.gradle.api.artifacts.dsl.RepositoryHandler
import org.gradle.api.artifacts.repositories.MavenArtifactRepository
import org.gradle.api.initialization.resolve.RepositoriesMode
import org.gradle.api.provider.ProviderFactory
import org.gradle.testfixtures.ProjectBuilder

class LocalModeStateTest : FunSpec({

    val workspace = tempdir()

    val published = LocalWorkspace(
        listOf(
            LocalLibrary(
                library = "core",
                group = "com.example",
                repository = workspace,
                version = "1.0.0-local-SNAPSHOT",
                publishedAt = null,
                kreateVersion = "5.7.0",
                modules = listOf(LocalModule(group = "com.example", name = "core"))
            )
        )
    )

    fun extension(): KreateSettingsExtension {
        val builder = ProjectBuilder.builder()
        val project = builder.withProjectDir(workspace.freshDirectory("project")).build()
        return project.objects.newInstance(KreateSettingsExtension::class.java)
    }

    fun publishing(): ProviderFactory = fakeProviders(
        systemProperties = mapOf(MAVEN_REPO_LOCAL_PROPERTY to workspace.freshDirectory("m2").path),
        workspace = published
    )

    fun fake(
        providers: ProviderFactory,
        repositoriesMode: RepositoriesMode = RepositoriesMode.FAIL_ON_PROJECT_REPOS
    ) = FakeSettings(
        providers = providers,
        gradleUserHome = workspace.freshDirectory("home"),
        settingsDirectory = workspace.freshDirectory("settings"),
        repositoriesMode = repositoriesMode
    )

    context("the mode") {

        test("is off when the repository switched it off") {
            val switchedOff = extension()
            switchedOff.enabled.set(false)

            val mode = LocalModeState(fake(publishing()).settings, switchedOff).mode

            mode.shouldBeInstanceOf<LocalMode.Inactive>()
        }

        test("is on while local builds are published") {
            val mode = LocalModeState(fake(publishing()).settings, extension()).mode

            mode.shouldBeInstanceOf<LocalMode.Active>()
        }
    }

    context("declaring the local repository") {

        test("declares nothing while local mode is off") {
            val repositories = mockk<RepositoryHandler>()

            val declared = LocalModeState(fake(fakeProviders()).settings, extension()).declare(repositories)

            declared.shouldBeNull()
            verify(exactly = 0) { repositories.maven(any<Action<in MavenArtifactRepository>>()) }
        }

        test("declares the local repository once per handler") {
            val repository = mockk<MavenArtifactRepository>()
            val repositories = mockk<RepositoryHandler>()
            every { repositories.maven(any<Action<in MavenArtifactRepository>>()) } returns repository
            val state = LocalModeState(fake(publishing()).settings, extension())

            state.declare(repositories) shouldBeSameInstanceAs repository
            state.declare(repositories) shouldBeSameInstanceAs repository

            verify(exactly = 1) { repositories.maven(any<Action<in MavenArtifactRepository>>()) }
        }

        test("records the declared repository so the exclusion of remotes skips exactly it") {
            val repositories = mockk<RepositoryHandler>()
            val repository = mockk<MavenArtifactRepository>(relaxed = true)
            val state = LocalModeState(fake(publishing()).settings, extension())
            every { repositories.maven(any<Action<in MavenArtifactRepository>>()) } answers {
                firstArg<Action<in MavenArtifactRepository>>().execute(repository)
                repository
            }

            state.declare(repositories)

            LocalRepositoryRegistry.isDeclared(repository) shouldBe true
        }

        test("fixes the extension so a later change fails") {
            val configured = extension()
            val state = LocalModeState(fake(fakeProviders()).settings, configured)

            state.declare(mockk())

            shouldThrow<IllegalStateException> { configured.enabled.set(false) }
        }
    }

    context("the route to the local repository") {

        test("goes through the settings once the script declared the repository there") {
            val settings = fake(publishing())
            val state = LocalModeState(settings.settings, extension())
            every { settings.resolutionRepositories.maven(any<Action<in MavenArtifactRepository>>()) } returns mockk()
            state.declare(settings.resolutionRepositories)

            state.routeIn(settings.settings) shouldBe LocalRepositoryRoute.SETTINGS
        }

        test("goes through a project repository where the build prefers those and declares none itself") {
            val settings = fake(publishing(), RepositoriesMode.PREFER_PROJECT)
            every { settings.resolutionRepositories.isEmpty() } returns true

            LocalModeState(settings.settings, extension()).routeIn(settings.settings) shouldBe
                LocalRepositoryRoute.PROJECT
        }

        test("is unreachable where a project repository would drop the repositories of the settings script") {
            val settings = fake(publishing(), RepositoriesMode.PREFER_PROJECT)
            every { settings.resolutionRepositories.isEmpty() } returns false

            LocalModeState(settings.settings, extension()).routeIn(settings.settings) shouldBe
                LocalRepositoryRoute.UNREACHABLE
        }

        test("is unreachable where the build rejects project repositories") {
            val settings = fake(publishing())

            LocalModeState(settings.settings, extension()).routeIn(settings.settings) shouldBe
                LocalRepositoryRoute.UNREACHABLE
        }
    }
})
