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

package com.davils.kreate.settings

import com.davils.kreate.settings.wiring.LocalModeState
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.engine.spec.tempdir
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.types.shouldBeSameInstanceAs
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.gradle.api.artifacts.ModuleIdentifier
import org.gradle.api.artifacts.component.ModuleComponentIdentifier
import org.gradle.api.artifacts.dsl.RepositoryHandler
import org.gradle.api.artifacts.repositories.ArtifactRepository
import org.gradle.api.artifacts.repositories.MavenArtifactRepository
import org.gradle.api.internal.artifacts.repositories.ArtifactResolutionDetails
import org.gradle.api.internal.artifacts.repositories.ContentFilteringRepository
import org.gradle.api.internal.artifacts.repositories.DefaultIvyArtifactRepository
import org.gradle.testfixtures.ProjectBuilder

class KreateSettingsExtensionTest : FunSpec({

    val workspace = tempdir()

    fun extension(): KreateSettingsExtension {
        val builder = ProjectBuilder.builder()
        val project = builder.withProjectDir(workspace).build()
        return project.objects.newInstance(KreateSettingsExtension::class.java)
    }

    fun excludes(repository: ArtifactRepository, group: String): Boolean {
        val module = mockk<ModuleIdentifier>()
        every { module.group } returns group
        every { module.name } returns "archive"
        val component = mockk<ModuleComponentIdentifier>()
        every { component.group } returns group
        every { component.module } returns "archive"
        every { component.version } returns "1"
        every { component.moduleIdentifier } returns module
        val details = mockk<ArtifactResolutionDetails>(relaxed = true)
        every { details.moduleId } returns module
        every { details.componentId } returns component
        (repository as ContentFilteringRepository).contentFilter.execute(details)
        val excluded = runCatching { verify { details.notFound() } }
        return excluded.isSuccess
    }

    context("the toolchain repository of Kotlin/Native") {
        test("declares the toolchain repository of Kotlin/Native") {
            val project = ProjectBuilder.builder().build()

            val repository = extension().nativeToolchainRepository(project.repositories)

            repository.name shouldBe "KotlinNativeToolchain"
            repository.url.toString() shouldBe "https://download.jetbrains.com/kotlin/native"
            val descriptor = (repository as DefaultIvyArtifactRepository).descriptor
            descriptor.artifactPatterns shouldContainExactly listOf("[revision]/[artifact].[ext]", "[artifact].[ext]")
            project.repositories.toList() shouldContainExactly listOf(repository)
        }

        test("keeps every other group out of the toolchain repository") {
            val project = ProjectBuilder.builder().build()
            val repository = extension().nativeToolchainRepository(project.repositories)

            excludes(repository, group = "org.jetbrains.kotlin") shouldBe true
            excludes(repository, group = "kotlin-native-toolchain") shouldBe false
        }

        test("returns the repository it declared before") {
            val project = ProjectBuilder.builder().build()
            val first = extension().nativeToolchainRepository(project.repositories)

            extension().nativeToolchainRepository(project.repositories) shouldBeSameInstanceAs first
        }
    }

    test("declares the local repository through the state of the settings plugin") {
        val repositories = mockk<RepositoryHandler>()
        val repository = mockk<MavenArtifactRepository>()
        val state = mockk<LocalModeState>()
        every { state.declare(repositories) } returns repository
        val attached = extension()
        attached.state = state

        attached.localRepository(repositories) shouldBeSameInstanceAs repository
    }

    test("refuses to declare anything on an extension the plugin did not register") {
        val failure = shouldThrow<IllegalStateException> { extension().localRepository(mockk()) }

        failure.message.orEmpty() shouldContain "com.davils.kreate.settings"
    }
})
