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

import com.davils.kreate.settings.local.LocalLibrary
import com.davils.kreate.settings.local.LocalModule
import com.davils.kreate.settings.local.LocalWorkspace
import com.davils.kreate.settings.local.freshDirectory
import io.kotest.assertions.throwables.shouldNotThrowAny
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.engine.spec.tempdir
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import kotlinx.coroutines.runInterruptible
import org.gradle.api.Action
import org.gradle.api.GradleException
import org.gradle.api.artifacts.ArtifactView
import org.gradle.api.artifacts.ResolvableDependencies
import org.gradle.api.artifacts.component.ComponentIdentifier
import org.gradle.api.artifacts.component.ModuleComponentIdentifier
import org.gradle.api.artifacts.component.ProjectComponentIdentifier
import org.gradle.api.internal.artifacts.DefaultModuleIdentifier
import org.gradle.api.internal.artifacts.repositories.resolver.MavenUniqueSnapshotComponentIdentifier
import org.gradle.api.specs.Spec
import java.io.File
import java.nio.file.Files

private const val LOCAL: String = "1.1.0-local-SNAPSHOT"

private const val TIMESTAMPED: String = "1.1.0-local-20261206.123456-1"

private const val DAVILS: String = "com.davils"

class LocalOriginCheckTest : FunSpec({

    val workspace = tempdir()

    fun module(version: String, group: String = DAVILS): ModuleComponentIdentifier = moduleOf(group, "victim", version)

    fun dependencies(
        components: List<ComponentIdentifier>,
        artifacts: Map<ComponentIdentifier, List<File>> = emptyMap(),
        failed: Boolean = false
    ): ResolvableDependencies = resolvedDependencies(components, artifacts, failed)

    fun recorded(version: String = LOCAL, module: String = "victim"): LocalWorkspace = LocalWorkspace(
        listOf(
            LocalLibrary(
                library = "victim",
                group = DAVILS,
                repository = File("/workspace/victim"),
                version = version,
                publishedAt = null,
                kreateVersion = "5.7.0",
                modules = listOf(LocalModule(DAVILS, module))
            )
        )
    )

    fun check(
        repository: File,
        ciVariable: String? = null,
        state: LocalWorkspace = recorded(),
        selected: List<ComponentIdentifier> = emptyList()
    ): LocalOriginCheck = LocalOriginCheck({ ciVariable }, { repository }, { state }, { selected })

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

    test("passes a local version the local repository served and Kreate recorded") {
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

        failure.message.orEmpty() shouldContain "did not install into the local repository"
        failure.message.orEmpty() shouldContain "com.davils:victim:$LOCAL"
        failure.message.orEmpty() shouldContain ":classpath"
    }

    test("passes a copy Gradle cached under another name when its content is in the local repository") {
        val repository = workspace.freshDirectory("m2")
        installed(repository).writeText("metadata variant")
        val local = module(LOCAL)
        val cached = File(workspace.freshDirectory("cache"), "victim-metadata-$LOCAL.jar")
        cached.writeText("metadata variant")

        shouldNotThrowAny {
            check(repository).afterResolve(dependencies(listOf(local), mapOf(local to listOf(cached))))
        }
    }

    test("refuses a cached copy whose content appears nowhere in the local repository") {
        val repository = workspace.freshDirectory("m2")
        installed(repository).writeText("metadata variant")
        val local = module(LOCAL)
        val cached = File(workspace.freshDirectory("cache"), "victim-metadata-$LOCAL.jar")
        cached.writeText("metadata VARIANT")

        shouldThrow<GradleException> {
            check(repository).afterResolve(dependencies(listOf(local), mapOf(local to listOf(cached))))
        }
    }

    test("refuses a cached copy of a module Kreate did not record, whatever its content") {
        val repository = workspace.freshDirectory("m2")
        installed(repository).writeText("metadata variant")
        val local = module(LOCAL)
        val cached = File(workspace.freshDirectory("cache"), "victim-metadata-$LOCAL.jar")
        cached.writeText("metadata variant")

        shouldThrow<GradleException> {
            check(repository, state = recorded(module = "other"))
                .afterResolve(dependencies(listOf(local), mapOf(local to listOf(cached))))
        }
    }

    test("refuses a local version in the local repository that Kreate did not record") {
        val repository = workspace.freshDirectory("m2")
        val local = module(LOCAL)
        val served = dependencies(listOf(local), mapOf(local to listOf(installed(repository))))

        shouldThrow<GradleException> { check(repository, state = LocalWorkspace.EMPTY).afterResolve(served) }
        val older = recorded(version = "1.0.0-local-SNAPSHOT")
        shouldThrow<GradleException> { check(repository, state = older).afterResolve(served) }
        shouldThrow<GradleException> { check(repository, state = recorded(module = "other")).afterResolve(served) }
    }

    test("finds a local version behind a symbolic link to the local repository") {
        val target = workspace.freshDirectory("m2-target")
        val link = File(workspace.freshDirectory("links"), "m2")
        runInterruptible { Files.createSymbolicLink(link.toPath(), target.toPath()) }
        val local = module(LOCAL)
        val served = dependencies(listOf(local), mapOf(local to listOf(installed(target).canonicalFile)))

        shouldNotThrowAny { check(link).afterResolve(served) }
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

    test("refuses a timestamped local version, even from the local repository") {
        val repository = workspace.freshDirectory("m2")
        val local = module(TIMESTAMPED)
        val served = installed(repository, TIMESTAMPED)

        val failure = shouldThrow<GradleException> {
            check(repository, state = recorded(TIMESTAMPED)).afterResolve(
                dependencies(listOf(local), mapOf(local to listOf(served)))
            )
        }

        failure.message.orEmpty() shouldContain "com.davils:victim:$TIMESTAMPED"
    }

    test("refuses a local version Gradle resolved to a timestamped snapshot, even from the local repository") {
        val repository = workspace.freshDirectory("m2")
        val module = DefaultModuleIdentifier.newId(DAVILS, "victim")
        val unique = MavenUniqueSnapshotComponentIdentifier(module, LOCAL, "20261206.123456-1")
        val served = installed(repository)

        val failure = shouldThrow<GradleException> {
            check(repository).afterResolve(dependencies(listOf(unique), mapOf(unique to listOf(served))))
        }

        failure.message.orEmpty() shouldContain "com.davils:victim:$LOCAL:20261206.123456-1"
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

    test("leaves local versions outside com.davils to dependency verification") {
        val local = module(LOCAL, group = "org.example")
        val nested = module(LOCAL, group = "com.davilsx")
        val cached = installed(workspace.freshDirectory("cache"))
        val dependencies = dependencies(listOf(local, nested), mapOf(local to listOf(cached)))

        shouldNotThrowAny { check(workspace.freshDirectory("m2"), "CI").afterResolve(dependencies) }
        verify(exactly = 0) { dependencies.artifactView(any()) }
    }

    test("checks the files a failed resolution still hands out") {
        val repository = workspace.freshDirectory("m2")
        val hidden = module(LOCAL)
        val cached = installed(workspace.freshDirectory("cache"))

        val failure = shouldThrow<GradleException> {
            check(repository).afterResolve(dependencies(emptyList(), mapOf(hidden to listOf(cached)), failed = true))
        }

        failure.message.orEmpty() shouldContain "com.davils:victim:$LOCAL"
    }

    test("refuses a local version a failed resolution selected but hides, whatever its views hand out") {
        val repository = workspace.freshDirectory("m2")
        val hidden = module(LOCAL)
        val released = module("1.0.0")
        val dependencies = dependencies(emptyList(), failed = true)

        val failure = shouldThrow<GradleException> {
            check(repository, selected = listOf(released, hidden, mockk<ProjectComponentIdentifier>()))
                .afterResolve(dependencies)
        }

        failure.message.orEmpty() shouldContain "com.davils:victim:$LOCAL"
        failure.message.orEmpty() shouldNotContain "com.davils:victim:1.0.0"
    }

    test("passes a local version a failed resolution selected that Kreate installed and recorded") {
        val repository = workspace.freshDirectory("m2")
        installed(repository)
        val dependencies = dependencies(emptyList(), failed = true)

        shouldNotThrowAny { check(repository, selected = listOf(module(LOCAL))).afterResolve(dependencies) }
    }

    test("refuses in CI a local version a failed resolution selected but hides") {
        val repository = workspace.freshDirectory("m2")
        installed(repository)
        val dependencies = dependencies(emptyList(), failed = true)

        val failure = shouldThrow<GradleException> {
            check(repository, "CI", selected = listOf(module(LOCAL))).afterResolve(dependencies)
        }

        failure.message.orEmpty() shouldContain "refuses to resolve a local build in CI"
    }

    test("reads the selected graph only of a resolution that failed") {
        val repository = workspace.freshDirectory("m2")
        val local = module(LOCAL)
        val dependencies = dependencies(listOf(local), mapOf(local to listOf(installed(repository))))
        val check = LocalOriginCheck({ null }, { repository }, { recorded() }, { error("read the selected graph") })

        shouldNotThrowAny { check.afterResolve(dependencies) }
    }

    test("passes a failed resolution that hands out no local version") {
        val dependencies = dependencies(emptyList(), failed = true)

        shouldNotThrowAny { check(workspace.freshDirectory("m2")).afterResolve(dependencies) }
        verify { dependencies.artifactView(any()) }
    }

    test("asks leniently for the artifacts of every local version of com.davils") {
        val local = module(LOCAL)
        val dependencies = dependencies(listOf(local))
        val action = slot<Action<in ArtifactView.ViewConfiguration>>()
        every { dependencies.artifactView(capture(action)) } returns mockk(relaxed = true)
        val configuration = mockk<ArtifactView.ViewConfiguration>(relaxed = true)
        val filter = slot<Spec<in ComponentIdentifier>>()
        every { configuration.componentFilter(capture(filter)) } returns configuration

        shouldThrow<GradleException> { check(workspace.freshDirectory("m2")).afterResolve(dependencies) }
        action.captured.execute(configuration)

        filter.captured.isSatisfiedBy(local) shouldBe true
        filter.captured.isSatisfiedBy(module(TIMESTAMPED)) shouldBe true
        filter.captured.isSatisfiedBy(module(LOCAL, group = "com.davils.e2e")) shouldBe true
        filter.captured.isSatisfiedBy(module("1.0.0")) shouldBe false
        filter.captured.isSatisfiedBy(module(LOCAL, group = "org.example")) shouldBe false
        filter.captured.isSatisfiedBy(mockk<ProjectComponentIdentifier>()) shouldBe false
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

    test("refuses in CI a local version only a failed resolution hands out") {
        val hidden = module(TIMESTAMPED)
        val cached = installed(workspace.freshDirectory("cache"), TIMESTAMPED)

        val failure = shouldThrow<GradleException> {
            check(workspace.freshDirectory("m2"), "GITLAB_CI").afterResolve(
                dependencies(emptyList(), mapOf(hidden to listOf(cached)), failed = true)
            )
        }

        failure.message.orEmpty() shouldContain "GITLAB_CI"
    }

    test("fails closed when it cannot reach the repositories of a resolution") {
        val dependencies = mockk<ResolvableDependencies>()
        every { dependencies.path } returns ":classpath"

        val failure = shouldThrow<GradleException> { check(workspace.freshDirectory("m2")).beforeResolve(dependencies) }

        failure.message.orEmpty() shouldContain "cannot reach the repositories"
    }
})
