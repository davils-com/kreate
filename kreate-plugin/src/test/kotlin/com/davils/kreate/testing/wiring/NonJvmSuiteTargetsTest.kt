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
import com.davils.kreate.testing.TestSuiteNames
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.engine.spec.tempdir
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.collections.shouldContainAll
import io.kotest.matchers.collections.shouldNotContain
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.string.shouldContain
import org.gradle.api.Project
import org.gradle.api.ProjectConfigurationException
import org.gradle.api.internal.project.ProjectInternal
import org.gradle.testfixtures.ProjectBuilder
import org.jetbrains.kotlin.gradle.dsl.KotlinMultiplatformExtension
import java.io.File

private const val POSIX_SUITE: String = "posixUnitTest"

class NonJvmSuiteTargetsTest : FunSpec({
    val workspace = tempdir()

    fun Project.kotlin(): KotlinMultiplatformExtension =
        extensions.getByType(KotlinMultiplatformExtension::class.java)

    fun evaluated(jvm: Boolean = true, configure: (KotlinMultiplatformExtension) -> Unit = {}): Project {
        val builder = ProjectBuilder.builder()
        builder.withProjectDir(workspace.freshDirectory("project"))
        val project = builder.build()
        project.pluginManager.apply("org.jetbrains.kotlin.multiplatform")
        project.pluginManager.apply(KreatePlugin::class.java)
        val kotlin = project.kotlin()
        if (jvm) kotlin.jvm()
        kotlin.linuxX64()
        kotlin.mingwX64()
        configure(kotlin)

        val kreate = project.extensions.getByType(KreateExtension::class.java)
        kreate.platform.multiplatform.sharedSourceSets.posix.set(true)
        val tests = kreate.project.tests
        tests.enabled.set(true)
        tests.kotest.enabled.set(false)
        tests.suites.getByName(TestSuiteNames.UNIT).nonJvmTargets.set(true)
        (project as ProjectInternal).evaluate()
        return project
    }

    fun Project.pathsOf(directories: Set<File>): List<String> =
        directories.map { directory -> directory.relativeTo(projectDir).invariantSeparatorsPath }

    fun Project.kotlinDirectoriesOf(sourceSet: String): List<String> {
        val declared = kotlin().sourceSets.getByName(sourceSet)
        return pathsOf(declared.kotlin.srcDirs)
    }

    fun Project.resourceDirectoriesOf(sourceSet: String): List<String> {
        val declared = kotlin().sourceSets.getByName(sourceSet)
        return pathsOf(declared.resources.srcDirs)
    }

    context("the POSIX directories of a suite with nonJvmTargets") {
        test("belong to the tests of the Linux target without a source set of their own") {
            val project = evaluated()

            project.kotlinDirectoriesOf("linuxX64Test") shouldContain "src/posixUnitTest/kotlin"
            project.resourceDirectoriesOf("linuxX64Test") shouldContain "src/posixUnitTest/resources"
            project.kotlin().sourceSets.names shouldNotContain POSIX_SUITE
        }

        test("stay out of the tests of mingwX64, which still get the common ones") {
            val project = evaluated()

            project.kotlinDirectoriesOf("mingwX64Test") shouldContain "src/commonUnitTest/kotlin"
            project.kotlinDirectoriesOf("mingwX64Test") shouldNotContain "src/posixUnitTest/kotlin"
            project.resourceDirectoriesOf("mingwX64Test") shouldNotContain "src/posixUnitTest/resources"
        }

        test("include those of a source set of that name the project declares itself") {
            val project = evaluated { kotlin ->
                val declared = kotlin.sourceSets.create(POSIX_SUITE)
                declared.kotlin.srcDir("src/shell/kotlin")
            }

            project.kotlinDirectoriesOf("linuxX64Test") shouldContainAll
                listOf("src/posixUnitTest/kotlin", "src/shell/kotlin")
        }

        test("need a JVM target, because a named suite exists only beside one") {
            val failure = shouldThrow<ProjectConfigurationException> { evaluated(jvm = false) }

            val reason = failure.cause.shouldNotBeNull()
            reason.message shouldContain "applies to no target"
        }
    }
})
