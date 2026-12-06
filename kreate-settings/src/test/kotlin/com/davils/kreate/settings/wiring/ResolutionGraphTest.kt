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
package com.davils.kreate.settings.wiring

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.engine.spec.tempdir
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.collections.shouldNotContain
import io.kotest.matchers.string.shouldContain
import io.mockk.every
import io.mockk.mockk
import org.gradle.api.GradleException
import org.gradle.api.artifacts.ResolvableDependencies
import org.gradle.api.internal.artifacts.configurations.ConfigurationInternal
import org.gradle.testfixtures.ProjectBuilder
import java.io.File

private const val VICTIM: String = "com/davils/victim"

class ResolutionGraphTest : FunSpec({

    val repository = tempdir()

    fun publish(version: String) {
        val directory = File(repository, "$VICTIM/$version")
        directory.mkdirs()
        File(directory, "victim-$version.pom").writeText(
            """
                |<project xmlns="http://maven.apache.org/POM/4.0.0">
                |  <modelVersion>4.0.0</modelVersion>
                |  <groupId>com.davils</groupId>
                |  <artifactId>victim</artifactId>
                |  <version>$version</version>
                |  <packaging>pom</packaging>
                |</project>
            """.trimMargin()
        )
    }

    test("reads the versions a failed resolution selected but hides") {
        publish("1.0.0-local-SNAPSHOT")
        publish("1.1.0-local-SNAPSHOT")
        val project = ProjectBuilder.builder().build()
        project.repositories.maven { url = repository.toURI() }
        val configuration = project.configurations.detachedConfiguration(
            project.dependencies.create("com.davils:victim:1.1.0-local-SNAPSHOT"),
            project.dependencies.create("com.davils:victim:1.0.0-local-SNAPSHOT")
        )
        configuration.resolutionStrategy.failOnVersionConflict()
        val components = configuration.incoming.resolutionResult.allComponents
        val visible = components.map { component -> component.id.displayName }

        val selected = selectedComponentsOf(configuration.incoming).map { identifier -> identifier.displayName }

        visible shouldNotContain "com.davils:victim:1.1.0-local-SNAPSHOT"
        selected shouldContain "com.davils:victim:1.1.0-local-SNAPSHOT"
    }

    test("fails closed when a resolution keeps no configuration") {
        val dependencies = mockk<ResolvableDependencies>()
        every { dependencies.path } returns ":classpath"

        val failure = shouldThrow<GradleException> { selectedComponentsOf(dependencies) }

        failure.message.orEmpty() shouldContain "cannot read the versions"
        failure.message.orEmpty() shouldContain ":classpath"
    }

    test("fails closed when a configuration no longer keeps its results where Kreate expects them") {
        class Holder(val configuration: Any, delegate: ResolvableDependencies) : ResolvableDependencies by delegate

        val configuration = mockk<ConfigurationInternal>()
        every { configuration.resolutionAccess } throws NoSuchMethodError("getResolutionAccess")
        val delegate = mockk<ResolvableDependencies>()
        every { delegate.path } returns ":runtimeClasspath"

        val failure = shouldThrow<GradleException> { selectedComponentsOf(Holder(configuration, delegate)) }

        failure.message.orEmpty() shouldContain ":runtimeClasspath"
    }
})
