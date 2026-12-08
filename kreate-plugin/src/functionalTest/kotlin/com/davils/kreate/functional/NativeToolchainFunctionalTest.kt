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
package com.davils.kreate.functional

import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import org.gradle.testkit.runner.BuildResult
import org.gradle.testkit.runner.TaskOutcome
import java.io.File
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes

private const val INSTALL_TASK: String = "kreateNativeToolchainInstall"

private const val GUARD_TASK: String = "kreateNativeToolchainGuard"

private val TOOLCHAIN_DOWNLOAD_TIMEOUT: Duration = 60.minutes

private const val CACHE_LOCK: String = ".lock"

private const val COMPILER_DOWNLOAD: String = "Downloading dependency"

private const val SAMPLE: String = """
package com.example

class Sample {
    fun length(value: String): Int = value.length
}
"""

private const val SAMPLE_CHECK: String = """
package com.example

fun sampleLengthIsCounted(): Boolean = Sample().length("kreate") == 6
"""

private fun settingsWith(repositories: String): String =
    PLUGIN_REPOSITORIES + """
    plugins { id("com.davils.kreate.settings") }

    dependencyResolutionManagement {
        repositories {
            mavenCentral()
            $repositories
        }
    }

    rootProject.name = "sample"
    """.trimIndent()

private val KREATE_TARGETS_BUILD: String = """
    plugins {
        id("org.jetbrains.kotlin.multiplatform")
        id("com.davils.kreate")
    }

    group = "com.example"

    kreate {
        ${KreateBuildFixture.platformBlock}

        platform {
            multiplatform {
                targets {
                    native = setOf(
                        com.davils.kreate.platform.NativeTarget.LINUX_X64,
                        com.davils.kreate.platform.NativeTarget.MINGW_X64
                    )
                }
            }
        }
    }
""".trimIndent()

private val KOTLIN_TARGETS_BUILD: String = """
    plugins {
        id("org.jetbrains.kotlin.multiplatform")
        id("com.davils.kreate")
    }

    group = "com.example"

    kotlin {
        linuxX64()
    }

    kreate {
        ${KreateBuildFixture.platformBlock}
    }
""".trimIndent()

class NativeToolchainFunctionalTest : FunSpec({
    val workspace = kreateWorkspace()
    val konanDirectory = workspace.resolve("konan")
    val konanArgument = "-Pkonan.data.dir=${konanDirectory.absolutePath}"

    fun newBuild(repositories: String, build: String): KreateBuildFixture {
        val fixture = KreateBuildFixture.createIn(workspace)
        fixture.write("settings.gradle.kts", settingsWith(repositories))
        fixture.write("build.gradle.kts", build)
        fixture.writeKotlin("commonMain", "com/example/Sample.kt", SAMPLE)
        fixture.writeKotlin("commonTest", "com/example/SampleCheck.kt", SAMPLE_CHECK)
        return fixture
    }

    fun verifiedBuild(build: String): KreateBuildFixture =
        newBuild("kreateSettings.nativeToolchainRepository(this)", build)

    fun downloadCache(): List<String> {
        val cache = File(konanDirectory, "dependencies/cache")
        val entries = cache.listFiles().orEmpty()
        val names = entries.map(File::getName)
        return names.filterNot { name -> name == CACHE_LOCK }
    }

    fun BuildResult.shouldHaveFetchedNothingItself() {
        output shouldNotContain COMPILER_DOWNLOAD
        task(":$GUARD_TASK")?.outcome shouldBe TaskOutcome.SUCCESS
        downloadCache().shouldBeEmpty()
    }

    context("a native project without the toolchain repository") {
        test("configures and lists tasks without the toolchain repository") {
            val fixture = newBuild(repositories = "", build = KREATE_TARGETS_BUILD)

            val output = fixture.build("tasks", "--all", konanArgument).output

            output shouldContain INSTALL_TASK
            output shouldContain GUARD_TASK
        }

        test("fails the install without the toolchain repository and names the helper") {
            val fixture = newBuild(repositories = "", build = KREATE_TARGETS_BUILD)

            val result = fixture.buildAndFail(INSTALL_TASK, konanArgument)

            result.output shouldContain "kreateSettings.nativeToolchainRepository(this)"
        }
    }

    context("a native project with the toolchain repository") {
        test("compiles linuxX64 and mingwX64 with nothing downloaded by the compiler")
            .config(
                enabledOrReasonIf = requiresNativeToolchain,
                tags = setOf(Slow),
                timeout = TOOLCHAIN_DOWNLOAD_TIMEOUT
            ) {
                val fixture = verifiedBuild(KREATE_TARGETS_BUILD)

                val result = fixture.build("linkDebugTestLinuxX64", "linkDebugTestMingwX64", konanArgument)

                result.task(":linkDebugTestLinuxX64")?.outcome shouldBe TaskOutcome.SUCCESS
                result.task(":linkDebugTestMingwX64")?.outcome shouldBe TaskOutcome.SUCCESS
                result.shouldHaveFetchedNothingItself()
            }

        test("verifies a project whose targets come from kotlin { }")
            .config(
                enabledOrReasonIf = requiresNativeToolchain,
                tags = setOf(Slow),
                timeout = TOOLCHAIN_DOWNLOAD_TIMEOUT
            ) {
                val fixture = verifiedBuild(KOTLIN_TARGETS_BUILD)

                val result = fixture.build("linkDebugTestLinuxX64", konanArgument)

                result.task(":linkDebugTestLinuxX64")?.outcome shouldBe TaskOutcome.SUCCESS
                result.shouldHaveFetchedNothingItself()
            }

        test("reuses the configuration cache on the second run")
            .config(
                enabledOrReasonIf = requiresNativeToolchain,
                tags = setOf(Slow),
                timeout = TOOLCHAIN_DOWNLOAD_TIMEOUT
            ) {
                val fixture = verifiedBuild(KREATE_TARGETS_BUILD)
                fixture.build("compileKotlinLinuxX64", konanArgument)

                val result = fixture.build("compileKotlinLinuxX64", konanArgument)

                result.output shouldContain "Configuration cache entry reused"
                result.shouldHaveFetchedNothingItself()
            }
    }
})
