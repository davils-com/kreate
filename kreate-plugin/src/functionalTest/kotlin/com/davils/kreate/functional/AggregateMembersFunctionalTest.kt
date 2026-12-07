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
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import org.gradle.testkit.runner.TaskOutcome

private const val DEPENDENCY: String = "org.apache.commons:commons-lang3:3.14.0"

private val KREATE_BLOCK: String = """
    kreate {
        ${KreateBuildFixture.platformBlock}

        project {
            dependencyLocking {
                enabled = true
                strict = true
                lockAllConfigurations = true
            }
        }

        assurance {
            enabled = true
            runOnCheck = false
            workspace {
                enabled = WORKSPACE_ENABLED
                members = setOf(":", ":jvm", ":kmp")
            }
            aggregate {
                enabled = isRoot
                members = setOf(":", ":jvm", ":kmp")
            }
        }
    }
""".trimIndent()

private fun rootScript(): String = """
    import org.gradle.api.artifacts.result.ResolvedDependencyResult

    plugins {
        id("org.jetbrains.kotlin.jvm")
        id("com.davils.kreate")
    }

    val isRoot: Boolean = path == ":"

    group = "com.example"

    ${KREATE_BLOCK.replace("WORKSPACE_ENABLED", "true")}

    tasks.register("collectedVariants") {
        val collected = configurations.named("kreateAssuranceProjects")
        val root = collected.flatMap { configuration -> configuration.incoming.resolutionResult.rootComponent }
        doLast {
            root.get().dependencies.forEach { dependency ->
                val line = when (dependency) {
                    is ResolvedDependencyResult -> "SELECTED ${'$'}{dependency.resolvedVariant.displayName}"
                    else -> "UNRESOLVED ${'$'}{dependency.requested.displayName}"
                }
                println(line)
            }
        }
    }
""".trimIndent()

private fun jvmScript(jvmWorkspace: Boolean): String = """
    plugins {
        `java-library`
        id("org.jetbrains.kotlin.jvm")
        id("com.davils.kreate")
    }

    val isRoot: Boolean = path == ":"

    group = "com.example"

    dependencies {
        implementation("$DEPENDENCY")
    }

    ${KREATE_BLOCK.replace("WORKSPACE_ENABLED", jvmWorkspace.toString())}
""".trimIndent()

private fun kmpScript(kmpAggregates: Boolean): String = """
    plugins {
        id("org.jetbrains.kotlin.multiplatform")
        id("com.davils.kreate")
    }

    val isRoot: Boolean = $kmpAggregates

    group = "com.example"

    kotlin {
        jvm()
        sourceSets {
            jvmMain.dependencies {
                implementation("$DEPENDENCY")
            }
        }
    }

    ${KREATE_BLOCK.replace("WORKSPACE_ENABLED", "true")}
""".trimIndent()

private fun emptyOf(lockFile: String): List<String> {
    val entry = lockFile.lines().single { line -> line.startsWith("empty=") }
    return entry.substringAfter("=").split(",")
}

class AggregateMembersFunctionalTest : FunSpec({
    val workspace = kreateWorkspace()

    fun newBuild(kmpAggregates: Boolean = false, jvmWorkspace: Boolean = true): KreateBuildFixture {
        val fixture = KreateBuildFixture.createIn(workspace)
        fixture.writeSettings()
        val settings = fixture.file("settings.gradle.kts").readText()
        fixture.write("settings.gradle.kts", settings + "\n" + """include("jvm", "kmp")""" + "\n")
        fixture.write("build.gradle.kts", rootScript())
        fixture.write("jvm/build.gradle.kts", jvmScript(jvmWorkspace))
        fixture.write("kmp/build.gradle.kts", kmpScript(kmpAggregates))
        fixture.write("jvm/src/main/kotlin/Jvm.kt", "class Jvm")
        fixture.write("kmp/src/commonMain/kotlin/Kmp.kt", "class Kmp")
        return fixture
    }

    context("a root that aggregates members without an assurance variant") {

        test("writes the lock state of every project and leaves the collected summaries unlocked") {
            val fixture = newBuild()

            val result = fixture.build("kreateResolveAndLockAll", "--write-locks")

            result.task(":kreateResolveAndLockAll")?.outcome shouldBe TaskOutcome.SUCCESS
            result.task(":jvm:kreateResolveAndLockAll")?.outcome shouldBe TaskOutcome.SUCCESS
            result.task(":kmp:kreateResolveAndLockAll")?.outcome shouldBe TaskOutcome.SUCCESS
            val rootLock = fixture.file("gradle.lockfile").readText()
            rootLock shouldNotContain "kreateAssuranceProjects"
            emptyOf(rootLock) shouldContain "kreateWorkspace"
            rootLock shouldNotContain "commons-lang3"
            fixture.file("jvm/gradle.lockfile").readText() shouldContain DEPENDENCY
            fixture.file("kmp/gradle.lockfile").readText() shouldContain DEPENDENCY
        }

        test("selects nothing but an assurance variant and never the dependencies of a member") {
            val fixture = newBuild()
            fixture.build("kreateResolveAndLockAll", "--write-locks")

            val result = fixture.build("collectedVariants")

            result.output shouldContain "UNRESOLVED project ':jvm'"
            result.output shouldContain "UNRESOLVED project ':kmp'"
            result.output shouldNotContain "SELECTED"
            result.output shouldNotContain "commons-lang3"
        }

        test("reports every member without a summary as not checked") {
            val fixture = newBuild()
            fixture.build("kreateResolveAndLockAll", "--write-locks")

            val result = fixture.build("kreateAssuranceAggregate")

            result.output shouldContain "NOT CHECKED :jvm"
            result.output shouldContain "NOT CHECKED :kmp"
        }
    }

    context("a member without the workspace variant") {

        test("leaves the workspace collection incomplete without failing the lock write") {
            val fixture = newBuild(jvmWorkspace = false)

            val result = fixture.build("kreateResolveAndLockAll", "--write-locks")

            result.task(":kreateResolveAndLockAll")?.outcome shouldBe TaskOutcome.SUCCESS
            fixture.file("jvm/gradle.lockfile").readText() shouldContain DEPENDENCY
        }
    }

    context("a member that aggregates as well") {

        test("contributes its summary next to the members without one") {
            val fixture = newBuild(kmpAggregates = true)
            fixture.build("kreateResolveAndLockAll", "--write-locks")

            val variants = fixture.build("collectedVariants")
            val aggregate = fixture.build("kreateAssuranceAggregate")

            variants.output shouldContain "SELECTED kreateAssuranceElements"
            variants.output shouldContain "UNRESOLVED project ':jvm'"
            aggregate.output shouldContain "PASSED     :kmp"
            aggregate.output shouldContain "NOT CHECKED :jvm"
        }
    }

    context("a lock file written by an earlier Kreate") {

        test("still works with the collected summaries recorded as empty, and drops them on the next write") {
            val fixture = newBuild()
            fixture.build("kreateResolveAndLockAll", "--write-locks")
            val lockFile = fixture.file("gradle.lockfile")
            lockFile.writeText(lockFile.readText().replace("empty=", "empty=kreateAssuranceProjects,"))

            val result = fixture.build("kreateAssuranceAggregate")
            fixture.build("kreateResolveAndLockAll", "--write-locks")

            result.output shouldContain "NOT CHECKED :kmp"
            lockFile.readText() shouldNotContain "kreateAssuranceProjects"
            emptyOf(lockFile.readText()) shouldContain "kreateWorkspace"
        }
    }
})
