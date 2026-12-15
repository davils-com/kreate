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

package com.davils.kreate.constants

import com.davils.kreate.KreateExtension
import com.davils.kreate.KreatePlugin
import com.davils.kreate.constants.task.GenerateBuildConstants
import com.davils.kreate.freshDirectory
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.engine.spec.tempdir
import io.kotest.matchers.maps.shouldContain
import io.kotest.matchers.maps.shouldNotContainKey
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldEndWith
import io.kotest.matchers.types.shouldBeInstanceOf
import org.gradle.api.Project
import org.gradle.api.internal.project.ProjectInternal
import org.gradle.testfixtures.ProjectBuilder
import java.lang.reflect.InvocationTargetException

private fun BuildConstantsExtension.constantOfAnyValue(key: String, value: Any) {
    val method = javaClass.getMethod("constant", String::class.java, Any::class.java)
    method.invoke(this, key, value)
}

class BuildConstantsExtensionTest : FunSpec({
    val workspace = tempdir()

    fun project(): Project {
        val builder = ProjectBuilder.builder()
        builder.withProjectDir(workspace.freshDirectory("project"))
        return builder.build()
    }

    fun extensionOf(project: Project): BuildConstantsExtension =
        project.objects.newInstance(BuildConstantsExtension::class.java)

    fun evaluated(configure: (BuildConstantsExtension) -> Unit): Project {
        val project = project()
        project.pluginManager.apply("org.jetbrains.kotlin.jvm")
        project.pluginManager.apply(KreatePlugin::class.java)
        val kreate = project.extensions.getByType(KreateExtension::class.java)
        kreate.project.version.snapshot.set(true)
        val buildConstants = kreate.project.buildConstants
        buildConstants.enabled.set(true)
        configure(buildConstants)
        (project as ProjectInternal).evaluate()
        return project
    }

    fun generatedProperties(project: Project): Map<String, String> {
        val task = project.tasks.getByName(BuildConstantsTaskNames.GENERATE)
        return task.shouldBeInstanceOf<GenerateBuildConstants>().properties.get()
    }

    context("a constant read from a provider") {
        test("reads the value when the constants are read, not when it is declared") {
            val project = project()
            val extension = extensionOf(project)
            var channel = "alpha"

            extension.constant("channel", project.provider { channel })
            channel = "beta"

            extension.getConstants() shouldContain ("channel" to "beta")
        }

        test("refuses a blank key") {
            val project = project()
            val extension = extensionOf(project)

            shouldThrow<IllegalArgumentException> { extension.constant(" ", project.provider { "value" }) }
        }
    }

    context("a constant of any value") {
        test("stores the string form of a plain value") {
            val extension = extensionOf(project())

            extension.constantOfAnyValue("count", 1)

            extension.getConstants() shouldContain ("count" to "1")
        }

        test("refuses a provider and names the overload that reads it") {
            val project = project()
            val extension = extensionOf(project)

            val thrown = shouldThrow<InvocationTargetException> {
                extension.constantOfAnyValue("channel", project.provider { "beta" })
            }

            val failure = thrown.cause.shouldBeInstanceOf<IllegalArgumentException>()

            failure.message shouldContain "Provider<String>"
            extension.getConstants() shouldNotContainKey "channel"
        }

        test("refuses a Gradle extension instead of storing its description") {
            val project = project()
            val extension = extensionOf(project)

            val thrown = shouldThrow<InvocationTargetException> {
                extension.constantOfAnyValue("version", extensionOf(project))
            }

            val failure = thrown.cause.shouldBeInstanceOf<IllegalArgumentException>()

            failure.message shouldContain "includeVersion"
        }
    }

    context("the version constant") {
        test("holds the version Kreate publishes when asked to") {
            val project = evaluated { constants -> constants.includeVersion.set(true) }

            val version = generatedProperties(project).getValue("version")
            version shouldBe project.version.toString()
            version shouldEndWith "-SNAPSHOT"
        }

        test("is left out by default") {
            val project = evaluated { constants -> constants.constant("flavour", "enterprise") }
            val properties = generatedProperties(project)

            properties shouldNotContainKey "version"
            properties.size shouldBe 1
        }
    }
})
