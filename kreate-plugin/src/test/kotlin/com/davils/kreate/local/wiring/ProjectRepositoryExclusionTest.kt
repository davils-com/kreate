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

package com.davils.kreate.local.wiring

import com.davils.kreate.settings.local.LocalRepositoryRegistry
import io.kotest.core.spec.style.FunSpec
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import org.gradle.api.Action
import org.gradle.api.artifacts.repositories.ArtifactRepository
import org.gradle.api.artifacts.repositories.IvyArtifactRepository
import org.gradle.api.artifacts.repositories.MavenArtifactRepository
import org.gradle.api.artifacts.repositories.RepositoryContentDescriptor
import java.io.File
import java.net.URI

class ProjectRepositoryExclusionTest : FunSpec({

    val localRepository = File("/home/dev/.m2/repository")

    val exclusion = ProjectRepositoryExclusion()

    fun maven(address: URI): MavenArtifactRepository {
        val repository = mockk<MavenArtifactRepository>()
        every { repository.url } returns address
        return repository
    }

    fun assertExcludesLocalVersions(repository: ArtifactRepository) {
        val captured = slot<Action<in RepositoryContentDescriptor>>()
        every { repository.content(capture(captured)) } returns Unit

        exclusion.execute(repository)

        val descriptor = mockk<RepositoryContentDescriptor>(relaxed = true)
        captured.captured.execute(descriptor)
        verify { descriptor.excludeVersionByRegex("^com[.]davils($|([.].*))", ".*", ".*-local-SNAPSHOT") }
    }

    test("excludes local versions from a remote Maven repository") {
        assertExcludesLocalVersions(maven(URI("https://repo.davils.com/snapshots")))
    }

    test("excludes local versions from another file repository") {
        assertExcludesLocalVersions(maven(File("/srv/mirror").toURI()))
    }

    test("excludes local versions from a repository of another kind") {
        assertExcludesLocalVersions(mockk<IvyArtifactRepository>())
    }

    test("excludes local versions from a mavenLocal() of the build, which Kreate did not declare") {
        assertExcludesLocalVersions(maven(localRepository.toURI()))
    }

    test("excludes local versions from a Maven repository without reading its url, which may be unset") {
        assertExcludesLocalVersions(mockk<MavenArtifactRepository>())
    }

    test("leaves alone the exact repository Kreate declared") {
        val repository = maven(localRepository.toURI())
        LocalRepositoryRegistry.register(repository)

        exclusion.execute(repository)

        verify(exactly = 0) { repository.content(any()) }
    }
})
