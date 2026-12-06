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
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.string.shouldContain
import io.mockk.every
import io.mockk.mockk
import org.gradle.api.GradleException
import org.gradle.api.artifacts.ResolvableDependencies
import org.gradle.api.internal.artifacts.ConfigurationResolver
import org.gradle.api.internal.artifacts.repositories.ResolutionAwareRepository
import org.gradle.testfixtures.ProjectBuilder

class ResolutionRepositoriesTest : FunSpec({

    test("reaches the repositories that resolve a configuration") {
        val project = ProjectBuilder.builder().build()
        val first = project.repositories.maven { url = project.uri("file:/first/") }
        val second = project.repositories.mavenCentral()
        val configuration = project.configurations.detachedConfiguration()

        repositoriesOf(configuration.incoming) shouldContainExactly listOf(first, second)
    }

    test("reaches the repositories that resolve a script classpath") {
        val project = ProjectBuilder.builder().build()
        val repository = project.buildscript.repositories.maven { url = project.uri("file:/script/") }
        val configuration = project.buildscript.configurations.detachedConfiguration()

        repositoriesOf(configuration.incoming) shouldContainExactly listOf(repository)
    }

    test("fails closed when a resolution keeps no configuration") {
        val dependencies = mockk<ResolvableDependencies>()
        every { dependencies.path } returns ":compileClasspath"

        val failure = shouldThrow<GradleException> { repositoriesOf(dependencies) }

        failure.message.orEmpty() shouldContain ":compileClasspath"
    }

    test("fails closed when a configuration keeps no resolver") {
        class Holder(val configuration: Any, delegate: ResolvableDependencies) : ResolvableDependencies by delegate

        val delegate = mockk<ResolvableDependencies>()
        every { delegate.path } returns ":runtimeClasspath"

        shouldThrow<GradleException> { repositoriesOf(Holder(Any(), delegate)) }
    }

    test("fails closed on a repository it cannot configure") {
        class Configuration(val resolver: ConfigurationResolver)

        class Holder(val configuration: Any, delegate: ResolvableDependencies) : ResolvableDependencies by delegate

        val resolver = mockk<ConfigurationResolver>()
        every { resolver.allRepositories } returns listOf(mockk<ResolutionAwareRepository>())
        val delegate = mockk<ResolvableDependencies>()
        every { delegate.path } returns ":runtimeClasspath"

        val failure = shouldThrow<GradleException> { repositoriesOf(Holder(Configuration(resolver), delegate)) }

        failure.message.orEmpty() shouldContain "cannot reach the repositories"
    }
})
