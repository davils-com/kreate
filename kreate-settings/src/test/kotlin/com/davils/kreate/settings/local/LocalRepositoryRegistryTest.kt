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
package com.davils.kreate.settings.local

import com.davils.kreate.settings.FakeSettings
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.mockk.every
import io.mockk.mockk
import org.gradle.api.plugins.ExtensionAware

class LocalRepositoryRegistryTest : FunSpec({

    test("knows the exact object it recorded") {
        val declared = Any()

        LocalRepositoryRegistry.register(declared)

        LocalRepositoryRegistry.isDeclared(declared) shouldBe true
    }

    test("does not know another object") {
        LocalRepositoryRegistry.register(Any())

        LocalRepositoryRegistry.isDeclared(Any()) shouldBe false
    }

    test("knows a repository marked by another copy of the registry") {
        val extensions = FakeSettings.fakeExtensions()
        val declared = mockk<ExtensionAware>()
        every { declared.extensions } returns extensions
        val seenElsewhere = mockk<ExtensionAware>()
        every { seenElsewhere.extensions } returns extensions

        LocalRepositoryRegistry.register(declared)

        LocalRepositoryRegistry.isDeclared(seenElsewhere) shouldBe true
    }

    test("does not know an unmarked repository") {
        val repository = mockk<ExtensionAware>()
        every { repository.extensions } returns FakeSettings.fakeExtensions()

        LocalRepositoryRegistry.isDeclared(repository) shouldBe false
    }
})
