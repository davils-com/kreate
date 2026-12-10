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
import io.kotest.core.spec.style.FunSpec
import io.kotest.engine.spec.tempdir
import io.kotest.matchers.shouldBe
import org.gradle.api.Project
import org.gradle.testfixtures.ProjectBuilder
import org.jetbrains.kotlin.gradle.dsl.KotlinMultiplatformExtension

class JvmAndNativeHierarchyTest : FunSpec({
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

    fun Project.shares(): Boolean {
        val sharedSourceSets = multiplatform().sharedSourceSets
        return kotlin().sharesJvmAndNative(sharedSourceSets)
    }

    context("whether the JVM and native targets share a source set") {
        test("they share none by default") {
            val project = multiplatformProject()
            project.kotlin().jvm()
            project.kotlin().linuxX64()

            project.shares() shouldBe false
        }

        test("they share one when asked and both a jvm and a native target are declared") {
            val project = multiplatformProject()
            project.multiplatform().sharedSourceSets.jvmAndNative.set(true)
            project.kotlin().jvm()
            project.kotlin().mingwX64()

            project.shares() shouldBe true
        }

        test("they share none without a native target") {
            val project = multiplatformProject()
            project.multiplatform().sharedSourceSets.jvmAndNative.set(true)
            project.kotlin().jvm()

            project.shares() shouldBe false
        }

        test("they share none without a jvm target") {
            val project = multiplatformProject()
            project.multiplatform().sharedSourceSets.jvmAndNative.set(true)
            project.kotlin().macosArm64()

            project.shares() shouldBe false
        }
    }
})
