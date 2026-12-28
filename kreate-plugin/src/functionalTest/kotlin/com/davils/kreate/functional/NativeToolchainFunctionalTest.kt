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
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.collections.shouldNotBeEmpty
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

private const val AUDIT_TASK: String = "kreateNativeToolchainAudit"

private const val DISTRIBUTION_PREFIX: String = "kotlin-native-prebuilt"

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

private const val USER_HOME_MARKER: String = "USER_HOME="

private const val PRINT_USER_HOME: String = """
    tasks.register("printUserHome") {
        val userHome = gradle.gradleUserHomeDir.absolutePath
        doLast { println("USER_HOME=" + userHome) }
    }
"""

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
""".trimIndent() + "\n" + PRINT_USER_HOME.trimIndent()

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
""".trimIndent() + "\n" + PRINT_USER_HOME.trimIndent()

private fun kotestTargetsBuild(nativeTargets: String, sharedSourceSets: String = ""): String = """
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
                    jvm = true
                    native = setOf($nativeTargets)
                }

                $sharedSourceSets
            }
        }

        project {
            tests {
                enabled = true
                failOnNoDiscoveredTests = true

                kotest {
                    enabled = true
                }

                suites {
                    named("unitTest") {
                        nonJvmTargets = true
                    }
                    named("integrationTest") {
                        enabled = false
                    }
                }
            }
        }
    }
""".trimIndent()

private const val LINUX_X64: String = "com.davils.kreate.platform.NativeTarget.LINUX_X64"

private const val EVERY_NATIVE_TARGET: String =
    "$LINUX_X64, com.davils.kreate.platform.NativeTarget.MACOS_ARM64, com.davils.kreate.platform.NativeTarget.MINGW_X64"

private const val MINGW_X64: String = "com.davils.kreate.platform.NativeTarget.MINGW_X64"

private const val COMPILING_FOREIGN_TESTS: String = """
                failOnNoDiscoveredTests = true
                compileNativeTestsOfOtherHosts = true
"""

private const val POSIX_AND_SHADOW: String = """
sharedSourceSets {
    posix = true
}

systemInterops {
    register("shadow") {
        headers.add("shadow.h")
    }
}
"""

private const val POSIX_AND_JVM_AND_NATIVE: String = """
sharedSourceSets {
    posix = true
    jvmAndNative = true
}
"""

private const val SUITE_LIBRARY: String = "com.example:suite-library:1.0.0"

private const val SHARING_SUITE: String = "nonJvmTargets = true"

private const val SHARING_SUITE_WITH_LIBRARY: String = """
                        nonJvmTargets = true
                        dependencies {
                            implementation("$SUITE_LIBRARY")
                        }
"""

private const val PRINT_NATIVE_TESTS: String = """
tasks.register("printNativeTests") {
    val tests = listOf("linuxX64Test", "macosArm64Test", "mingwX64Test").map(kotlin.sourceSets::getByName)
    val sources = tests.flatMap { test ->
        val directories = test.kotlin.srcDirs.map { directory -> directory.relativeTo(projectDir) }
        directories.map { directory -> "SOURCE " + test.name + "=" + directory.invariantSeparatorsPath }
    }
    val libraries = tests.flatMap { test ->
        val declared = configurations.getByName(test.implementationConfigurationName).dependencies
        val notations = declared.map { library -> library.group + ":" + library.name + ":" + library.version }
        notations.map { notation -> "LIBRARY " + test.name + "=" + notation }
    }
    doLast { (sources + libraries).forEach(::println) }
}
"""

private const val UNUSED_SOURCE_SET: String = """
kotlin {
    sourceSets.create("forgottenTest")
}
"""

private const val UNUSED_SOURCE_SETS_WARNING: String = "Unused Kotlin Source Sets"

private const val SHADOW: String = """
package com.example

import com.example.interop.shadow.getspnam
import kotlinx.cinterop.ExperimentalForeignApi

@OptIn(ExperimentalForeignApi::class)
fun hasNoShadowEntry(user: String): Boolean = getspnam(user) == null
"""

private const val SHADOW_SPEC: String = """
package com.example

import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe

class ShadowTest : FunSpec({
    test("finds no shadow entry of an unknown user through the bound getspnam") {
        hasNoShadowEntry("kreate-no-such-user") shouldBe true
    }
})
"""

private const val KOTEST_PROCESSOR: String = "io.kotest:kotest-framework-symbol-processor:"

private val NATIVE_TEST_PROCESSING: List<String> = listOf("kspLinuxX64Test", "kspMacosArm64Test", "kspMingwX64Test")

private const val SAMPLE_SPEC: String = """
package com.example

import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe

class SampleTest : FunSpec({
    test("counts the characters") {
        Sample().length("kreate") shouldBe 6
    }

    test("counts nothing in empty text") {
        Sample().length("") shouldBe 0
    }
})
"""

private const val SHARING_JVM_AND_NATIVE: String = """
sharedSourceSets {
    jvmAndNative = true
}
"""

private const val HOST: String = """
package com.example

class Host {
    fun length(value: String): Int = Sample().length(value)
}
"""

private const val NATIVE_HOST: String = """
package com.example

fun nativeLength(): Int = Host().length("native")
"""

private val JVM_AND_NATIVE_BUILD: String = """
    @file:OptIn(org.jetbrains.kotlin.gradle.ExperimentalWasmDsl::class)

    plugins {
        id("org.jetbrains.kotlin.multiplatform")
        id("com.davils.kreate")
    }

    group = "com.example"

    kotlin {
        wasmJs { nodejs() }
    }

    kreate {
        ${KreateBuildFixture.platformBlock}

        platform {
            multiplatform {
                targets {
                    jvm = true
                    native = setOf($LINUX_X64)
                }

                $SHARING_JVM_AND_NATIVE
            }
        }

        project {
            name = "Sample"
            description = "Fixture"

            apiValidation {
                enabled = true
                klib = true
            }

            dependencyLocking {
                enabled = true
                strict = true
                lockAllConfigurations = true
            }
        }
    }
""".trimIndent()

private const val EMPTY_SPEC_FILE: String = """
package com.example

fun noSpecHere(): Int = Sample().length("kreate")
"""

private val MARKUP: Regex = Regex("<[^>]*>")

private val WHITESPACE: Regex = Regex("\\s+")

private fun KreateBuildFixture.reportSummaryOf(task: String): String {
    val html = file("build/reports/tests/$task/index.html").readText()
    val text = html.replace(MARKUP, " ")
    return text.replace(WHITESPACE, " ")
}

private fun includeOf(projectPath: String): String {
    if (projectPath.isEmpty()) return ""
    return "include(\":$projectPath\")"
}

private fun directoryOf(projectPath: String): String {
    if (projectPath.isEmpty()) return ""
    return "$projectPath/"
}

class NativeToolchainFunctionalTest : FunSpec({
    val workspace = kreateWorkspace()

    fun newBuild(repositories: String, build: String, projectPath: String = ""): KreateBuildFixture {
        val fixture = KreateBuildFixture.createIn(workspace)
        fixture.write("settings.gradle.kts", settingsWith(repositories) + "\n" + includeOf(projectPath))
        val prefix = directoryOf(projectPath)
        fixture.write("${prefix}build.gradle.kts", build)
        fixture.write("${prefix}src/commonMain/kotlin/com/example/Sample.kt", SAMPLE)
        fixture.write("${prefix}src/commonTest/kotlin/com/example/SampleCheck.kt", SAMPLE_CHECK)
        return fixture
    }

    fun verifiedBuild(build: String, projectPath: String = ""): KreateBuildFixture =
        newBuild("kreateSettings.nativeToolchainRepository(this)", build, projectPath)

    fun kotestBuild(
        spec: String,
        nativeTargets: String = LINUX_X64,
        sharedSourceSets: String = "",
        specSourceSet: String = "commonUnitTest"
    ): KreateBuildFixture {
        val fixture = KreateBuildFixture.createIn(workspace)
        fixture.write("settings.gradle.kts", settingsWith("kreateSettings.nativeToolchainRepository(this)"))
        fixture.write("build.gradle.kts", kotestTargetsBuild(nativeTargets, sharedSourceSets))
        fixture.writeKotlin("commonMain", "com/example/Sample.kt", SAMPLE)
        fixture.writeKotlin(specSourceSet, "com/example/SampleTest.kt", spec)
        return fixture
    }

    fun jvmAndNativeBuild(): KreateBuildFixture {
        val fixture = KreateBuildFixture.createIn(workspace)
        fixture.write("settings.gradle.kts", settingsWith("kreateSettings.nativeToolchainRepository(this)"))
        fixture.write("build.gradle.kts", JVM_AND_NATIVE_BUILD)
        fixture.writeKotlin("commonMain", "com/example/Sample.kt", SAMPLE)
        fixture.writeKotlin("jvmAndNativeMain", "com/example/Host.kt", HOST)
        fixture.writeKotlin("nativeMain", "com/example/NativeHost.kt", NATIVE_HOST)
        return fixture
    }

    fun posixBuild(): KreateBuildFixture {
        val fixture = KreateBuildFixture.createIn(workspace)
        fixture.write("settings.gradle.kts", settingsWith("kreateSettings.nativeToolchainRepository(this)"))
        fixture.write("build.gradle.kts", kotestTargetsBuild("$LINUX_X64, $MINGW_X64", POSIX_AND_SHADOW))
        fixture.writeKotlin("commonMain", "com/example/Sample.kt", SAMPLE)
        fixture.writeKotlin("nativeMain", "com/example/NativeSample.kt", SAMPLE_CHECK)
        fixture.writeKotlin("posixMain", "com/example/Shadow.kt", SHADOW)
        fixture.writeKotlin("posixUnitTest", "com/example/ShadowTest.kt", SHADOW_SPEC)
        return fixture
    }

    fun everyNativeTargetBuild(extra: String): KreateBuildFixture {
        val fixture = KreateBuildFixture.createIn(workspace)
        fixture.write("settings.gradle.kts", settingsWith("kreateSettings.nativeToolchainRepository(this)"))
        val build = kotestTargetsBuild(EVERY_NATIVE_TARGET, POSIX_AND_JVM_AND_NATIVE)
        val withLibrary = build.replace(SHARING_SUITE, SHARING_SUITE_WITH_LIBRARY)
        fixture.write("build.gradle.kts", withLibrary + "\n" + extra)
        return fixture
    }

    fun KreateBuildFixture.kreateDataDirectory(task: String): File {
        val output = build(task).output
        val line = output.lines().first { candidate -> candidate.startsWith(USER_HOME_MARKER) }
        return File(line.removePrefix(USER_HOME_MARKER), "kreate/konan")
    }

    fun downloadCacheOf(dataDirectory: File): List<String> {
        val cache = File(dataDirectory, "dependencies/cache")
        val entries = cache.listFiles().orEmpty()
        val names = entries.map(File::getName)
        return names.filterNot { name -> name == CACHE_LOCK }
    }

    fun distributionsIn(dataDirectory: File): List<String> {
        val entries = dataDirectory.listFiles().orEmpty()
        val names = entries.map(File::getName)
        return names.filter { name -> name.startsWith(DISTRIBUTION_PREFIX) }
    }

    fun BuildResult.shouldHaveFetchedNothingItself(dataDirectory: File, taskPrefix: String = ":") {
        output shouldNotContain COMPILER_DOWNLOAD
        task("$taskPrefix$GUARD_TASK")?.outcome shouldBe TaskOutcome.SUCCESS
        task("$taskPrefix$AUDIT_TASK")?.outcome shouldBe TaskOutcome.SUCCESS
        downloadCacheOf(dataDirectory).shouldBeEmpty()
        distributionsIn(dataDirectory).shouldNotBeEmpty()
    }

    context("a native project without the toolchain repository") {
        test("configures and lists tasks without the toolchain repository") {
            val fixture = newBuild(repositories = "", build = KREATE_TARGETS_BUILD)

            val output = fixture.build("tasks", "--all").output

            output shouldContain INSTALL_TASK
            output shouldContain GUARD_TASK
        }

        test("fails the install without the toolchain repository and names the helper") {
            val fixture = newBuild(repositories = "", build = KREATE_TARGETS_BUILD)

            val result = fixture.buildAndFail(INSTALL_TASK)

            result.output shouldContain "kreateSettings.nativeToolchainRepository(this)"
        }
    }

    context("a native project with the toolchain repository") {
        test("compiles linuxX64 and mingwX64 in the Kreate data directory with nothing downloaded by the compiler")
            .config(
                enabledOrReasonIf = requiresNativeToolchain,
                tags = setOf(Slow),
                timeout = TOOLCHAIN_DOWNLOAD_TIMEOUT
            ) {
                val fixture = verifiedBuild(KREATE_TARGETS_BUILD)
                val dataDirectory = fixture.kreateDataDirectory("printUserHome")

                val result = fixture.build("linkDebugTestLinuxX64", "linkDebugTestMingwX64")

                result.task(":linkDebugTestLinuxX64")?.outcome shouldBe TaskOutcome.SUCCESS
                result.task(":linkDebugTestMingwX64")?.outcome shouldBe TaskOutcome.SUCCESS
                result.shouldHaveFetchedNothingItself(dataDirectory)
            }

        test("verifies a subproject whose targets come from kotlin { }")
            .config(
                enabledOrReasonIf = requiresNativeToolchain,
                tags = setOf(Slow),
                timeout = TOOLCHAIN_DOWNLOAD_TIMEOUT
            ) {
                val fixture = verifiedBuild(KOTLIN_TARGETS_BUILD, projectPath = "lib")
                val dataDirectory = fixture.kreateDataDirectory(":lib:printUserHome")

                val result = fixture.build(":lib:linkDebugTestLinuxX64")

                result.task(":lib:linkDebugTestLinuxX64")?.outcome shouldBe TaskOutcome.SUCCESS
                result.shouldHaveFetchedNothingItself(dataDirectory, taskPrefix = ":lib:")
            }

        test("installs into the konan.data.dir the build sets and reuses the configuration cache")
            .config(
                enabledOrReasonIf = requiresNativeToolchain,
                tags = setOf(Slow),
                timeout = TOOLCHAIN_DOWNLOAD_TIMEOUT
            ) {
                val fixture = verifiedBuild(KREATE_TARGETS_BUILD)
                val dataDirectory = workspace.resolve("own-konan")
                val dataArgument = "-Pkonan.data.dir=${dataDirectory.absolutePath}"
                fixture.build("compileKotlinLinuxX64", dataArgument)

                val result = fixture.build("compileKotlinLinuxX64", dataArgument)

                result.output shouldContain "Configuration cache entry reused"
                result.shouldHaveFetchedNothingItself(dataDirectory)
            }
    }

    context("a suite shared with a native target") {
        test("runs the Kotest specs of the shared source set on linuxX64")
            .config(
                enabledOrReasonIf = requiresLinuxNativeTests,
                tags = setOf(Slow),
                timeout = TOOLCHAIN_DOWNLOAD_TIMEOUT
            ) {
                val fixture = kotestBuild(SAMPLE_SPEC)

                val result = fixture.build("linuxX64Test")

                result.task(":kspTestKotlinLinuxX64")?.outcome shouldBe TaskOutcome.SUCCESS
                result.task(":linuxX64Test")?.outcome shouldBe TaskOutcome.SUCCESS
                fixture.reportSummaryOf("linuxX64Test") shouldContain "linuxX64Test.com.example.SampleTest 2 0 0"
            }

        test("fails a linuxX64 run that executes no test although the target has test sources")
            .config(
                enabledOrReasonIf = requiresLinuxNativeTests,
                tags = setOf(Slow),
                timeout = TOOLCHAIN_DOWNLOAD_TIMEOUT
            ) {
                val fixture = kotestBuild(EMPTY_SPEC_FILE)

                val result = fixture.buildAndFail("linuxX64Test")

                result.output shouldContain "ran no test"
            }

        test("skips compiling, linking and running the mingwX64 tests on Linux")
            .config(
                enabledOrReasonIf = requiresLinuxNativeTests,
                tags = setOf(Slow),
                timeout = TOOLCHAIN_DOWNLOAD_TIMEOUT
            ) {
                val fixture = kotestBuild(SAMPLE_SPEC, nativeTargets = "$LINUX_X64, $MINGW_X64")

                val result = fixture.build("linuxX64Test", "mingwX64Test")

                result.task(":linuxX64Test")?.outcome shouldBe TaskOutcome.SUCCESS
                result.task(":kspTestKotlinMingwX64")?.outcome shouldBe TaskOutcome.SKIPPED
                result.task(":compileTestKotlinMingwX64")?.outcome shouldBe TaskOutcome.SKIPPED
                result.task(":linkDebugTestMingwX64")?.outcome shouldBe TaskOutcome.SKIPPED
                result.task(":mingwX64Test")?.outcome shouldBe TaskOutcome.SKIPPED
            }

        test("compiles the mingwX64 tests on Linux when asked, but neither links nor runs them")
            .config(
                enabledOrReasonIf = requiresLinuxNativeTests,
                tags = setOf(Slow),
                timeout = TOOLCHAIN_DOWNLOAD_TIMEOUT
            ) {
                val fixture = kotestBuild(SAMPLE_SPEC, nativeTargets = "$LINUX_X64, $MINGW_X64")
                val build = fixture.file("build.gradle.kts").readText()
                val compiling = build.replace("failOnNoDiscoveredTests = true", COMPILING_FOREIGN_TESTS)
                fixture.write("build.gradle.kts", compiling)

                val result = fixture.build("mingwX64Test")

                result.task(":compileTestKotlinMingwX64")?.outcome shouldBe TaskOutcome.SUCCESS
                result.task(":linkDebugTestMingwX64")?.outcome shouldBe TaskOutcome.SKIPPED
                result.task(":mingwX64Test")?.outcome shouldBe TaskOutcome.SKIPPED
            }

        test("declares the Kotest processor for the tests of every native target, whatever the host") {
            val fixture = kotestBuild(SAMPLE_SPEC, EVERY_NATIVE_TARGET)

            NATIVE_TEST_PROCESSING.forEach { configuration ->
                val result = fixture.build("dependencies", "--configuration", configuration)

                result.output shouldContain KOTEST_PROCESSOR
            }
        }
    }

    context("the source set shared by the JVM and native targets") {
        test("runs the Kotest specs of jvmAndNativeUnitTest on linuxX64 and on the JVM")
            .config(
                enabledOrReasonIf = requiresLinuxNativeTests,
                tags = setOf(Slow),
                timeout = TOOLCHAIN_DOWNLOAD_TIMEOUT
            ) {
                val fixture = kotestBuild(
                    SAMPLE_SPEC,
                    sharedSourceSets = SHARING_JVM_AND_NATIVE,
                    specSourceSet = "jvmAndNativeUnitTest"
                )

                val result = fixture.build("linuxX64Test", "jvmUnitTest")

                result.task(":linuxX64Test")?.outcome shouldBe TaskOutcome.SUCCESS
                result.task(":jvmUnitTest")?.outcome shouldBe TaskOutcome.SUCCESS
                fixture.reportSummaryOf("linuxX64Test") shouldContain "linuxX64Test.com.example.SampleTest 2 0 0"
            }

        test("compiles jvmAndNativeMain as shared metadata and into the native target")
            .config(
                enabledOrReasonIf = requiresNativeToolchain,
                tags = setOf(Slow),
                timeout = TOOLCHAIN_DOWNLOAD_TIMEOUT
            ) {
                val fixture = jvmAndNativeBuild()
                fixture.build("kreateResolveAndLockAll", "--write-locks")

                val result = fixture.build("compileJvmAndNativeMainKotlinMetadata", "compileKotlinLinuxX64")

                result.task(":compileJvmAndNativeMainKotlinMetadata")?.outcome shouldBe TaskOutcome.SUCCESS
                result.task(":compileKotlinLinuxX64")?.outcome shouldBe TaskOutcome.SUCCESS
            }

        test("locks the configurations of the shared source set")
            .config(
                enabledOrReasonIf = requiresNativeToolchain,
                tags = setOf(Slow),
                timeout = TOOLCHAIN_DOWNLOAD_TIMEOUT
            ) {
                val fixture = jvmAndNativeBuild()

                val result = fixture.build("kreateResolveAndLockAll", "--write-locks")

                result.output shouldContain "jvmAndNativeMain"
                fixture.file("gradle.lockfile").readText() shouldContain "jvmAndNativeMain"
            }

        test("records a declaration of jvmAndNativeMain in the klib dump for the native targets only")
            .config(
                enabledOrReasonIf = requiresNativeToolchain,
                tags = setOf(Slow),
                timeout = TOOLCHAIN_DOWNLOAD_TIMEOUT
            ) {
                val fixture = jvmAndNativeBuild()
                fixture.build("kreateResolveAndLockAll", "--write-locks")

                fixture.build("kreateApiDump")

                val klibDump = fixture.file("api/sample.klib.api").readText()
                klibDump shouldContain "// Targets: [linuxX64]\nfinal class com.example/Host"
                klibDump shouldContain "final class com.example/Sample"
                fixture.file("api/sample.api").readText() shouldContain "public final class com/example/Host {"
            }
    }

    context("the source set shared by the Linux and Apple targets, with a system interop") {
        test("calls a function bound from shadow.h in posixMain and runs its test on linuxX64")
            .config(
                enabledOrReasonIf = requiresLinuxNativeTests,
                tags = setOf(Slow),
                timeout = TOOLCHAIN_DOWNLOAD_TIMEOUT
            ) {
                val fixture = posixBuild()

                val result = fixture.build("compileNativeMainKotlinMetadata", "linuxX64Test")

                result.task(":kreateSystemInteropShadow")?.outcome shouldBe TaskOutcome.SUCCESS
                result.task(":cinteropShadowLinuxX64")?.outcome shouldBe TaskOutcome.SUCCESS
                result.task(":compileNativeMainKotlinMetadata")?.outcome shouldBe TaskOutcome.SUCCESS
                result.task(":linuxX64Test")?.outcome shouldBe TaskOutcome.SUCCESS
                result.task(":cinteropShadowMingwX64") shouldBe null
                fixture.reportSummaryOf("linuxX64Test") shouldContain "linuxX64Test.com.example.ShadowTest 1 0 0"
            }

        test("configures a sharing suite without a source set that belongs to no compilation") {
            val fixture = everyNativeTargetBuild(extra = "")

            val result = fixture.build("help")

            result.output shouldNotContain UNUSED_SOURCE_SETS_WARNING
        }

        test("still reports a source set the project itself leaves unused") {
            val fixture = everyNativeTargetBuild(UNUSED_SOURCE_SET)

            val result = fixture.build("help")

            result.output shouldContain UNUSED_SOURCE_SETS_WARNING
            result.output shouldContain "The Kotlin source set forgottenTest was configured"
        }

        test("hands posixUnitTest with the suite's dependencies to Linux and Apple once, and never to mingwX64") {
            val fixture = everyNativeTargetBuild(PRINT_NATIVE_TESTS)

            val lines = fixture.build("printNativeTests").output.lines()

            val posix = lines.filter { line -> line.endsWith("=src/posixUnitTest/kotlin") }
            posix shouldBe listOf(
                "SOURCE linuxX64Test=src/posixUnitTest/kotlin",
                "SOURCE macosArm64Test=src/posixUnitTest/kotlin"
            )
            lines shouldContain "LIBRARY linuxX64Test=$SUITE_LIBRARY"
            lines shouldContain "LIBRARY macosArm64Test=$SUITE_LIBRARY"
        }

        test("names the property that commonizes an interop bound for several targets") {
            val fixture = KreateBuildFixture.createIn(workspace)
            fixture.write("settings.gradle.kts", settingsWith("kreateSettings.nativeToolchainRepository(this)"))
            val targets = "$LINUX_X64, com.davils.kreate.platform.NativeTarget.MACOS_ARM64"
            fixture.write("build.gradle.kts", kotestTargetsBuild(targets, POSIX_AND_SHADOW))

            val result = fixture.buildAndFail("help")

            result.output shouldContain "kotlin.mpp.enableCInteropCommonization=true"
        }
    }
})
