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

package com.davils.kreate.platform.wiring

import com.davils.kreate.KreateExtension
import com.davils.kreate.KreatePlugin
import com.davils.kreate.cinterop.task.SystemInteropDefinition
import com.davils.kreate.freshDirectory
import com.davils.kreate.platform.MultiplatformExtension
import com.davils.kreate.platform.NativeTarget
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.engine.spec.tempdir
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldEndWith
import org.gradle.api.GradleException
import org.gradle.api.Project
import org.gradle.testfixtures.ProjectBuilder
import org.jetbrains.kotlin.gradle.dsl.KotlinMultiplatformExtension
import org.jetbrains.kotlin.gradle.plugin.mpp.KotlinNativeTarget

private const val COMMONIZED: String = "kotlin.mpp.enableCInteropCommonization=true\n"

class SystemInteropsTest : FunSpec({
    val workspace = tempdir()

    fun multiplatformProject(properties: String = COMMONIZED): Project {
        val directory = workspace.freshDirectory("project")
        directory.resolve("gradle.properties").writeText(properties)
        val builder = ProjectBuilder.builder()
        builder.withProjectDir(directory)
        builder.withName("sample")
        val project = builder.build()
        project.group = "com.example"
        project.pluginManager.apply("org.jetbrains.kotlin.multiplatform")
        project.pluginManager.apply(KreatePlugin::class.java)
        return project
    }

    fun Project.kotlin(): KotlinMultiplatformExtension =
        extensions.getByType(KotlinMultiplatformExtension::class.java)

    fun Project.multiplatform(): MultiplatformExtension =
        extensions.getByType(KreateExtension::class.java).platform.multiplatform

    fun Project.spawn(configure: com.davils.kreate.platform.SystemInteropSpec.() -> Unit = {}) {
        multiplatform().systemInterops {
            register("spawn") {
                headers.add("spawn.h")
                configure()
            }
        }
    }

    fun Project.register() {
        registerSystemInterops(kotlin(), multiplatform())
    }

    fun KotlinNativeTarget.interopNames(): List<String> =
        compilations.getByName("main").cinterops.map { interop -> interop.name }

    fun Project.definition(): SystemInteropDefinition =
        tasks.named("kreateSystemInteropSpawn", SystemInteropDefinition::class.java).get()

    context("binding a system interop") {
        test("binds it on the main compilation of every Linux and Apple target, and leaves mingwX64 out") {
            val project = multiplatformProject()
            val linux = project.kotlin().linuxX64()
            val macos = project.kotlin().macosArm64()
            val mingw = project.kotlin().mingwX64()
            project.spawn()

            project.register()

            linux.interopNames() shouldContainExactly listOf("spawn")
            macos.interopNames() shouldContainExactly listOf("spawn")
            mingw.interopNames().shouldBeEmpty()
        }

        test("binds it only for the targets it names") {
            val project = multiplatformProject(properties = "")
            val linux = project.kotlin().linuxX64()
            val macos = project.kotlin().macosArm64()
            project.spawn { targets.add(NativeTarget.LINUX_X64) }

            project.register()

            linux.interopNames() shouldContainExactly listOf("spawn")
            macos.interopNames().shouldBeEmpty()
        }

        test("hands the cinterop the definition the task writes into the build directory") {
            val project = multiplatformProject()
            val linux = project.kotlin().linuxX64()
            project.spawn()

            project.register()

            val interop = linux.compilations.getByName("main").cinterops.getByName("spawn")
            val file = interop.definitionFile.get().asFile
            file.invariantSeparatorsPath shouldEndWith "build/kreate/system-interop/spawn.def"
            project.definition().definitionFile.get().asFile shouldBe file
        }
    }

    context("the definition") {
        test("names the headers, binds only them and takes the package from the group") {
            val project = multiplatformProject()
            project.kotlin().linuxX64()
            project.spawn()

            project.register()

            project.definition().definitionText() shouldBe
                "headers = spawn.h\nheaderFilter = spawn.h\npackage = com.example.interop.spawn\n"
        }

        test("takes the header filter, the package and the compiler options it is given") {
            val project = multiplatformProject()
            project.kotlin().linuxX64()
            project.spawn {
                headers.add("sys/wait.h")
                headerFilter.add("spawn.h")
                packageName.set("com.example.spawn")
                compilerOptions.add("-D_GNU_SOURCE")
            }

            project.register()

            project.definition().definitionText() shouldBe
                "headers = spawn.h sys/wait.h\nheaderFilter = spawn.h\npackage = com.example.spawn\n" +
                "compilerOpts = -D_GNU_SOURCE\n"
        }

        test("writes the definition file") {
            val project = multiplatformProject()
            project.kotlin().linuxX64()
            project.spawn()
            project.register()
            val definition = project.definition()

            definition.write()

            definition.definitionFile.get().asFile.readText() shouldContain "headers = spawn.h"
        }

        test("leaves the group out of the package when the project has none, and replaces what a package cannot hold") {
            defaultInteropPackage("", "spawn") shouldBe "interop.spawn"
            defaultInteropPackage("com.my-company", "Spawn") shouldBe "com.my_company.interop.spawn"
        }

        test("names the task after the interop") {
            systemInteropTaskName("spawn") shouldBe "kreateSystemInteropSpawn"
        }
    }

    context("an interop Kreate cannot bind") {
        test("fails without a header") {
            val project = multiplatformProject()
            project.kotlin().linuxX64()
            project.multiplatform().systemInterops.register("spawn")

            val failure = shouldThrow<GradleException> { project.register() }

            failure.message shouldContain "names no header"
        }

        test("fails on a name that cannot name a task and a cinterop") {
            val project = multiplatformProject()
            project.kotlin().linuxX64()
            project.multiplatform().systemInterops.register("posix-spawn") { headers.add("spawn.h") }

            val failure = shouldThrow<GradleException> { project.register() }

            failure.message shouldContain "letters and digits"
        }

        test("fails without a Linux or Apple target") {
            val project = multiplatformProject()
            project.kotlin().mingwX64()
            project.spawn()

            val failure = shouldThrow<GradleException> { project.register() }

            failure.message shouldContain "no target to bind for"
        }

        test("fails on a target the project does not declare") {
            val project = multiplatformProject()
            project.kotlin().linuxX64()
            project.spawn { targets.addAll(NativeTarget.LINUX_X64, NativeTarget.MACOS_ARM64) }

            val failure = shouldThrow<GradleException> { project.register() }

            failure.message shouldContain "MACOS_ARM64"
        }

        test("names the property that commonizes an interop of several targets") {
            val project = multiplatformProject(properties = "")
            project.kotlin().linuxX64()
            project.kotlin().macosArm64()
            project.spawn()

            val failure = shouldThrow<GradleException> { project.register() }

            failure.message shouldContain "kotlin.mpp.enableCInteropCommonization=true"
        }
    }
})
