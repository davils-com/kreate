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

import io.kotest.core.spec.style.FunSpec
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import org.gradle.api.Action
import org.gradle.api.artifacts.repositories.ArtifactRepository
import org.gradle.api.artifacts.repositories.RepositoryContentDescriptor

class RemoteRepositoryExclusionTest : FunSpec({

    fun state(declaring: Boolean): LocalModeState {
        val state = mockk<LocalModeState>()
        every { state.isDeclaringLocalRepository } returns declaring
        return state
    }

    test("excludes every version ending in -local-SNAPSHOT from a repository") {
        val repository = mockk<ArtifactRepository>()
        val captured = slot<Action<in RepositoryContentDescriptor>>()
        every { repository.content(capture(captured)) } returns Unit

        RemoteRepositoryExclusion(state(declaring = false)).execute(repository)

        val descriptor = mockk<RepositoryContentDescriptor>(relaxed = true)
        captured.captured.execute(descriptor)
        verify { descriptor.excludeVersionByRegex(".*", ".*", ".*-local-SNAPSHOT") }
    }

    test("leaves the local repository alone while it is being declared") {
        val repository = mockk<ArtifactRepository>()

        RemoteRepositoryExclusion(state(declaring = true)).execute(repository)

        verify(exactly = 0) { repository.content(any()) }
    }
})
