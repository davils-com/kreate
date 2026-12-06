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
import io.kotest.matchers.shouldBe
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import org.gradle.api.Action
import org.gradle.api.artifacts.repositories.MavenArtifactRepository
import org.gradle.api.artifacts.repositories.MavenRepositoryContentDescriptor
import org.gradle.api.artifacts.repositories.RepositoryContentDescriptor
import java.net.URI

class LocalRepositoryDeclarationTest : FunSpec({

    val repositoryUri = "file:/home/dev/.m2/repository/"

    fun declaration(vararg coordinates: String) = LocalRepositoryDeclaration(
        repositoryName = "KreateLocal",
        repositoryUri = repositoryUri,
        coordinates = coordinates.toList()
    )

    fun includedContent(declaration: LocalRepositoryDeclaration): RepositoryContentDescriptor {
        val repository = mockk<MavenArtifactRepository>(relaxed = true)
        val captured = slot<Action<in RepositoryContentDescriptor>>()
        every { repository.content(capture(captured)) } returns Unit
        declaration.execute(repository)

        val descriptor = mockk<RepositoryContentDescriptor>(relaxed = true)
        captured.captured.execute(descriptor)
        return descriptor
    }

    test("carries the configured name and location") {
        val repository = mockk<MavenArtifactRepository>(relaxed = true)

        declaration("com.example:core").execute(repository)

        verify { repository.name = "KreateLocal" }
        verify { repository.setUrl(repositoryUri) }
    }

    test("serves snapshots only") {
        val repository = mockk<MavenArtifactRepository>(relaxed = true)
        val captured = slot<Action<in MavenRepositoryContentDescriptor>>()
        every { repository.mavenContent(capture(captured)) } returns Unit
        declaration("com.example:core").execute(repository)

        val descriptor = mockk<MavenRepositoryContentDescriptor>(relaxed = true)
        captured.captured.execute(descriptor)

        verify { descriptor.snapshotsOnly() }
    }

    test("serves exactly the published modules") {
        val descriptor = includedContent(declaration("com.example:core", "com.example:net"))

        verify { descriptor.includeModule("com.example", "core") }
        verify { descriptor.includeModule("com.example", "net") }
    }

    test("serves only versions ending in -local-SNAPSHOT") {
        val descriptor = includedContent(declaration("com.example:core"))

        verify { descriptor.excludeVersionByRegex(".*", ".*", "(?!.*-local-SNAPSHOT$).*") }
    }

    test("records the repository as the one Kreate declared") {
        val repository = mockk<MavenArtifactRepository>(relaxed = true)

        declaration("com.example:core").execute(repository)

        LocalRepositoryRegistry.isDeclared(repository) shouldBe true
    }

    test("records the repository at the location it declared, not the one it had before") {
        val repository = mockk<MavenArtifactRepository>(relaxed = true)
        var location = URI("file:/before/")
        every { repository.url } answers { location }
        every { repository.setUrl(any<Any>()) } answers { location = URI(firstArg<String>()) }

        declaration("com.example:core").execute(repository)

        LocalRepositoryRegistry.isDeclared(repository) shouldBe true
        location = URI("file:/before/")
        LocalRepositoryRegistry.isDeclared(repository) shouldBe false
    }

    test("skips a coordinate whose group or name is empty") {
        val descriptor = includedContent(declaration(":orphan", "com.example:"))

        verify(exactly = 0) { descriptor.includeModule(any(), any()) }
    }
})
