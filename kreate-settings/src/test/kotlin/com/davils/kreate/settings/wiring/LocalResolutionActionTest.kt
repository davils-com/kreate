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

import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.types.shouldBeInstanceOf
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import org.gradle.api.Action
import org.gradle.api.Project
import org.gradle.api.artifacts.Configuration
import org.gradle.api.artifacts.ConfigurationContainer
import org.gradle.api.artifacts.ResolutionStrategy
import org.gradle.api.artifacts.ResolvableDependencies
import org.gradle.api.artifacts.dsl.RepositoryHandler
import org.gradle.api.artifacts.repositories.MavenArtifactRepository
import java.util.concurrent.TimeUnit

class LocalResolutionActionTest : FunSpec({

    fun action(
        declaresProjectRepository: Boolean = true,
        stateWrite: LocalStateWrite? = null
    ) = LocalResolutionAction(
        substitutions = hashMapOf("com.example:core" to "1.0.0-local-SNAPSHOT"),
        repositoryName = "KreateLocal",
        repositoryUri = "file:/home/dev/.m2/repository/",
        repositoryPath = "/home/dev/.m2/repository",
        declaresProjectRepository = declaresProjectRepository,
        ownership = LocalOwnership(hashMapOf("com.example:core" to "/work/core"), HashSet()),
        stateWrite = stateWrite
    )

    fun project(repositories: RepositoryHandler, configurations: ConfigurationContainer): Project {
        val project = mockk<Project>(relaxed = true)
        every { project.repositories } returns repositories
        every { project.configurations } returns configurations
        return project
    }

    fun configurationActionOf(action: LocalResolutionAction): Action<in Configuration> {
        val configurations = mockk<ConfigurationContainer>()
        val captured = slot<Action<in Configuration>>()
        every { configurations.configureEach(capture(captured)) } returns Unit
        action.execute(project(mockk(relaxed = true), configurations))
        return captured.captured
    }

    fun configuredStrategy(action: LocalResolutionAction): ResolutionStrategy {
        val configuration = mockk<Configuration>(relaxed = true)
        val strategyAction = slot<Action<in ResolutionStrategy>>()
        every { configuration.resolutionStrategy(capture(strategyAction)) } returns configuration
        configurationActionOf(action).execute(configuration)

        val strategy = mockk<ResolutionStrategy>(relaxed = true)
        strategyAction.captured.execute(strategy)
        return strategy
    }

    context("the project repository") {

        test("is declared where the settings script did not declare the local repository") {
            val repositories = mockk<RepositoryHandler>()
            val captured = slot<Action<in MavenArtifactRepository>>()
            every { repositories.maven(capture(captured)) } returns mockk()

            action().execute(project(repositories, mockk(relaxed = true)))

            captured.captured.shouldBeInstanceOf<LocalRepositoryDeclaration>()
        }

        test("is left out once the settings script declared the local repository") {
            val project = mockk<Project>(relaxed = true)

            action(declaresProjectRepository = false).execute(project)

            verify(exactly = 0) { project.repositories }
        }
    }

    context("every configuration") {

        test("substitutes the published versions through a dependency rule, never by force") {
            val strategy = configuredStrategy(action())

            verify { strategy.dependencySubstitution.all(any<LocalSubstitution>()) }
            verify(exactly = 0) { strategy.force(*anyVararg()) }
        }

        test("never caches a changing local module") {
            val strategy = configuredStrategy(action())

            verify { strategy.cacheChangingModulesFor(0, TimeUnit.SECONDS) }
        }

        test("checks after resolution that the local builds were reachable") {
            val configuration = mockk<Configuration>(relaxed = true)
            val incoming = mockk<ResolvableDependencies>(relaxed = true)
            every { configuration.incoming } returns incoming
            val captured = slot<Action<in ResolvableDependencies>>()
            every { incoming.afterResolve(capture(captured)) } returns Unit

            configurationActionOf(action()).execute(configuration)

            captured.captured.shouldBeInstanceOf<LocalReachabilityCheck>()
        }

        test("releases its lock before resolution when it resolves a local build") {
            val configuration = mockk<Configuration>(relaxed = true)
            val incoming = mockk<ResolvableDependencies>(relaxed = true)
            every { configuration.incoming } returns incoming
            val captured = slot<Action<in ResolvableDependencies>>()
            every { incoming.beforeResolve(capture(captured)) } returns Unit

            configurationActionOf(action()).execute(configuration)

            captured.captured.shouldBeInstanceOf<LocalLockRelease>()
        }

        test("keeps its lock and skips the reachability check while a state write is refused") {
            val configuration = mockk<Configuration>(relaxed = true)
            val incoming = mockk<ResolvableDependencies>(relaxed = true)
            every { configuration.incoming } returns incoming

            configurationActionOf(action(stateWrite = LocalStateWrite.LOCKS)).execute(configuration)

            verify(exactly = 0) { incoming.beforeResolve(any<Action<in ResolvableDependencies>>()) }
            verify(exactly = 0) { incoming.afterResolve(any<Action<in ResolvableDependencies>>()) }
        }
    }
})
