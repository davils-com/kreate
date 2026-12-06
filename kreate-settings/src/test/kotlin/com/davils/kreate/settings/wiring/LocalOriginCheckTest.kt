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
import com.davils.kreate.settings.local.providerOf
import io.kotest.assertions.throwables.shouldNotThrowAny
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.engine.spec.tempdir
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import org.gradle.api.Action
import org.gradle.api.GradleException
import org.gradle.api.artifacts.ArtifactCollection
import org.gradle.api.artifacts.ArtifactView
import org.gradle.api.artifacts.ModuleVersionIdentifier
import org.gradle.api.artifacts.ResolvableDependencies
import org.gradle.api.artifacts.component.BuildIdentifier
import org.gradle.api.artifacts.component.ComponentArtifactIdentifier
import org.gradle.api.artifacts.component.ComponentIdentifier
import org.gradle.api.artifacts.component.ModuleComponentIdentifier
import org.gradle.api.artifacts.component.ProjectComponentIdentifier
import org.gradle.api.artifacts.result.ResolutionResult
import org.gradle.api.artifacts.result.ResolvedArtifactResult
import org.gradle.api.artifacts.result.ResolvedComponentResult
import org.gradle.api.specs.Spec
import java.io.File

private const val LOCAL: String = "1.1.0-local-SNAPSHOT"

class LocalOriginCheckTest : FunSpec({

    val workspace = tempdir()

    fun module(version: String): ModuleComponentIdentifier {
        val identifier = mockk<ModuleComponentIdentifier>()
        every { identifier.group } returns "com.davils"
        every { identifier.module } returns "victim"
        every { identifier.version } returns version
        every { identifier.displayName } returns "com.davils:victim:$version"
        return identifier
    }

    fun componentOf(identifier: ComponentIdentifier): ResolvedComponentResult {
        val component = mockk<ResolvedComponentResult>()
        every { component.id } returns identifier
        val moduleVersion = (identifier as? ModuleComponentIdentifier)?.let { module ->
            val version = mockk<ModuleVersionIdentifier>()
            every { version.version } returns module.version
            every { version.toString() } returns module.displayName
            version
        }
        every { component.moduleVersion } returns moduleVersion
        return component
    }

    fun artifactOf(identifier: ComponentIdentifier, file: File): ResolvedArtifactResult {
        val artifactIdentifier = mockk<ComponentArtifactIdentifier>()
        every { artifactIdentifier.componentIdentifier } returns identifier
        val artifact = mockk<ResolvedArtifactResult>()
        every { artifact.id } returns artifactIdentifier
        every { artifact.file } returns file
        return artifact
    }

    fun dependencies(
        components: List<ComponentIdentifier>,
        artifacts: Map<ComponentIdentifier, List<File>> = emptyMap()
    ): ResolvableDependencies {
        val build = mockk<BuildIdentifier>()
        every { build.buildPath } returns ":"
        val rootIdentifier = mockk<ProjectComponentIdentifier>()
        every { rootIdentifier.build } returns build
        val root = componentOf(rootIdentifier)
        val result = mockk<ResolutionResult>()
        every { result.rootComponent } returns providerOf(root)
        every { result.allComponents } returns components.map(::componentOf).toSet() + root

        val collection = mockk<ArtifactCollection>()
        val resolved = artifacts.flatMap { (identifier, files) -> files.map { file -> artifactOf(identifier, file) } }
        every { collection.artifacts } returns resolved.toSet()
        val view = mockk<ArtifactView>()
        every { view.artifacts } returns collection

        val dependencies = mockk<ResolvableDependencies>()
        every { dependencies.resolutionResult } returns result
        every { dependencies.path } returns ":classpath"
        every { dependencies.artifactView(any()) } returns view
        return dependencies
    }

    fun check(repository: File, ciVariable: String? = null): LocalOriginCheck =
        LocalOriginCheck({ ciVariable }) { repository }

    fun installed(repository: File, version: String = LOCAL): File {
        val directory = File(repository, "com/davils/victim/$version")
        directory.mkdirs()
        return File(directory, "victim-$version.jar")
    }

    test("leaves a resolution without local versions alone") {
        val released = module("1.0.0")
        val project = mockk<ProjectComponentIdentifier>()
        val dependencies = dependencies(listOf(released, project))

        check(workspace.freshDirectory("m2")).afterResolve(dependencies)

        verify(exactly = 0) { dependencies.artifactView(any()) }
    }

    test("passes a local version the local repository served") {
        val repository = workspace.freshDirectory("m2")
        val local = module(LOCAL)

        shouldNotThrowAny {
            check(repository).afterResolve(dependencies(listOf(local), mapOf(local to listOf(installed(repository)))))
        }
    }

    test("refuses a local version another repository served, before anything loads it") {
        val repository = workspace.freshDirectory("m2")
        installed(repository)
        val local = module(LOCAL)
        val cached = installed(workspace.freshDirectory("cache"))

        val failure = shouldThrow<GradleException> {
            check(repository).afterResolve(dependencies(listOf(local), mapOf(local to listOf(cached))))
        }

        failure.message.orEmpty() shouldContain "the local repository did not serve"
        failure.message.orEmpty() shouldContain "com.davils:victim:$LOCAL"
        failure.message.orEmpty() shouldContain ":classpath"
    }

    test("refuses a file that only names a path inside the local repository") {
        val repository = workspace.freshDirectory("m2")
        val cache = workspace.freshDirectory("cache")
        installed(cache)
        val disguised = File(repository, "../${cache.name}/com/davils/victim/$LOCAL/victim-$LOCAL.jar")
        val local = module(LOCAL)

        shouldThrow<GradleException> {
            check(repository).afterResolve(dependencies(listOf(local), mapOf(local to listOf(disguised))))
        }
    }

    test("refuses a timestamped local version another repository served") {
        val repository = workspace.freshDirectory("m2")
        val local = module("1.1.0-local-20261206.123456-1")
        val cached = installed(workspace.freshDirectory("cache"), "1.1.0-local-20261206.123456-1")

        val failure = shouldThrow<GradleException> {
            check(repository).afterResolve(dependencies(listOf(local), mapOf(local to listOf(cached))))
        }

        failure.message.orEmpty() shouldContain "com.davils:victim:1.1.0-local-20261206.123456-1"
    }

    test("passes a local version without artifacts that the local repository holds") {
        val repository = workspace.freshDirectory("m2")
        installed(repository)

        shouldNotThrowAny { check(repository).afterResolve(dependencies(listOf(module(LOCAL)))) }
    }

    test("refuses a local version without artifacts that the local repository does not hold") {
        shouldThrow<GradleException> {
            check(workspace.freshDirectory("m2")).afterResolve(dependencies(listOf(module(LOCAL))))
        }
    }

    test("asks leniently for the artifacts of the local versions only") {
        val local = module(LOCAL)
        val released = module("1.0.0")
        val dependencies = dependencies(listOf(local, released))
        val action = slot<Action<in ArtifactView.ViewConfiguration>>()
        every { dependencies.artifactView(capture(action)) } returns mockk(relaxed = true)
        val configuration = mockk<ArtifactView.ViewConfiguration>(relaxed = true)
        val filter = slot<Spec<in ComponentIdentifier>>()
        every { configuration.componentFilter(capture(filter)) } returns configuration

        shouldThrow<GradleException> { check(workspace.freshDirectory("m2")).afterResolve(dependencies) }
        action.captured.execute(configuration)

        filter.captured.isSatisfiedBy(local) shouldBe true
        filter.captured.isSatisfiedBy(released) shouldBe false
        verify { configuration.lenient(true) }
    }

    test("refuses every local version in CI, wherever it came from") {
        val repository = workspace.freshDirectory("m2")
        val local = module(LOCAL)

        val failure = shouldThrow<GradleException> {
            check(repository, "GITHUB_ACTIONS").afterResolve(
                dependencies(listOf(local), mapOf(local to listOf(installed(repository))))
            )
        }

        failure.message.orEmpty() shouldContain "refuses to resolve a local build in CI"
    }

    test("ignores the start of a resolution") {
        shouldNotThrowAny { check(workspace.freshDirectory("m2")).beforeResolve(mockk()) }
    }
})
