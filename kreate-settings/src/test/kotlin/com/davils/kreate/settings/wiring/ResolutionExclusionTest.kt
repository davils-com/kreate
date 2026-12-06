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
import com.davils.kreate.settings.local.TRUST_RULE_GROUP
import io.kotest.assertions.throwables.shouldNotThrowAny
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.mockk.mockk
import org.gradle.api.GradleException
import org.gradle.api.Project
import org.gradle.api.artifacts.repositories.ArtifactRepository
import org.gradle.api.artifacts.repositories.MavenArtifactRepository
import org.gradle.api.internal.artifacts.repositories.ContentFilteringRepository
import org.gradle.testfixtures.ProjectBuilder

class ResolutionExclusionTest : FunSpec({

    val project: Project = ProjectBuilder.builder().build()

    fun repository(location: String = "file:/remote/"): MavenArtifactRepository =
        project.repositories.maven { url = project.uri(location) }

    fun used(repository: ArtifactRepository): ArtifactRepository {
        (repository as ContentFilteringRepository).contentFilter
        return repository
    }

    fun declared(): MavenArtifactRepository {
        val repository = repository("file:/m2/")
        LocalRepositoryRegistry.register(repository)
        return repository
    }

    test("excludes local versions of com.davils from a repository before its first resolution") {
        val repository = repository()

        ResolutionExclusion.enforce(repository, ":classpath")

        ResolutionExclusion.excludesLocalVersions(repository) shouldBe true
    }

    test("leaves alone the local repository Kreate declared") {
        val repository = declared()

        ResolutionExclusion.enforce(repository, ":classpath")

        ResolutionExclusion.excludesLocalVersions(repository) shouldBe false
    }

    test("excludes local versions from the declared local repository once it points elsewhere") {
        val repository = declared()
        repository.setUrl("file:/elsewhere/")

        ResolutionExclusion.enforce(repository, ":classpath")

        ResolutionExclusion.excludesLocalVersions(repository) shouldBe true
    }

    test("fails when the declared local repository was pointed elsewhere after Gradle used it") {
        val repository = used(declared())
        (repository as MavenArtifactRepository).setUrl("file:/elsewhere/")

        val failure = shouldThrow<GradleException> { ResolutionExclusion.enforce(repository, ":classpath") }

        failure.message.orEmpty() shouldContain "was pointed\nelsewhere after Gradle had already used it"
        failure.message.orEmpty() shouldContain ":classpath"
    }

    test("accepts a repository Gradle already used that excludes local versions itself") {
        val repository = repository()
        repository.content { excludeVersionByRegex(TRUST_RULE_GROUP, ".*", ".*-local-SNAPSHOT") }

        shouldNotThrowAny { ResolutionExclusion.enforce(used(repository), ":classpath") }
    }

    test("leaves a repository Gradle used before Kreate saw it to the check after the resolution") {
        val repository = used(repository())

        shouldNotThrowAny { ResolutionExclusion.enforce(repository, ":classpath") }
        ResolutionExclusion.excludesLocalVersions(repository) shouldBe false
    }

    test("checks every repository once") {
        val repository = repository()
        ResolutionExclusion.enforce(repository, ":classpath")
        used(repository)
        LocalRepositoryRegistry.register(repository)
        repository.setUrl("file:/elsewhere/")

        shouldNotThrowAny { ResolutionExclusion.enforce(repository, ":classpath") }
    }

    test("does not take a repository that serves only some modules for one that excludes local versions") {
        val repository = repository()
        repository.content { includeModule("com.davils", "victim") }

        ResolutionExclusion.excludesLocalVersions(repository) shouldBe false
    }

    test("does not take a repository without a content filter for one that excludes local versions") {
        ResolutionExclusion.excludesLocalVersions(mockk<ArtifactRepository>()) shouldBe false
    }
})
