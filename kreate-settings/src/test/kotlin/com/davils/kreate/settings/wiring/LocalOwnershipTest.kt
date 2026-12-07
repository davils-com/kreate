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
import io.kotest.core.spec.style.FunSpec
import io.kotest.engine.spec.tempdir
import io.kotest.matchers.shouldBe
import io.mockk.every
import io.mockk.mockk
import org.gradle.api.Project
import org.gradle.api.initialization.IncludedBuild
import org.gradle.api.initialization.ProjectDescriptor
import org.gradle.api.initialization.Settings
import java.io.File

private const val LOCAL: String = "1.1.0-local-SNAPSHOT"

class LocalOwnershipTest : FunSpec({

    fun library(name: String, repository: File, vararg modules: String): LocalLibrary = LocalLibrary(
        library = name,
        group = "com.example",
        repository = repository,
        version = LOCAL,
        publishedAt = null,
        kreateVersion = "5.7.2",
        modules = modules.map { module -> LocalModule("com.example", module) }
    )

    fun descriptor(name: String, vararg children: ProjectDescriptor): ProjectDescriptor {
        val descriptor = mockk<ProjectDescriptor>()
        every { descriptor.name } returns name
        every { descriptor.children } returns children.toSet()
        return descriptor
    }

    fun settings(root: ProjectDescriptor): Settings {
        val settings = mockk<Settings>()
        every { settings.rootProject } returns root
        return settings
    }

    fun substitutionsOf(workspace: LocalWorkspace): Map<String, String> = workspace.substitutions

    context("the ownership of a build") {

        test("maps every recorded module to the canonical root of the build that published it") {
            val own = tempdir()
            val workspace = LocalWorkspace(listOf(library("shelf", File(own, "."), "shelf-core", "shelf-testing")))

            val ownership = settings(descriptor("app")).localOwnershipOf(workspace)

            ownership.origins shouldBe hashMapOf(
                "com.example:shelf-core" to own.canonicalPath,
                "com.example:shelf-testing" to own.canonicalPath
            )
        }

        test("owns every module of a library one of whose modules is named like a project of the build") {
            val shelf = library("shelf", tempdir(), "shelf-core", "shelf-core-jvm", "shelf-testing")
            val other = library("other", tempdir(), "other-core")
            val root = descriptor("copy", descriptor("shelf-core"), descriptor("nested", descriptor("deeper")))

            val ownership = settings(root).localOwnershipOf(LocalWorkspace(listOf(shelf, other)))

            ownership.named shouldBe hashSetOf(
                "com.example:shelf-core",
                "com.example:shelf-core-jvm",
                "com.example:shelf-testing"
            )
        }

        test("owns every module of a library named like the root project of the build") {
            val shelf = library("shelf", tempdir(), "shelf-core")

            val ownership = settings(descriptor("shelf")).localOwnershipOf(LocalWorkspace(listOf(shelf)))

            ownership.named shouldBe hashSetOf("com.example:shelf-core")
        }
    }

    context("the foreign substitutions") {

        val other = tempdir()
        val shelf = tempdir()
        val workspace = LocalWorkspace(
            listOf(library("shelf", shelf, "shelf-core"), library("other", other, "other-core", "named"))
        )
        val ownership = settings(descriptor("app", descriptor("named"))).localOwnershipOf(workspace)

        test("leave out every library published from one of the given build roots") {
            val foreign = ownership.foreignOf(substitutionsOf(workspace), setOf(shelf.canonicalPath))

            foreign shouldBe hashMapOf()
        }

        test("keep a library published by another repository") {
            val roots = setOf(tempdir().canonicalPath)
            val shelfOnly = LocalWorkspace(listOf(library("shelf", shelf, "shelf-core")))
            val ownershipOfShelf = settings(descriptor("app")).localOwnershipOf(shelfOnly)

            val foreign = ownershipOfShelf.foreignOf(substitutionsOf(shelfOnly), roots)

            foreign shouldBe hashMapOf("com.example:shelf-core" to LOCAL)
        }

        test("leave out a library named like a project of the build, wherever it was published") {
            val foreign = ownership.foreignOf(substitutionsOf(workspace), emptySet())

            foreign shouldBe hashMapOf("com.example:shelf-core" to LOCAL)
        }

        test("leave out a module whose origin is unknown") {
            val unknown = LocalOwnership(HashMap(), HashSet())

            unknown.foreignOf(mapOf("com.example:lost" to LOCAL), emptySet()) shouldBe hashMapOf()
        }
    }

    context("the build roots") {

        test("hold the canonical root of the build and of every included build") {
            val root = tempdir()
            val included = tempdir()
            val build = mockk<IncludedBuild>()
            every { build.projectDir } returns File(included, ".")
            val project = mockk<Project>()
            every { project.rootDir } returns File(root, ".")
            every { project.gradle.includedBuilds } returns listOf(build)

            buildRootsOf(project) shouldBe setOf(root.canonicalPath, included.canonicalPath)
        }
    }
})
