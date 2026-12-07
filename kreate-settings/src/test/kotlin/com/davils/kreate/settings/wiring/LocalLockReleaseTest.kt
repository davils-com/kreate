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

import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.gradle.api.artifacts.Configuration
import org.gradle.api.artifacts.Dependency
import org.gradle.api.artifacts.DependencyConstraint
import org.gradle.api.artifacts.DependencyConstraintSet
import org.gradle.api.artifacts.DependencySet
import org.gradle.api.artifacts.ModuleIdentifier
import org.gradle.api.artifacts.ProjectDependency

private const val USED: String = "com.example:used"

private const val LOCK_FILE: String = """
# This is a Gradle generated file for dependency locking.
com.example:used:1.1.0=locked
com.example:unused:1.1.0=compileClasspath, runtimeClasspath
broken=locked
empty=
"""

class LocalLockReleaseTest : FunSpec({

    fun dependency(group: String, name: String): Dependency {
        val dependency = mockk<Dependency>()
        every { dependency.group } returns group
        every { dependency.name } returns name
        return dependency
    }

    fun constraint(module: String): DependencyConstraint {
        val identifier = mockk<ModuleIdentifier>()
        every { identifier.toString() } returns module
        val constraint = mockk<DependencyConstraint>()
        every { constraint.module } returns identifier
        return constraint
    }

    fun configuration(
        dependencies: List<Dependency> = emptyList(),
        constraints: List<DependencyConstraint> = emptyList(),
        name: String = "compileClasspath"
    ): Configuration {
        val declared = mockk<DependencySet>()
        every { declared.iterator() } answers { dependencies.toMutableList().iterator() }
        every { declared.size } returns dependencies.size
        val constrained = mockk<DependencyConstraintSet>()
        every { constrained.iterator() } answers { constraints.toMutableList().iterator() }
        every { constrained.size } returns constraints.size
        val configuration = mockk<Configuration>(relaxed = true)
        every { configuration.name } returns name
        every { configuration.allDependencies } returns declared
        every { configuration.allDependencyConstraints } returns constrained
        return configuration
    }

    fun release(configuration: Configuration, lockFile: String? = null) {
        LocalLockRelease(configuration, setOf(USED), { lockFile }).execute(mockk())
    }

    context("a configuration that resolves a local build") {

        test("is unlocked when it declares the module") {
            val configuration = configuration(dependencies = listOf(dependency("com.example", "used")))

            release(configuration)

            verify { configuration.resolutionStrategy.deactivateDependencyLocking() }
        }

        test("is unlocked when it constrains the module") {
            val configuration = configuration(constraints = listOf(constraint(USED)))

            release(configuration)

            verify { configuration.resolutionStrategy.deactivateDependencyLocking() }
        }

        test("is unlocked when its lock state lists the module") {
            val configuration = configuration(name = "locked")

            release(configuration, LOCK_FILE)

            verify { configuration.resolutionStrategy.deactivateDependencyLocking() }
        }
    }

    context("a configuration that never touches a local build") {

        test("stays locked") {
            val configuration = configuration(dependencies = listOf(dependency("com.example", "unused")))

            release(configuration, LOCK_FILE)

            verify(exactly = 0) { configuration.resolutionStrategy.deactivateDependencyLocking() }
        }

        test("stays locked when only a project of the build carries the module's name") {
            val project = mockk<ProjectDependency>()
            every { project.group } returns "com.example"
            every { project.name } returns "used"
            val configuration = configuration(dependencies = listOf(project))

            release(configuration)

            verify(exactly = 0) { configuration.resolutionStrategy.deactivateDependencyLocking() }
        }

        test("stays locked without a lock file") {
            val configuration = configuration()

            release(configuration)

            verify(exactly = 0) { configuration.resolutionStrategy.deactivateDependencyLocking() }
        }
    }

    context("the lock file") {

        test("lists the modules locked for a configuration") {
            lockedModulesOf(LOCK_FILE, "runtimeClasspath") shouldBe setOf("com.example:unused")
        }

        test("skips comments, blank lines and entries without coordinates") {
            lockedModulesOf(LOCK_FILE, "locked") shouldBe setOf(USED)
        }

        test("lists nothing without a lock file") {
            lockedModulesOf(null, "locked") shouldBe emptySet()
        }
    }
})
