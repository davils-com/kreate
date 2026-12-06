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

import com.davils.kreate.settings.local.LocalRepositoryRegistry
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.types.shouldBeInstanceOf
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import org.gradle.api.Action
import org.gradle.api.Project
import org.gradle.api.artifacts.dsl.RepositoryHandler
import org.gradle.api.artifacts.repositories.ArtifactRepository
import org.gradle.api.artifacts.repositories.MavenArtifactRepository
import org.gradle.api.artifacts.repositories.RepositoryContentDescriptor
import org.gradle.api.initialization.dsl.ScriptHandler
import java.net.URI

class RemoteRepositoryExclusionTest : FunSpec({

    test("excludes every local version of com.davils from a repository") {
        val repository = mockk<ArtifactRepository>()
        val captured = slot<Action<in RepositoryContentDescriptor>>()
        every { repository.content(capture(captured)) } returns Unit

        RemoteRepositoryExclusion().execute(repository)

        val descriptor = mockk<RepositoryContentDescriptor>(relaxed = true)
        captured.captured.execute(descriptor)
        verify { descriptor.excludeVersionByRegex("^com[.]davils($|([.].*))", ".*", ".*-local-SNAPSHOT") }
        verify {
            descriptor.excludeVersionByRegex("^com[.]davils($|([.].*))", ".*", ".*-local-[0-9]{8}[.][0-9]{6}-[0-9]+")
        }
    }

    test("leaves alone the exact repository Kreate declared") {
        val repository = mockk<MavenArtifactRepository>()
        every { repository.url } returns URI("file:/m2/")
        LocalRepositoryRegistry.register(repository)

        RemoteRepositoryExclusion().execute(repository)

        verify(exactly = 0) { repository.content(any()) }
    }

    test("excludes a repository Kreate did not declare, even one pointing at the same directory") {
        val declared = mockk<MavenArtifactRepository>()
        every { declared.url } returns URI("file:/m2/")
        val users = mockk<MavenArtifactRepository>()
        every { users.url } returns URI("file:/m2/")
        LocalRepositoryRegistry.register(declared)
        every { users.content(any()) } returns Unit

        RemoteRepositoryExclusion().execute(users)

        verify { users.content(any()) }
    }

    test("reaches the repositories and the buildscript repositories of every project") {
        val repositories = mockk<RepositoryHandler>()
        val buildscriptRepositories = mockk<RepositoryHandler>()
        val each = slot<Action<in ArtifactRepository>>()
        val buildscriptEach = slot<Action<in ArtifactRepository>>()
        every { repositories.configureEach(capture(each)) } returns Unit
        every { buildscriptRepositories.configureEach(capture(buildscriptEach)) } returns Unit
        val buildscript = mockk<ScriptHandler>()
        every { buildscript.repositories } returns buildscriptRepositories
        val project = mockk<Project>()
        every { project.repositories } returns repositories
        every { project.buildscript } returns buildscript

        ProjectRepositoryExclusionAction().execute(project)

        each.captured.shouldBeInstanceOf<RemoteRepositoryExclusion>()
        buildscriptEach.captured.shouldBeInstanceOf<RemoteRepositoryExclusion>()
    }
})
