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

package com.davils.kreate.publish.wiring

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.string.shouldContain
import io.mockk.every
import io.mockk.mockk
import org.gradle.api.GradleException
import org.gradle.api.Task
import org.gradle.api.provider.Provider

class LocalVersionUploadRefusalTest : FunSpec({

    fun providerOf(value: String): Provider<String> {
        val provider = mockk<Provider<String>>()
        every { provider.get() } returns value
        return provider
    }

    fun refusal(coordinate: String) = LocalVersionUploadRefusal(providerOf(coordinate), providerOf("DavilsSnapshots"))

    test("lets a release and a plain snapshot through") {
        refusal("com.davils:kore-core:3.1.0").execute(mockk<Task>())
        refusal("com.davils:kore-core:3.1.0-SNAPSHOT").execute(mockk<Task>())
    }

    test("refuses to upload a local build") {
        val failure = shouldThrow<GradleException> {
            refusal("com.davils:kore-core:3.1.0-local-SNAPSHOT").execute(mockk<Task>())
        }

        val message = failure.message.orEmpty()
        message shouldContain "Refusing to publish com.davils:kore-core:3.1.0-local-SNAPSHOT to the repository"
        message shouldContain "'DavilsSnapshots'"
        message shouldContain "-Pkreate.local.publish=true"
    }

    test("refuses any version that carries -local, in any case") {
        shouldThrow<GradleException> { refusal("com.davils:kore-core:3.1.0-local").execute(mockk<Task>()) }
        shouldThrow<GradleException> { refusal("com.davils:kore-core:3.1.0-LOCAL-SNAPSHOT").execute(mockk<Task>()) }
    }

    test("escapes control characters of the coordinate it echoes") {
        val failure = shouldThrow<GradleException> {
            refusal("com.davils:kore\u001B[2J:3.1.0-local-SNAPSHOT").execute(mockk<Task>())
        }

        failure.message.orEmpty() shouldContain "kore\\u001B[2J"
    }
})
