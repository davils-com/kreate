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

package com.davils.kreate.testing.wiring

import com.davils.kreate.KreateExtension
import com.davils.kreate.KreatePlugin
import com.davils.kreate.freshDirectory
import com.davils.kreate.host.HostPlatform
import com.davils.kreate.host.OperatingSystem
import com.davils.kreate.testing.TestsExtension
import io.kotest.core.spec.style.FunSpec
import io.kotest.datatest.withData
import io.kotest.engine.spec.tempdir
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContainExactlyInAnyOrder
import io.kotest.matchers.shouldBe
import org.gradle.api.Project
import org.gradle.api.internal.project.ProjectInternal
import org.gradle.testfixtures.ProjectBuilder
import org.jetbrains.kotlin.gradle.dsl.KotlinMultiplatformExtension
import org.jetbrains.kotlin.konan.target.Family

private const val LINUX_LINK: String = "linkDebugTestLinuxX64"

private const val MINGW_LINK: String = "linkDebugTestMingwX64"

private val LINK_TASKS: List<String> = listOf(LINUX_LINK, MINGW_LINK)

private fun skippedOnCurrentHost(): List<String> {
    val host = HostPlatform.current()
    val operatingSystem = host.requireOperatingSystem("the expected skipped links")
    return when (operatingSystem) {
        OperatingSystem.LINUX -> listOf(MINGW_LINK)
        OperatingSystem.WINDOWS -> listOf(LINUX_LINK)
        OperatingSystem.MACOS -> LINK_TASKS
    }
}

class NativeTestsOfOtherHostsTest : FunSpec({
    val workspace = tempdir()

    fun multiplatformProject(): Project {
        val builder = ProjectBuilder.builder()
        builder.withProjectDir(workspace.freshDirectory("project"))
        val project = builder.build()
        project.pluginManager.apply("org.jetbrains.kotlin.multiplatform")
        val kotlin = project.extensions.getByType(KotlinMultiplatformExtension::class.java)
        kotlin.linuxX64()
        kotlin.mingwX64()
        return project
    }

    fun evaluated(configure: (TestsExtension) -> Unit): Project {
        val project = multiplatformProject()
        project.extensions.getByType(KotlinMultiplatformExtension::class.java).jvm()
        project.pluginManager.apply(KreatePlugin::class.java)
        val kreate = project.extensions.getByType(KreateExtension::class.java)
        val tests = kreate.project.tests
        tests.enabled.set(true)
        configure(tests)
        (project as ProjectInternal).evaluate()
        return project
    }

    fun disabledLinkTasks(project: Project): List<String> {
        val tasks = LINK_TASKS.map { name -> project.tasks.getByName(name) }
        return tasks.filterNot { task -> task.enabled }.map { task -> task.name }
    }

    context("which native families a host cannot run") {
        withData(
            FamilyRunCase(Family.MINGW, OperatingSystem.LINUX, cannotRun = true),
            FamilyRunCase(Family.MINGW, OperatingSystem.MACOS, cannotRun = true),
            FamilyRunCase(Family.MINGW, OperatingSystem.WINDOWS, cannotRun = false),
            FamilyRunCase(Family.LINUX, OperatingSystem.WINDOWS, cannotRun = true),
            FamilyRunCase(Family.LINUX, OperatingSystem.MACOS, cannotRun = true),
            FamilyRunCase(Family.LINUX, OperatingSystem.LINUX, cannotRun = false),
            FamilyRunCase(Family.OSX, OperatingSystem.LINUX, cannotRun = false),
            FamilyRunCase(Family.IOS, OperatingSystem.WINDOWS, cannotRun = false)
        ) { case ->
            case.family.cannotRunOn(case.host) shouldBe case.cannotRun
        }
    }

    context("skipping the native tests of other hosts") {
        withData(
            HostSkipCase("Linux", listOf(MINGW_LINK)),
            HostSkipCase("Windows 11", listOf(LINUX_LINK)),
            HostSkipCase("Mac OS X", LINK_TASKS)
        ) { case ->
            val project = multiplatformProject()
            val kotlin = project.extensions.getByType(KotlinMultiplatformExtension::class.java)

            kotlin.skipNativeTestsOfOtherHosts(HostPlatform(case.osName, "amd64"))

            disabledLinkTasks(project) shouldContainExactlyInAnyOrder case.skipped
        }

        test("skips nothing when the host's operating system is unknown") {
            val project = multiplatformProject()
            val kotlin = project.extensions.getByType(KotlinMultiplatformExtension::class.java)

            kotlin.skipNativeTestsOfOtherHosts(HostPlatform("Plan 9", "amd64"))

            disabledLinkTasks(project).shouldBeEmpty()
        }
    }

    context("the testing feature") {
        test("skips linking the native tests the current host cannot run by default") {
            val project = evaluated { }

            disabledLinkTasks(project) shouldContainExactlyInAnyOrder skippedOnCurrentHost()
        }

        test("links every native test binary when asked to") {
            val project = evaluated { tests -> tests.skipNativeTestsOfOtherHosts.set(false) }

            disabledLinkTasks(project).shouldBeEmpty()
        }
    }
})
