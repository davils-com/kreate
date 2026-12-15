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

import com.davils.kreate.KreateExtension
import com.davils.kreate.KreatePlugin
import com.davils.kreate.freshDirectory
import io.kotest.assertions.throwables.shouldThrowAny
import io.kotest.core.spec.style.FunSpec
import io.kotest.engine.spec.tempdir
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.collections.shouldNotContain
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import org.gradle.api.Project
import org.gradle.api.internal.project.ProjectInternal
import org.gradle.testfixtures.ProjectBuilder
import org.jetbrains.kotlin.gradle.dsl.KotlinMultiplatformExtension

private const val COMMONIZED: String = "nativeMainCInterop"

private const val PER_TARGET: String = "linuxX64CInterop"

class CommonizedCInteropsTest : FunSpec({
    val workspace = tempdir()

    fun lockedProject(): Project {
        val directory = workspace.freshDirectory("project")
        directory.resolve("gradle.properties").writeText("kotlin.mpp.enableCInteropCommonization=true\n")
        val definition = directory.resolve("system.def")
        definition.writeText("headers = stdio.h\n")
        val builder = ProjectBuilder.builder()
        builder.withProjectDir(directory)
        val project = builder.build()
        project.pluginManager.apply("org.jetbrains.kotlin.multiplatform")
        val kotlin = project.extensions.getByType(KotlinMultiplatformExtension::class.java)
        val targets = listOf(kotlin.linuxX64(), kotlin.mingwX64())
        targets.forEach { target ->
            val main = target.compilations.getByName("main")
            main.cinterops.create("system") { definitionFile.set(definition) }
        }
        project.pluginManager.apply(KreatePlugin::class.java)
        val kreate = project.extensions.getByType(KreateExtension::class.java)
        val locking = kreate.project.dependencyLocking
        locking.enabled.set(true)
        locking.lockAllConfigurations.set(true)
        (project as ProjectInternal).evaluate()
        return project
    }

    fun resolve(project: Project, name: String) {
        val configuration = project.configurations.getByName(name)
        configuration.incoming.resolutionResult.rootComponent.get()
    }

    test("recognises the commonized cinterop of a shared native source set") {
        val project = lockedProject()

        project.configurations.getByName(COMMONIZED).isCommonizedCInterop() shouldBe true
        project.configurations.getByName(PER_TARGET).isCommonizedCInterop() shouldBe false
    }

    test("resolves the commonized cinterop although every configuration is locked") {
        val project = lockedProject()

        resolve(project, COMMONIZED)
    }

    test("keeps the cinterop of a single target locked") {
        val project = lockedProject()

        val failure = shouldThrowAny { resolve(project, PER_TARGET) }

        failure.stackTraceToString() shouldContain "does not have lock state"
    }

    test("leaves the commonized cinterop out of what resolve and lock all resolves") {
        val project = lockedProject()

        val names = project.resolvableConfigurations().map { configuration -> configuration.name }

        names shouldNotContain COMMONIZED
        names shouldContain PER_TARGET
    }
})
