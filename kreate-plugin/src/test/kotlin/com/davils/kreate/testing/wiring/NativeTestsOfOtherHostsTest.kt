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

private const val LINUX_TEST_COMPILE: String = "compileTestKotlinLinuxX64"

private const val MINGW_TEST_COMPILE: String = "compileTestKotlinMingwX64"

private const val MINGW_MAIN_COMPILE: String = "compileKotlinMingwX64"

private const val MINGW_TEST_SYMBOLS: String = "kspTestKotlinMingwX64"

private const val MINGW_MAIN_SYMBOLS: String = "kspKotlinMingwX64"

private const val PROBE_INTEROP: String = "probe"

private val LINK_TASKS: List<String> = listOf(LINUX_LINK, MINGW_LINK)

private val TEST_COMPILE_TASKS: List<String> = listOf(LINUX_TEST_COMPILE, MINGW_TEST_COMPILE)

private fun skippedOnCurrentHost(): List<String> {
    val host = HostPlatform.current()
    val operatingSystem = host.requireOperatingSystem("the expected skipped links")
    return when (operatingSystem) {
        OperatingSystem.LINUX -> listOf(MINGW_LINK)
        OperatingSystem.WINDOWS -> listOf(LINUX_LINK)
        OperatingSystem.MACOS -> LINK_TASKS
    }
}

private fun Project.kotlin(): KotlinMultiplatformExtension =
    extensions.getByType(KotlinMultiplatformExtension::class.java)

private fun Project.disabledAmong(names: List<String>): List<String> {
    val found = names.map { name -> tasks.getByName(name) }
    return found.filterNot { task -> task.enabled }.map { task -> task.name }
}

private fun Project.isEnabled(name: String): Boolean = tasks.getByName(name).enabled

private fun Project.testInteropTaskName(): String {
    val mingw = kotlin().mingwX64()
    val test = mingw.compilations.getByName("test")
    return test.cinterops.getByName(PROBE_INTEROP).interopProcessingTaskName
}

class NativeTestsOfOtherHostsTest : FunSpec({
    val workspace = tempdir()

    fun multiplatformProject(): Project {
        val builder = ProjectBuilder.builder()
        builder.withProjectDir(workspace.freshDirectory("project"))
        val project = builder.build()
        project.pluginManager.apply("org.jetbrains.kotlin.multiplatform")
        val kotlin = project.kotlin()
        kotlin.linuxX64()
        val mingw = kotlin.mingwX64()
        mingw.compilations.getByName("test").cinterops.create(PROBE_INTEROP)
        return project
    }

    fun skipped(osName: String, compilesTests: Boolean = false): Project {
        val project = multiplatformProject()
        project.tasks.register(MINGW_TEST_SYMBOLS)
        project.tasks.register(MINGW_MAIN_SYMBOLS)
        project.kotlin().skipNativeTestsOfOtherHosts(HostPlatform(osName, "amd64"), compilesTests)
        return project
    }

    fun evaluated(configure: (TestsExtension) -> Unit): Project {
        val project = multiplatformProject()
        project.kotlin().jvm()
        project.pluginManager.apply(KreatePlugin::class.java)
        val kreate = project.extensions.getByType(KreateExtension::class.java)
        val tests = kreate.project.tests
        tests.enabled.set(true)
        configure(tests)
        (project as ProjectInternal).evaluate()
        return project
    }

    context("which native families a host cannot run") {
        withData(
            FamilyRunCase(Family.MINGW, OperatingSystem.LINUX, cannotRun = true),
            FamilyRunCase(Family.MINGW, OperatingSystem.MACOS, cannotRun = true),
            FamilyRunCase(Family.MINGW, OperatingSystem.WINDOWS, cannotRun = false),
            FamilyRunCase(Family.LINUX, OperatingSystem.WINDOWS, cannotRun = true),
            FamilyRunCase(Family.LINUX, OperatingSystem.MACOS, cannotRun = true),
            FamilyRunCase(Family.LINUX, OperatingSystem.LINUX, cannotRun = false),
            FamilyRunCase(Family.OSX, OperatingSystem.LINUX, cannotRun = true),
            FamilyRunCase(Family.OSX, OperatingSystem.WINDOWS, cannotRun = true),
            FamilyRunCase(Family.OSX, OperatingSystem.MACOS, cannotRun = false),
            FamilyRunCase(Family.IOS, OperatingSystem.WINDOWS, cannotRun = false)
        ) { case ->
            case.family.cannotRunOn(case.host) shouldBe case.cannotRun
        }
    }

    context("the KSP task of a compilation") {
        withData(
            "compileTestKotlinMingwX64" to "kspTestKotlinMingwX64",
            "compileUnitTestKotlinLinuxX64" to "kspUnitTestKotlinLinuxX64",
            "compileKotlinMacosArm64" to "kspKotlinMacosArm64"
        ) { (compileTask, symbolTask) ->
            symbolProcessingTaskNameOf(compileTask) shouldBe symbolTask
        }
    }

    context("skipping the native tests of other hosts") {
        withData(
            HostSkipCase("Linux", listOf(MINGW_LINK)),
            HostSkipCase("Windows 11", listOf(LINUX_LINK)),
            HostSkipCase("Mac OS X", LINK_TASKS)
        ) { case ->
            val project = skipped(case.osName)

            project.disabledAmong(LINK_TASKS) shouldContainExactlyInAnyOrder case.skipped
        }

        withData(
            HostSkipCase("Linux", listOf(MINGW_TEST_COMPILE)),
            HostSkipCase("Windows 11", listOf(LINUX_TEST_COMPILE)),
            HostSkipCase("Mac OS X", TEST_COMPILE_TASKS)
        ) { case ->
            val project = skipped(case.osName)

            project.disabledAmong(TEST_COMPILE_TASKS) shouldContainExactlyInAnyOrder case.skipped
        }

        test("skips the KSP and cinterop tasks of the foreign test compilation") {
            val project = skipped("Linux")

            project.isEnabled(MINGW_TEST_SYMBOLS) shouldBe false
            project.isEnabled(project.testInteropTaskName()) shouldBe false
        }

        test("keeps the main compilation of a foreign target and its KSP task") {
            val project = skipped("Linux")

            project.isEnabled(MINGW_MAIN_COMPILE) shouldBe true
            project.isEnabled(MINGW_MAIN_SYMBOLS) shouldBe true
        }

        test("compiles the foreign tests without linking them when asked to") {
            val project = skipped("Linux", compilesTests = true)

            project.disabledAmong(TEST_COMPILE_TASKS).shouldBeEmpty()
            project.isEnabled(MINGW_TEST_SYMBOLS) shouldBe true
            project.disabledAmong(LINK_TASKS) shouldContainExactlyInAnyOrder listOf(MINGW_LINK)
        }

        test("skips nothing when the host's operating system is unknown") {
            val project = skipped("Plan 9")

            project.disabledAmong(LINK_TASKS + TEST_COMPILE_TASKS).shouldBeEmpty()
        }
    }

    context("the testing feature") {
        test("skips building the native tests the current host cannot run by default") {
            val project = evaluated { }

            project.disabledAmong(LINK_TASKS) shouldContainExactlyInAnyOrder skippedOnCurrentHost()
            project.disabledAmong(TEST_COMPILE_TASKS).size shouldBe skippedOnCurrentHost().size
        }

        test("compiles the foreign native tests when asked to") {
            val project = evaluated { tests -> tests.compileNativeTestsOfOtherHosts.set(true) }

            project.disabledAmong(TEST_COMPILE_TASKS).shouldBeEmpty()
            project.disabledAmong(LINK_TASKS) shouldContainExactlyInAnyOrder skippedOnCurrentHost()
        }

        test("builds every native test binary when asked to") {
            val project = evaluated { tests -> tests.skipNativeTestsOfOtherHosts.set(false) }

            project.disabledAmong(LINK_TASKS + TEST_COMPILE_TASKS).shouldBeEmpty()
        }
    }
})
