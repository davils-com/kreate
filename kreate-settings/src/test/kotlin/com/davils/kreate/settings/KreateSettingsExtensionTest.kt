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

package com.davils.kreate.settings

import com.davils.kreate.settings.wiring.LocalModeState
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.engine.spec.tempdir
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.types.shouldBeSameInstanceAs
import io.mockk.every
import io.mockk.mockk
import org.gradle.api.artifacts.dsl.RepositoryHandler
import org.gradle.api.artifacts.repositories.MavenArtifactRepository
import org.gradle.testfixtures.ProjectBuilder

class KreateSettingsExtensionTest : FunSpec({

    val workspace = tempdir()

    fun extension(): KreateSettingsExtension {
        val builder = ProjectBuilder.builder()
        val project = builder.withProjectDir(workspace).build()
        return project.objects.newInstance(KreateSettingsExtension::class.java)
    }

    test("declares the local repository through the state of the settings plugin") {
        val repositories = mockk<RepositoryHandler>()
        val repository = mockk<MavenArtifactRepository>()
        val state = mockk<LocalModeState>()
        every { state.declare(repositories) } returns repository
        val attached = extension()
        attached.state = state

        attached.localRepository(repositories) shouldBeSameInstanceAs repository
    }

    test("refuses to declare anything on an extension the plugin did not register") {
        val failure = shouldThrow<IllegalStateException> { extension().localRepository(mockk()) }

        failure.message.orEmpty() shouldContain "com.davils.kreate.settings"
    }
})
