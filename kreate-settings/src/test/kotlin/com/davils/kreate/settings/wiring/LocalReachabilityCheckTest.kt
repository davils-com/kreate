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

import com.davils.kreate.settings.local.freshDirectory
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.engine.spec.tempdir
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import io.mockk.every
import io.mockk.mockk
import org.gradle.api.GradleException
import org.gradle.api.artifacts.ResolvableDependencies
import org.gradle.api.artifacts.component.ModuleComponentSelector
import org.gradle.api.artifacts.component.ProjectComponentSelector
import org.gradle.api.artifacts.result.DependencyResult
import org.gradle.api.artifacts.result.ResolutionResult
import org.gradle.api.artifacts.result.ResolvedDependencyResult
import org.gradle.api.artifacts.result.UnresolvedDependencyResult
import java.io.File

class LocalReachabilityCheckTest : FunSpec({

    val workspace = tempdir()

    fun unresolved(
        group: String,
        module: String,
        failure: Throwable = IllegalStateException("Could not find com.example:core")
    ): UnresolvedDependencyResult {
        val selector = mockk<ModuleComponentSelector>()
        every { selector.group } returns group
        every { selector.module } returns module
        val dependency = mockk<UnresolvedDependencyResult>()
        every { dependency.requested } returns selector
        every { dependency.failure } returns failure
        return dependency
    }

    fun dependencies(vararg results: DependencyResult): ResolvableDependencies {
        val result = mockk<ResolutionResult>()
        every { result.allDependencies } returns results.toSet()
        val dependencies = mockk<ResolvableDependencies>()
        every { dependencies.resolutionResult } returns result
        every { dependencies.path } returns ":app:runtimeClasspath"
        return dependencies
    }

    fun check(repository: File) = LocalReachabilityCheck(
        substitutions = hashMapOf("com.example:core" to "1.0.0-local-SNAPSHOT"),
        repositoryPath = repository.path
    )

    fun installed(repository: File) {
        File(repository, "com/example/core/1.0.0-local-SNAPSHOT").mkdirs()
    }

    test("accepts a resolution in which every dependency resolved") {
        val repository = workspace.freshDirectory()

        check(repository).execute(dependencies(mockk<ResolvedDependencyResult>()))
    }

    test("ignores unresolved dependencies that are not local builds") {
        val repository = workspace.freshDirectory()
        val project = mockk<UnresolvedDependencyResult>()
        every { project.requested } returns mockk<ProjectComponentSelector>()

        check(repository).execute(dependencies(unresolved("com.example", "other"), project))
    }

    test("names the snippet when an installed local build was not reachable") {
        val repository = workspace.freshDirectory()
        installed(repository)

        val failure = shouldThrow<GradleException> {
            check(repository).execute(dependencies(unresolved("com.example", "core")))
        }

        failure.message.orEmpty() shouldContain "no repository of this build may"
        failure.message.orEmpty() shouldContain "com.example:core:1.0.0-local-SNAPSHOT"
        failure.message.orEmpty() shouldContain "kreateSettings.localRepository(this)"
        failure.message.orEmpty() shouldContain ":app:runtimeClasspath"
    }

    test("names the missing variant instead of the repository setup") {
        val repository = workspace.freshDirectory()
        installed(repository)
        val cause = IllegalStateException("No matching variant of com.example:core:1.0.0-local-SNAPSHOT was found.")
        val failure = IllegalStateException("Could not resolve com.example:core:1.0.0.", cause)

        val thrown = shouldThrow<GradleException> {
            check(repository).execute(dependencies(unresolved("com.example", "core", failure)))
        }

        thrown.message.orEmpty() shouldContain "do not carry the variant"
        thrown.message.orEmpty() shouldContain "com.example:core:1.0.0-local-SNAPSHOT"
        thrown.message.orEmpty() shouldNotContain "exclusiveContent"
    }

    test("says the local build is gone when it was removed after publishing") {
        val repository = workspace.freshDirectory()

        val failure = shouldThrow<GradleException> {
            check(repository).execute(dependencies(unresolved("com.example", "core")))
        }

        failure.message.orEmpty() shouldContain "no longer installed"
        failure.message.orEmpty() shouldNotContain "exclusiveContent"
    }
})
