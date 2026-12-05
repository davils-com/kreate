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

package com.davils.kreate.settings.local

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import io.mockk.every
import io.mockk.mockk
import org.gradle.api.GradleException
import org.gradle.api.artifacts.ModuleVersionIdentifier
import org.gradle.api.artifacts.ResolvableDependencies
import org.gradle.api.artifacts.component.BuildIdentifier
import org.gradle.api.artifacts.component.ModuleComponentIdentifier
import org.gradle.api.artifacts.component.ProjectComponentIdentifier
import org.gradle.api.artifacts.result.ResolutionResult
import org.gradle.api.artifacts.result.ResolvedComponentResult

class LocalVersionGuardTest : FunSpec({

    fun component(coordinates: String?): ResolvedComponentResult {
        val component = mockk<ResolvedComponentResult>()
        every { component.id } returns mockk<ModuleComponentIdentifier>()
        val identifier = coordinates?.let { value ->
            val (group, name, version) = value.split(":")
            val moduleVersion = mockk<ModuleVersionIdentifier>()
            every { moduleVersion.version } returns version
            every { moduleVersion.toString() } returns "$group:$name:$version"
            moduleVersion
        }
        every { component.moduleVersion } returns identifier
        return component
    }

    fun project(buildPath: String, coordinates: String?): ResolvedComponentResult {
        val build = mockk<BuildIdentifier>()
        every { build.buildPath } returns buildPath
        val identifier = mockk<ProjectComponentIdentifier>()
        every { identifier.build } returns build
        val component = component(coordinates)
        every { component.id } returns identifier
        return component
    }

    fun dependencies(vararg components: ResolvedComponentResult): ResolvableDependencies {
        val root = project(":", "com.davils:app:1.0.0-local-SNAPSHOT")
        val result = mockk<ResolutionResult>()
        every { result.rootComponent } returns providerOf(root)
        every { result.allComponents } returns components.toSet() + root
        val dependencies = mockk<ResolvableDependencies>()
        every { dependencies.resolutionResult } returns result
        every { dependencies.path } returns ":runtimeClasspath"
        return dependencies
    }

    test("accepts a resolution without local versions") {
        val released = component("com.davils:kore-core:3.0.0")
        val snapshot = component("com.davils:kaml:1.1.0-SNAPSHOT")

        LocalVersionGuard("CI").execute(dependencies(released, snapshot, component(null)))
    }

    test("refuses every local version it finds, naming the CI variable") {
        val failure = shouldThrow<GradleException> {
            LocalVersionGuard("GITHUB_ACTIONS").execute(
                dependencies(
                    component("com.davils:kore-core:3.1.0-local-SNAPSHOT"),
                    component("com.davils:kaml:1.1.0-local-SNAPSHOT"),
                    component("org.example:other:1.0.0")
                )
            )
        }

        val message = failure.message.orEmpty()
        message shouldContain "Kreate refuses to resolve a local build in CI."
        message shouldContain "Configuration: :runtimeClasspath"
        message shouldContain "Detected by:   GITHUB_ACTIONS"
        message shouldContain "Resolved:      com.davils:kaml:1.1.0-local-SNAPSHOT\n"
        message shouldContain "\n                   com.davils:kore-core:3.1.0-local-SNAPSHOT"
        message shouldContain "dependencyInsight"
    }

    test("leaves the projects of the build that resolves alone") {
        LocalVersionGuard("CI").execute(dependencies(project(":", "com.davils:api:1.0.0-local-SNAPSHOT")))
    }

    test("refuses a local version from another build") {
        val included = project(":library", "com.davils:library:1.0.0-local-SNAPSHOT")

        val failure = shouldThrow<GradleException> { LocalVersionGuard("CI").execute(dependencies(included)) }

        failure.message.orEmpty() shouldContain "com.davils:library:1.0.0-local-SNAPSHOT"
        failure.message.orEmpty() shouldNotContain "com.davils:app"
    }
})
