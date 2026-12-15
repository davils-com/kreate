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
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.ints.shouldBeLessThan
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import org.gradle.testkit.runner.TaskOutcome
import java.util.jar.JarFile
import java.util.zip.ZipFile

private const val SETTINGS_WITH_TOOL_REPOSITORIES: String = """
dependencyResolutionManagement {
    repositoriesMode = RepositoriesMode.FAIL_ON_PROJECT_REPOS

    repositories {
        mavenCentral()

        ivy("https://nodejs.org/dist") {
            name = "Node.js"
            patternLayout {
                artifact("v[revision]/[artifact](-v[revision]-[classifier]).[ext]")
            }
            metadataSources {
                artifact()
            }
            content {
                includeModule("org.nodejs", "node")
            }
        }

        ivy("https://github.com/yarnpkg/yarn/releases/download") {
            name = "Yarn"
            patternLayout {
                artifact("v[revision]/[artifact](-v[revision]).[ext]")
            }
            metadataSources {
                artifact()
            }
            content {
                includeModule("com.yarnpkg", "yarn")
            }
        }
    }
}

rootProject.name = "sample"
"""

private const val SAMPLE: String = """
package com.example

class Sample {
    fun length(value: String): Int = value.length
}
"""

private const val LINUX_AND_MINGW: String =
    "com.davils.kreate.platform.NativeTarget.LINUX_X64, com.davils.kreate.platform.NativeTarget.MINGW_X64"

private const val PRINT_HIERARCHY: String = """
tasks.register("printHierarchy") {
    val edges = kotlin.sourceSets.map { sourceSet ->
        val parents = sourceSet.dependsOn.map { parent -> parent.name }.sorted()
        "DEPENDS " + sourceSet.name + "=" + parents
    }
    doLast { edges.sorted().forEach(::println) }
}

tasks.register("printTestSources") {
    val linux = kotlin.sourceSets.getByName("linuxX64Test").kotlin.srcDirs.map { it.invariantSeparatorsPath }
    val wasm = kotlin.sourceSets.getByName("wasmJsTest").kotlin.srcDirs.map { it.invariantSeparatorsPath }
    doLast {
        linux.forEach { directory -> println("LINUX_TEST_SOURCE " + directory) }
        wasm.forEach { directory -> println("WASM_TEST_SOURCE " + directory) }
    }
}
"""

private const val SHARED_HOST_SPEC: String = """
package com.example

import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe

class HostSpec : FunSpec({
    test("counts the characters on the JVM and native targets") {
        Host().length("kreate") shouldBe 6
    }
})
"""

private const val HOST: String = """
package com.example

class Host {
    fun length(value: String): Int = Sample().length(value)
}
"""

private val MARKUP: Regex = Regex("<[^>]*>")

private val WHITESPACE: Regex = Regex("\\s+")

private fun KreateBuildFixture.reportSummaryOf(task: String): String {
    val html = file("build/reports/tests/$task/index.html").readText()
    val text = html.replace(MARKUP, " ")
    return text.replace(WHITESPACE, " ")
}

private val PUBLISHED_JVM_VARIANTS: List<String> = listOf(
    " \"jvmApiElements-published\"",
    " \"jvmRuntimeElements-published\""
)

class MultiplatformTargetsFunctionalTest : FunSpec({
    val workspace = kreateWorkspace()

    fun newBuild(settings: String = SETTINGS_WITH_TOOL_REPOSITORIES): KreateBuildFixture {
        val fixture = KreateBuildFixture.createIn(workspace)
        fixture.write("settings.gradle.kts", settings)
        fixture.writeKotlin("commonMain", "com/example/Sample.kt", SAMPLE)
        return fixture
    }

    fun KreateBuildFixture.writeNativeTargetsBuild() {
        write(
            "build.gradle.kts",
            """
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
                                com.davils.kreate.platform.NativeTarget.MACOS_ARM64,
                                com.davils.kreate.platform.NativeTarget.MINGW_X64
                            )
                        }
                    }
                }
            }
            """.trimIndent()
        )
    }

    fun KreateBuildFixture.writeTargetsBuild(kreateBlock: String = "", extra: String = "") {
        write(
            "build.gradle.kts",
            """
            plugins {
                id("org.jetbrains.kotlin.multiplatform")
                id("com.davils.kreate")
            }

            group = "com.example"

            kreate {
                ${KreateBuildFixture.platformBlock}

                platform {
                    multiplatform {
                        toolsFromSettingsRepositories = true

                        targets {
                            jvm = true
                            js = setOf(com.davils.kreate.platform.WebEnvironment.NODE)
                            wasmJs = setOf(com.davils.kreate.platform.WebEnvironment.NODE)
                        }
                    }
                }

                $kreateBlock
            }

            $extra
            """.trimIndent()
        )
    }

    context("targets declared by Kreate") {
        test("declares the jvm, js and wasmJs targets the kreate block asks for") {
            val fixture = newBuild()
            fixture.writeTargetsBuild()

            val output = fixture.build("tasks", "--all").output

            output shouldContain "compileKotlinJvm"
            output shouldContain "jsNodeTest"
            output shouldContain "wasmJsNodeTest"
            output shouldNotContain "jsBrowserTest"
        }

        test("declares the native targets the kreate block asks for") {
            val fixture = newBuild()
            fixture.writeNativeTargetsBuild()

            val output = fixture.build("tasks", "--all").output

            output shouldContain "compileKotlinLinuxX64"
            output shouldContain "compileKotlinMacosArm64"
            output shouldContain "compileKotlinMingwX64"
        }

        test("compiles every target from the settings repositories alone") {
            val fixture = newBuild()
            fixture.writeTargetsBuild()

            val result = fixture.build("compileKotlinJs", "compileKotlinWasmJs")

            result.task(":compileKotlinJs")?.outcome shouldBe TaskOutcome.SUCCESS
            result.task(":compileKotlinWasmJs")?.outcome shouldBe TaskOutcome.SUCCESS
        }

        test("pins npm packages of the JavaScript and Wasm toolchain to the versions it names") {
            val fixture = newBuild()
            fixture.writeTargetsBuild(
                kreateBlock = """
                    platform {
                        multiplatform {
                            npmResolutions = mapOf("serialize-javascript" to "7.1.3")
                        }
                    }
                """.trimIndent()
            )

            fixture.build("rootPackageJson", "wasmRootPackageJson")

            fixture.file("build/js/package.json").readText() shouldContain "\"serialize-javascript\": \"7.1.3\""
            fixture.file("build/wasm/package.json").readText() shouldContain "\"serialize-javascript\": \"7.1.3\""
        }

        test("scans for secrets only after the Kotlin plugin stored its Yarn lock files") {
            val fixture = newBuild()
            fixture.writeTargetsBuild(
                extra = """
                    kreate {
                        trivy {
                            enabled = true
                        }
                    }
                """.trimIndent()
            )

            val output = fixture.build("kreateTrivySecretScan", "kotlinStoreYarnLock", "--dry-run").output

            output.indexOf(":kotlinStoreYarnLock") shouldBeLessThan output.indexOf(":kreateTrivySecretScan")
        }

        test("fails when a project with the Kotlin JVM plugin asks for native targets") {
            val fixture = newBuild()
            fixture.writeSettings()
            fixture.writeBuild(
                kreateBlock = """
                    ${KreateBuildFixture.platformBlock}

                    platform {
                        multiplatform {
                            targets {
                                native = setOf(com.davils.kreate.platform.NativeTarget.LINUX_X64)
                            }
                        }
                    }
                """.trimIndent()
            )

            val result = fixture.buildAndFail("help")

            result.output shouldContain "asks Kreate for multiplatform targets"
        }

        test("fails when a project with the Kotlin JVM plugin asks for targets") {
            val fixture = newBuild()
            fixture.writeSettings()
            fixture.writeBuild(
                kreateBlock = """
                    ${KreateBuildFixture.platformBlock}

                    platform {
                        multiplatform {
                            targets {
                                jvm = true
                            }
                        }
                    }
                """.trimIndent()
            )

            val result = fixture.buildAndFail("help")

            result.output shouldContain "asks Kreate for multiplatform targets"
        }
    }

    context("the source set shared by the JVM and native targets") {
        fun KreateBuildFixture.writeJvmAndNativeBuild(
            jvmAndNative: Boolean = true,
            native: String = "setOf($LINUX_AND_MINGW)",
            kreateBlock: String = "",
            extraPlugin: String = ""
        ) {
            write(
                "build.gradle.kts",
                """
                plugins {
                    id("org.jetbrains.kotlin.multiplatform")
                    id("com.davils.kreate")
                    $extraPlugin
                }

                group = "com.example"

                kreate {
                    ${KreateBuildFixture.platformBlock}

                    platform {
                        multiplatform {
                            toolsFromSettingsRepositories = true

                            targets {
                                jvm = true
                                wasmJs = setOf(com.davils.kreate.platform.WebEnvironment.NODE)
                                native = $native
                            }

                            sharedSourceSets {
                                jvmAndNative = $jvmAndNative
                            }
                        }
                    }

                    $kreateBlock
                }
                """.trimIndent() + "\n" + PRINT_HIERARCHY.trimIndent()
            )
        }

        val sharingSuite = """
            project {
                tests {
                    enabled = true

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
        """.trimIndent()

        test("puts jvmAndNativeMain between commonMain and the jvm and native source sets") {
            val fixture = newBuild()
            fixture.writeJvmAndNativeBuild()

            val output = fixture.build("printHierarchy").output

            output shouldContain "DEPENDS jvmAndNativeMain=[commonMain]"
            output shouldContain "DEPENDS jvmMain=[jvmAndNativeMain]"
            output shouldContain "DEPENDS nativeMain=[jvmAndNativeMain]"
            output shouldContain "DEPENDS jvmAndNativeTest=[commonTest]"
            output shouldContain "DEPENDS nativeTest=[jvmAndNativeTest]"
            output shouldContain "DEPENDS wasmJsMain=[webMain]"
            output shouldContain "DEPENDS webMain=[commonMain]"
            output shouldNotContain "KotlinDefaultHierarchyFallback"
        }

        test("keeps the native source sets of the default hierarchy") {
            val fixture = newBuild()
            fixture.writeJvmAndNativeBuild()

            val output = fixture.build("printHierarchy").output

            output shouldContain "DEPENDS linuxMain=[nativeMain]"
            output shouldContain "DEPENDS mingwMain=[nativeMain]"
            output shouldContain "DEPENDS linuxX64Main=[linuxMain]"
            output shouldContain "DEPENDS mingwX64Main=[mingwMain]"
        }

        test("adds no shared source set unless asked") {
            val fixture = newBuild()
            fixture.writeJvmAndNativeBuild(jvmAndNative = false)

            val output = fixture.build("printHierarchy").output

            output shouldContain "DEPENDS nativeMain=[commonMain]"
            output shouldNotContain "jvmAndNative"
        }

        test("adds no shared source set to a project without a native target") {
            val fixture = newBuild()
            fixture.writeJvmAndNativeBuild(native = "emptySet<com.davils.kreate.platform.NativeTarget>()")

            val output = fixture.build("printHierarchy").output

            output shouldContain "DEPENDS jvmMain=[commonMain]"
            output shouldNotContain "jvmAndNative"
        }

        test("compiles jvmAndNativeMain into the jvm target and keeps it from the Wasm target") {
            val fixture = newBuild()
            fixture.writeKotlin("jvmAndNativeMain", "com/example/Host.kt", HOST)
            fixture.writeKotlin(
                "jvmMain",
                "com/example/JvmHost.kt",
                "package com.example\n\nfun jvmLength(): Int = Host().length(\"jvm\")\n"
            )
            fixture.writeJvmAndNativeBuild()

            val result = fixture.build("compileKotlinJvm", "compileKotlinWasmJs")

            result.task(":compileKotlinJvm")?.outcome shouldBe TaskOutcome.SUCCESS
            result.task(":compileKotlinWasmJs")?.outcome shouldBe TaskOutcome.SUCCESS
            val classes = fixture.file("build/classes/kotlin/jvm/main/com/example")
            classes.resolve("Host.class").exists() shouldBe true
        }

        test("gives a suite a source set beside commonUnitTest that the jvm target runs") {
            val fixture = newBuild()
            fixture.writeKotlin("jvmAndNativeUnitTest", "com/example/HostSpec.kt", SHARED_HOST_SPEC)
            fixture.writeKotlin("jvmAndNativeMain", "com/example/Host.kt", HOST)
            fixture.writeJvmAndNativeBuild(kreateBlock = sharingSuite)

            val result = fixture.build("jvmUnitTest", "printHierarchy")

            result.output shouldContain "DEPENDS jvmAndNativeUnitTest=[commonUnitTest]"
            result.output shouldContain "DEPENDS jvmUnitTest=[jvmAndNativeUnitTest]"
            result.task(":jvmUnitTest")?.outcome shouldBe TaskOutcome.SUCCESS
            fixture.reportSummaryOf("jvmUnitTest") shouldContain "com.example.HostSpec 1 0 0"
        }

        test("covers jvmAndNativeMain with the specs of jvmAndNativeUnitTest") {
            val fixture = newBuild()
            fixture.writeKotlin("jvmAndNativeUnitTest", "com/example/HostSpec.kt", SHARED_HOST_SPEC)
            fixture.writeKotlin("jvmAndNativeMain", "com/example/Host.kt", HOST)
            fixture.writeJvmAndNativeBuild(
                kreateBlock = sharingSuite + "\n" + """
                    project {
                        coverage {
                            enabled = true
                        }
                    }
                """.trimIndent()
            )

            fixture.build("koverXmlReport")

            val report = fixture.file("build/reports/kover/report.xml").readText()
            report shouldContain Regex("<class name=\"com/example/Host\"[^>]*>")
            val hostClass = report.substringAfter("<class name=\"com/example/Host\"").substringBefore("</class>")
            hostClass shouldContain Regex("<counter type=\"LINE\" missed=\"0\" covered=\"[1-9]")
            hostClass shouldNotContain Regex("<counter type=\"LINE\" missed=\"[1-9]")
        }

        test("analyses jvmAndNativeMain with its own Detekt task") {
            val fixture = newBuild()
            fixture.writeKotlin("jvmAndNativeMain", "com/example/Host.kt", HOST)
            fixture.write("detekt.yaml", "")
            fixture.writeJvmAndNativeBuild(
                kreateBlock = """
                    project {
                        detekt {
                            enabled = true
                            allRules = false
                            buildUponDefaultConfig = true
                        }
                    }
                """.trimIndent(),
                extraPlugin = "id(\"dev.detekt\")"
            )

            val result = fixture.build("detektJvmAndNativeMainSourceSet")

            result.task(":detektJvmAndNativeMainSourceSet")?.outcome shouldBe TaskOutcome.SUCCESS
        }

        test("hands the suite's shared source set to the native tests but not to the Wasm tests") {
            val fixture = newBuild()
            fixture.writeJvmAndNativeBuild(kreateBlock = sharingSuite)

            val output = fixture.build("printTestSources").output

            output shouldContain Regex("LINUX_TEST_SOURCE .*/src/commonUnitTest/kotlin")
            output shouldContain Regex("LINUX_TEST_SOURCE .*/src/jvmAndNativeUnitTest/kotlin")
            output shouldContain Regex("WASM_TEST_SOURCE .*/src/commonUnitTest/kotlin")
            val wasmSources = output.lines().filter { line -> line.startsWith("WASM_TEST_SOURCE") }
            wasmSources.none { line -> line.contains("jvmAndNativeUnitTest") } shouldBe true
        }
    }

    context("the Java module of the jvm target") {
        test("names jvmJar as an automatic module when jvmMain has no descriptor") {
            val fixture = newBuild()
            fixture.writeTargetsBuild(
                kreateBlock = """
                    platform {
                        jvm {
                            moduleName = "com.example.sample"
                        }
                    }
                """.trimIndent()
            )

            fixture.build("jvmJar")

            val libs = fixture.file("build/libs")
            val jars = libs.listFiles().orEmpty()
            val jar = jars.single { it.name.contains("-jvm") }
            val attributes = JarFile(jar).use { archive -> archive.manifest.mainAttributes }
            attributes.getValue("Automatic-Module-Name") shouldBe "com.example.sample"
        }

        test("compiles module-info.java of jvmMain against the classes of the Kotlin compiler") {
            val fixture = newBuild()
            fixture.write(
                "src/jvmMain/java/module-info.java",
                """
                module com.example.sample {
                    requires kotlin.stdlib;
                    exports com.example;
                }
                """.trimIndent()
            )
            fixture.writeTargetsBuild(
                kreateBlock = """
                    platform {
                        jvm {
                            moduleName = "com.example.sample"
                        }
                    }
                """.trimIndent()
            )

            val result = fixture.build("jvmJar")

            result.task(":compileJvmMainJava")?.outcome shouldBe TaskOutcome.SUCCESS
            val libs = fixture.file("build/libs")
            val jars = libs.listFiles().orEmpty()
            val jar = jars.single { it.name.contains("-jvm") }
            val entries = ZipFile(jar).use { zip -> zip.entries().toList() }
            val names = entries.map { entry -> entry.name }
            names shouldContain "module-info.class"
        }
    }

    context("publishing a multiplatform project") {
        test("creates a publication per target although Kreate applies its plugins after evaluation") {
            val fixture = newBuild()
            fixture.writeTargetsBuild(
                kreateBlock = """
                    project {
                        publish {
                            enabled = true
                        }
                    }
                """.trimIndent()
            )

            val output = fixture.build("tasks", "--all").output

            output shouldContain "generatePomFileForKotlinMultiplatformPublication"
            output shouldContain "generatePomFileForJvmPublication"
            output shouldContain "generatePomFileForJsPublication"
            output shouldContain "generatePomFileForWasmJsPublication"
            output shouldNotContain "generatePomFileForMavenPublication"
        }

        test("declares the Java version of the classes on the published JVM variants") {
            val fixture = newBuild()
            fixture.writeTargetsBuild(
                kreateBlock = """
                    project {
                        publish {
                            enabled = true
                        }
                    }
                """.trimIndent()
            )

            fixture.build("generateMetadataFileForJvmPublication")

            val metadata = fixture.file("build/publications/jvm/module.json").readText()
            val variants = metadata.split("\"name\":").drop(1)
            val jvmVariants = variants.filter { variant -> PUBLISHED_JVM_VARIANTS.any(variant::startsWith) }
            jvmVariants.size shouldBe 2
            jvmVariants.forEach { variant -> variant shouldContain "\"org.gradle.jvm.version\": 25" }
        }
    }

    context("a suite shared with the JavaScript and Wasm targets") {
        fun KreateBuildFixture.writeSharedSuiteBuild(suites: String = "") {
            writeTargetsBuild(
                kreateBlock = """
                    platform {
                        allWarningsAsErrors = true

                        compiler {
                            extraWarnings = true
                        }
                    }

                    project {
                        tests {
                            enabled = true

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
                                $suites
                            }
                        }
                    }
                """.trimIndent()
            )
        }

        test("runs the Kotest specs of the shared source set on every target").config(tags = setOf(Slow)) {
            val fixture = newBuild()
            fixture.writeKotlin(
                "commonUnitTest",
                "com/example/SampleTest.kt",
                """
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
                """.trimIndent()
            )
            fixture.writeSharedSuiteBuild()

            val result = fixture.build("unitTest")

            result.task(":jvmUnitTest")?.outcome shouldBe TaskOutcome.SUCCESS
            result.task(":jsNodeTest")?.outcome shouldBe TaskOutcome.SUCCESS
            result.task(":wasmJsNodeTest")?.outcome shouldBe TaskOutcome.SUCCESS
            result.task(":kspTestKotlinJs")?.outcome shouldBe TaskOutcome.SUCCESS
            result.task(":kspTestKotlinWasmJs")?.outcome shouldBe TaskOutcome.SUCCESS
            fixture.reportSummaryOf("jsNodeTest") shouldContain "jsNodeTest.com.example.SampleTest 2 0 0"
            fixture.reportSummaryOf("wasmJsNodeTest") shouldContain "wasmJsNodeTest.com.example.SampleTest 2 0 0"
        }

        test("hands the Node.js arguments of the suite to the Wasm tests").config(tags = setOf(Slow)) {
            val fixture = newBuild()
            fixture.writeKotlin(
                "commonUnitTest",
                "com/example/SampleTest.kt",
                """
                package com.example

                import io.kotest.core.spec.style.FunSpec
                import io.kotest.matchers.shouldBe

                class SampleTest : FunSpec({
                    test("counts the characters") {
                        Sample().length("kreate") shouldBe 6
                    }
                })
                """.trimIndent()
            )
            fixture.writeSharedSuiteBuild(
                suites = """
                    named("unitTest") {
                        nodeJsArgs = listOf("--kreate-node-option-that-does-not-exist")
                    }
                """.trimIndent()
            )

            val result = fixture.buildAndFail("wasmJsNodeTest")

            result.task(":wasmJsNodeTest")?.outcome shouldBe TaskOutcome.FAILED
            result.output shouldContain "--kreate-node-option-that-does-not-exist"
        }

        test("refuses a second suite that shares its tests with the other targets") {
            val fixture = newBuild()
            fixture.writeSharedSuiteBuild(
                suites = """
                    register("contractTest") {
                        nonJvmTargets = true
                    }
                """.trimIndent()
            )

            val result = fixture.buildAndFail("help")

            result.output shouldContain "all set nonJvmTargets = true"
        }
    }
})
