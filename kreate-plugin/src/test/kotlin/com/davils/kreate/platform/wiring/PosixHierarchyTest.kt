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
import com.davils.kreate.freshDirectory
import com.davils.kreate.platform.MultiplatformExtension
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.engine.spec.tempdir
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.collections.shouldNotContain
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import org.gradle.api.GradleException
import org.gradle.api.Project
import org.gradle.api.internal.project.ProjectInternal
import org.gradle.testfixtures.ProjectBuilder
import org.jetbrains.kotlin.gradle.dsl.KotlinMultiplatformExtension

class PosixHierarchyTest : FunSpec({
    val workspace = tempdir()

    fun multiplatformProject(): Project {
        val builder = ProjectBuilder.builder()
        builder.withProjectDir(workspace.freshDirectory("project"))
        val project = builder.build()
        project.pluginManager.apply("org.jetbrains.kotlin.multiplatform")
        project.pluginManager.apply(KreatePlugin::class.java)
        return project
    }

    fun Project.kotlin(): KotlinMultiplatformExtension =
        extensions.getByType(KotlinMultiplatformExtension::class.java)

    fun Project.multiplatform(): MultiplatformExtension =
        extensions.getByType(KreateExtension::class.java).platform.multiplatform

    fun Project.sharesPosix(): Boolean = kotlin().sharesPosix(multiplatform().sharedSourceSets)

    fun Project.parentsOf(name: String): Set<String> {
        val sourceSet = kotlin().sourceSets.getByName(name)
        return sourceSet.dependsOn.map { parent -> parent.name }.toSet()
    }

    context("whether the Linux and Apple targets share a source set") {
        test("they share none by default") {
            val project = multiplatformProject()
            project.kotlin().linuxX64()
            project.kotlin().macosArm64()

            project.sharesPosix() shouldBe false
        }

        test("they share one when asked and a Linux target is declared") {
            val project = multiplatformProject()
            project.multiplatform().sharedSourceSets.posix.set(true)
            project.kotlin().linuxX64()
            project.kotlin().mingwX64()

            project.sharesPosix() shouldBe true
        }

        test("they share one when asked and only an Apple target is declared") {
            val project = multiplatformProject()
            project.multiplatform().sharedSourceSets.posix.set(true)
            project.kotlin().macosArm64()

            project.sharesPosix() shouldBe true
        }

        test("fails clearly when asked without a Linux or Apple target") {
            val project = multiplatformProject()
            project.multiplatform().sharedSourceSets.posix.set(true)
            project.kotlin().jvm()
            project.kotlin().mingwX64()

            val failure = shouldThrow<GradleException> { project.sharesPosix() }

            failure.message shouldContain "declares none of them"
            failure.message shouldContain "posix = false"
        }
    }

    context("the shared hierarchy") {
        test("puts posixMain between nativeMain and linuxMain and appleMain, and leaves mingwMain out") {
            val project = multiplatformProject()
            project.multiplatform().sharedSourceSets.posix.set(true)
            project.kotlin().linuxX64()
            project.kotlin().macosArm64()
            project.kotlin().mingwX64()

            (project as ProjectInternal).evaluate()

            project.parentsOf("posixMain") shouldBe setOf("nativeMain")
            project.parentsOf("linuxMain") shouldContain "posixMain"
            project.parentsOf("appleMain") shouldContain "posixMain"
            project.parentsOf("mingwMain") shouldNotContain "posixMain"
            project.parentsOf("posixTest") shouldBe setOf("nativeTest")
        }

        test("adds both groups when the JVM and native targets share a source set as well") {
            val project = multiplatformProject()
            val sharedSourceSets = project.multiplatform().sharedSourceSets
            sharedSourceSets.posix.set(true)
            sharedSourceSets.jvmAndNative.set(true)
            project.kotlin().jvm()
            project.kotlin().linuxX64()

            val shared = project.kotlin().sharedHierarchyOf(sharedSourceSets)

            shared shouldBe SharedHierarchy(jvmAndNative = true, posix = true)
            shared.isShared shouldBe true
        }

        test("adds nothing by default") {
            val project = multiplatformProject()
            project.kotlin().linuxX64()

            val shared = project.kotlin().sharedHierarchyOf(project.multiplatform().sharedSourceSets)

            shared.isShared shouldBe false
        }
    }
})
