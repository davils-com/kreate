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
package com.davils.kreate.toolchain.wiring

import com.davils.kreate.KreateExtension
import com.davils.kreate.freshDirectory
import com.davils.kreate.locking.wiring.multiplatformClasspaths
import com.davils.kreate.toolchain.ToolchainTaskNames
import com.davils.kreate.toolchain.konan.KonanHost
import com.davils.kreate.toolchain.konan.ToolchainArchive
import com.davils.kreate.toolchain.task.NativeToolchainGuard
import com.davils.kreate.toolchain.task.NativeToolchainInstall
import com.davils.kreate.trivy.wiring.productionConfigurations
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.engine.spec.tempdir
import io.kotest.matchers.collections.shouldContainAll
import io.kotest.matchers.collections.shouldContainExactlyInAnyOrder
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import org.gradle.api.GradleException
import org.gradle.api.Project
import org.gradle.api.internal.project.ProjectInternal
import org.gradle.testfixtures.ProjectBuilder
import org.jetbrains.kotlin.gradle.dsl.KotlinMultiplatformExtension
import org.jetbrains.kotlin.gradle.plugin.getKotlinPluginVersion
import java.io.File

private const val DATA_DIRECTORY_PROPERTY: String = "konan.data.dir"

private const val DECLARATION_PROPERTY: String = "kreate.nativeToolchainRepository.declared"

private val TOOLCHAIN_CONFIGURATIONS: List<String> = listOf(
    "kreateNativeDistributionMacosArm64",
    "kreateNativeDistributionLinuxX64",
    "kreateNativeDistributionMingwX64",
    "kreateNativeToolchainMacosArm64",
    "kreateNativeToolchainLinuxX64",
    "kreateNativeToolchainMingwX64"
)

class NativeToolchainFeatureTest : FunSpec({
    val workspace = tempdir()

    fun project(native: Boolean, declaration: String? = "true", configure: Project.() -> Unit = {}): Project {
        val builder = ProjectBuilder.builder()
        builder.withProjectDir(workspace.freshDirectory("project"))
        val project = builder.build()
        declaration?.let { value -> project.extensions.extraProperties[DECLARATION_PROPERTY] = value }
        project.configure()
        project.pluginManager.apply("org.jetbrains.kotlin.multiplatform")
        val kotlin = project.extensions.getByType(KotlinMultiplatformExtension::class.java)
        kotlin.jvm()
        if (native) kotlin.linuxX64()
        (project as ProjectInternal).evaluate()
        val extension = project.extensions.create("kreate", KreateExtension::class.java)
        NativeToolchainFeature.apply(project, extension)
        return project
    }

    fun toolchainConfigurationsOf(project: Project): List<String> {
        val resolvable = project.configurations.filter { configuration -> configuration.isCanBeResolved }
        val names = resolvable.map { configuration -> configuration.name }
        return names.filter { name -> name.startsWith("kreateNative") }
    }

    context("configurations") {
        test("creates the toolchain and distribution configurations of every host for a project with a native target") {
            val project = project(native = true)

            toolchainConfigurationsOf(project) shouldContainExactlyInAnyOrder TOOLCHAIN_CONFIGURATIONS
            project.nativeToolchainConfigurations() shouldContainExactlyInAnyOrder TOOLCHAIN_CONFIGURATIONS
        }

        test("creates nothing for a project without native targets") {
            val project = project(native = false)

            toolchainConfigurationsOf(project) shouldBe emptyList()
            project.tasks.findByName(ToolchainTaskNames.INSTALL) shouldBe null
        }

        test("adds the toolchain configurations to the locks") {
            project(native = true).multiplatformClasspaths() shouldContainAll TOOLCHAIN_CONFIGURATIONS
        }

        test("keeps the toolchain configurations out of the production configurations of the assurance sources") {
            val production = project(native = true).productionConfigurations()

            production.filter { name -> name.startsWith("kreateNative") } shouldBe emptyList()
        }

        test("declares the Kotlin/Native distribution of every host") {
            val project = project(native = true)

            val distributions = KonanHost.entries.map { host ->
                val configuration = project.configurations.getByName(distributionConfigurationName(host))
                val dependency = configuration.allDependencies.single()
                "${dependency.name}:${dependency.version}"
            }

            distributions.toSet() shouldBe setOf("kotlin-native-prebuilt:${project.getKotlinPluginVersion()}")
        }

        test("realizes the toolchain configuration of every host") {
            val project = project(native = true)

            val toolchains = KonanHost.entries.map { host ->
                project.configurations.getByName(toolchainConfigurationName(host))
            }

            toolchains.map { configuration -> configuration.name } shouldContainAll
                TOOLCHAIN_CONFIGURATIONS.filter { name -> name.startsWith("kreateNativeToolchain") }
        }

        test("names a toolchain archive by its name, the Kotlin version and its remote directory") {
            val nested = ToolchainArchive("llvm-21-x86_64-windows-dev-150", "resources/llvm/21-x86_64-windows")
            val root = ToolchainArchive("lldb-4-linux", "")

            toolchainNotation(nested, KonanHost.MINGW_X64, "2.4.21") shouldBe
                "kotlin-native-toolchain:llvm-21-x86_64-windows-dev-150:2.4.21:resources/llvm/21-x86_64-windows@zip"
            toolchainNotation(root, KonanHost.LINUX_X64, "2.4.21") shouldBe
                "kotlin-native-toolchain:lldb-4-linux:2.4.21@tar.gz"
        }
    }

    context("the data directory") {
        test("installs into the konan.data.dir the settings plugin set on the project") {
            val project = project(native = true) { extensions.extraProperties[DATA_DIRECTORY_PROPERTY] = "/own/konan" }

            project.konanDependenciesDirectory() shouldBe File("/own/konan", "dependencies")
        }

        test("ignores a konan.data.dir of the parent project, which the Kotlin plugin does not read") {
            val rootBuilder = ProjectBuilder.builder().withProjectDir(workspace.freshDirectory("root"))
            val root = rootBuilder.build()
            root.extensions.extraProperties[DATA_DIRECTORY_PROPERTY] = "/root/konan"
            val childBuilder = ProjectBuilder.builder().withParent(root)
            val namedChild = childBuilder.withName("child").withProjectDir(workspace.freshDirectory("child"))
            val child = namedChild.build()

            val expected = File(child.gradle.gradleUserHomeDir, "kreate/konan/dependencies")
            child.konanDependenciesDirectory() shouldBe expected
        }
    }

    context("the install task") {
        test("orders the install before downloadKotlinNativeDistribution") {
            val project = project(native = true)
            val download = project.tasks.getByName("downloadKotlinNativeDistribution")

            val dependencies = download.taskDependencies.getDependencies(download).map { task -> task.name }

            dependencies shouldContainAll listOf(ToolchainTaskNames.INSTALL)
        }

        test("fails the install without the settings plugin and names it") {
            val project = project(native = true, declaration = null)
            val install = project.tasks.getByName(ToolchainTaskNames.INSTALL) as NativeToolchainInstall

            val failure = shouldThrow<GradleException> { install.install() }

            failure.message.orEmpty() shouldContain "com.davils.kreate.settings"
            failure.message.orEmpty() shouldContain "kreateSettings.nativeToolchainRepository(this)"
        }

        test("fails the install without the toolchain repository and names the helper") {
            val project = project(native = true) { extensions.extraProperties[DECLARATION_PROPERTY] = "false" }
            val install = project.tasks.getByName(ToolchainTaskNames.INSTALL) as NativeToolchainInstall

            val failure = shouldThrow<GradleException> { install.install() }

            failure.message.orEmpty() shouldContain "kreateSettings.nativeToolchainRepository(this)"
        }
    }

    context("a host without a Kotlin/Native toolchain") {
        fun unsupportedHostProject(): Project {
            val builder = ProjectBuilder.builder()
            val project = builder.withProjectDir(workspace.freshDirectory("unsupported")).build()
            project.extensions.extraProperties[DECLARATION_PROPERTY] = "true"
            project.pluginManager.apply("org.jetbrains.kotlin.multiplatform")
            project.extensions.getByType(KotlinMultiplatformExtension::class.java).linuxX64()
            (project as ProjectInternal).evaluate()
            project.installNativeToolchain(currentHost = null)
            return project
        }

        test("still runs the guard before the native compile") {
            val project = unsupportedHostProject()
            val compile = project.tasks.getByName("compileKotlinLinuxX64")

            compile.taskDependencies.getDependencies(compile).map { task -> task.name } shouldContainAll
                listOf(ToolchainTaskNames.GUARD)
        }

        test("fails the install and says the host has no verified toolchain") {
            val project = unsupportedHostProject()
            val install = project.tasks.getByName(ToolchainTaskNames.INSTALL) as NativeToolchainInstall

            val failure = shouldThrow<GradleException> { install.install() }

            failure.message.orEmpty() shouldContain "only on macOS on ARM64, Linux on x86_64 and Windows on x86_64"
        }
    }

    context("the guard task") {
        test("runs the guard after the install and before the native compile and link") {
            val project = project(native = true)
            val guard = project.tasks.getByName(ToolchainTaskNames.GUARD)
            val compile = project.tasks.getByName("compileKotlinLinuxX64")
            val link = project.tasks.getByName("linkDebugTestLinuxX64")

            guard.taskDependencies.getDependencies(guard).map { task -> task.name } shouldContainAll
                listOf(ToolchainTaskNames.INSTALL)
            compile.taskDependencies.getDependencies(compile).map { task -> task.name } shouldContainAll
                listOf(ToolchainTaskNames.GUARD)
            link.taskDependencies.getDependencies(link).map { task -> task.name } shouldContainAll
                listOf(ToolchainTaskNames.GUARD)
        }

        test("audits the toolchain again after every native compile and link") {
            val project = project(native = true)
            val compile = project.tasks.getByName("compileKotlinLinuxX64")
            val link = project.tasks.getByName("linkDebugTestLinuxX64")
            val audit = project.tasks.getByName(ToolchainTaskNames.AUDIT)

            compile.finalizedBy.getDependencies(compile).map { task -> task.name } shouldContainAll
                listOf(ToolchainTaskNames.AUDIT)
            link.finalizedBy.getDependencies(link).map { task -> task.name } shouldContainAll
                listOf(ToolchainTaskNames.AUDIT)
            audit.mustRunAfter.getDependencies(audit).map { task -> task.name } shouldContainAll
                listOf("compileKotlinLinuxX64", "linkDebugTestLinuxX64")
        }

        test("tells where to delete what the compiler downloaded itself") {
            val dataDirectory = workspace.freshDirectory("konan")
            val project = project(native = true) {
                extensions.extraProperties[DATA_DIRECTORY_PROPERTY] = dataDirectory.absolutePath
            }
            val dependencies = File(dataDirectory, "dependencies")
            dependencies.mkdirs()
            File(dependencies, ".extracted").writeText("lldb-4\n")
            val audit = project.tasks.getByName(ToolchainTaskNames.AUDIT) as NativeToolchainGuard

            val failure = shouldThrow<GradleException> { audit.audit() }

            failure.message.orEmpty() shouldContain "Delete them from ${dependencies.absolutePath}"
            failure.message.orEmpty() shouldNotContain "Declare kreateSettings"
        }

        test("fails the build and names what the compiler downloaded itself") {
            val dataDirectory = workspace.freshDirectory("konan")
            val project = project(native = true) {
                extensions.extraProperties[DATA_DIRECTORY_PROPERTY] = dataDirectory.absolutePath
            }
            val dependencies = File(dataDirectory, "dependencies")
            dependencies.mkdirs()
            File(dependencies, ".extracted").writeText("lldb-4\n")
            val guard = project.tasks.getByName(ToolchainTaskNames.GUARD) as NativeToolchainGuard

            val failure = shouldThrow<GradleException> { guard.audit() }

            failure.message.orEmpty() shouldContain "downloaded lldb-4 itself"
        }

        test("passes when nothing was downloaded past Kreate") {
            val dataDirectory = workspace.freshDirectory("konan")
            val project = project(native = true) {
                extensions.extraProperties[DATA_DIRECTORY_PROPERTY] = dataDirectory.absolutePath
            }
            val guard = project.tasks.getByName(ToolchainTaskNames.GUARD) as NativeToolchainGuard

            guard.audit()
        }
    }
})
