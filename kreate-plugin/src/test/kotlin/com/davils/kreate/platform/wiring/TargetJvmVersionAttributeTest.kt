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
import io.kotest.core.spec.style.FunSpec
import io.kotest.engine.spec.tempdir
import io.kotest.matchers.collections.shouldContainExactlyInAnyOrder
import io.kotest.matchers.shouldBe
import org.gradle.api.JavaVersion
import org.gradle.api.Project
import org.gradle.api.attributes.java.TargetJvmVersion
import org.gradle.api.internal.project.ProjectInternal
import org.gradle.testfixtures.ProjectBuilder
import org.jetbrains.kotlin.gradle.dsl.KotlinMultiplatformExtension

private val ELEMENTS: List<String> = listOf("jvmApiElements", "jvmRuntimeElements")

private fun Project.targetJvmVersionOf(configuration: String): Int? {
    val attributes = configurations.getByName(configuration).attributes
    return attributes.getAttribute(TargetJvmVersion.TARGET_JVM_VERSION_ATTRIBUTE)
}

class TargetJvmVersionAttributeTest : FunSpec({
    val workspace = tempdir()

    fun evaluated(javaVersion: JavaVersion?): Project {
        val builder = ProjectBuilder.builder()
        builder.withProjectDir(workspace.freshDirectory("project"))
        val project = builder.build()
        project.pluginManager.apply("org.jetbrains.kotlin.multiplatform")
        project.extensions.getByType(KotlinMultiplatformExtension::class.java).jvm()
        project.pluginManager.apply(KreatePlugin::class.java)
        val platform = project.extensions.getByType(KreateExtension::class.java).platform
        javaVersion?.let { version -> platform.javaVersion.set(version) }
        (project as ProjectInternal).evaluate()
        return project
    }

    test("names the elements of a JVM target and their published copies") {
        val builder = ProjectBuilder.builder()
        builder.withProjectDir(workspace.freshDirectory("names"))
        val project = builder.build()
        project.pluginManager.apply("org.jetbrains.kotlin.multiplatform")
        val target = project.extensions.getByType(KotlinMultiplatformExtension::class.java).jvm()

        elementsConfigurationNamesOf(target) shouldContainExactlyInAnyOrder listOf(
            "jvmApiElements",
            "jvmRuntimeElements",
            "jvmApiElements-published",
            "jvmRuntimeElements-published"
        )
    }

    test("declares the default Java version on the elements of the JVM target") {
        val project = evaluated(javaVersion = null)

        ELEMENTS.map { name -> project.targetJvmVersionOf(name) } shouldBe listOf(25, 25)
    }

    test("declares the configured Java version on the elements of the JVM target") {
        val project = evaluated(JavaVersion.VERSION_21)

        ELEMENTS.map { name -> project.targetJvmVersionOf(name) } shouldBe listOf(21, 21)
    }
})
