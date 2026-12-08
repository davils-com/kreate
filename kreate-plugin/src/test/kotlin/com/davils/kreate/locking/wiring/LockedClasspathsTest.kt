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

package com.davils.kreate.locking.wiring

import com.davils.kreate.freshDirectory
import io.kotest.core.spec.style.FunSpec
import io.kotest.engine.spec.tempdir
import io.kotest.matchers.collections.shouldContainAll
import io.kotest.matchers.collections.shouldNotContain
import org.gradle.api.Project
import org.gradle.api.internal.project.ProjectInternal
import org.gradle.testfixtures.ProjectBuilder
import org.jetbrains.kotlin.gradle.dsl.KotlinMultiplatformExtension

class LockedClasspathsTest : FunSpec({
    val workspace = tempdir()

    fun multiplatformProject(): Project {
        val builder = ProjectBuilder.builder()
        builder.withProjectDir(workspace.freshDirectory("project"))
        val project = builder.build()
        project.pluginManager.apply("org.jetbrains.kotlin.multiplatform")
        val kotlin = project.extensions.getByType(KotlinMultiplatformExtension::class.java)
        kotlin.jvm()
        kotlin.linuxX64()
        (project as ProjectInternal).evaluate()
        return project
    }

    test("locks the compile klibraries of a native target and of its tests") {
        val project = multiplatformProject()

        val locked = project.multiplatformClasspaths()

        locked shouldContainAll listOf(
            "linuxX64CompileKlibraries",
            "linuxX64TestCompileKlibraries",
            "jvmCompileClasspath",
            "jvmRuntimeClasspath"
        )
    }

    test("names no configuration a native target does not have") {
        val project = multiplatformProject()

        val locked = project.multiplatformClasspaths()

        locked shouldNotContain "linuxX64CompileClasspath"
        locked shouldNotContain "linuxX64RuntimeClasspath"
    }
})
