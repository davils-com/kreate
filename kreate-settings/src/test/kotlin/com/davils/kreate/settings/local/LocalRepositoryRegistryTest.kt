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
import com.davils.kreate.settings.secondCopyOf
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.mockk.every
import io.mockk.mockk
import org.gradle.api.artifacts.repositories.MavenArtifactRepository
import org.gradle.api.plugins.ExtensionAware
import java.net.URI
import java.util.function.Predicate

private const val MARK: String = "com.davils.kreate.localRepository"

class LocalRepositoryRegistryTest : FunSpec({

    fun repository(location: String = "file:/m2/"): MavenArtifactRepository {
        val repository = mockk<MavenArtifactRepository>(moreInterfaces = arrayOf(ExtensionAware::class))
        val extensions = FakeSettings.fakeExtensions()
        every { (repository as ExtensionAware).extensions } returns extensions
        var url = URI(location)
        every { repository.url } answers { url }
        every { repository.setUrl(any<URI>()) } answers { url = firstArg() }
        return repository
    }

    fun registerInSecondCopy(repository: MavenArtifactRepository) {
        val copy = secondCopyOf(LocalRepositoryRegistry::class.java)
        val registry = copy.getField("INSTANCE").get(null)
        copy.getMethod("register", MavenArtifactRepository::class.java).invoke(registry, repository)
    }

    fun markOf(repository: MavenArtifactRepository, value: Any) {
        (repository as ExtensionAware).extensions.extraProperties.set(MARK, value)
    }

    test("knows the exact repository it recorded") {
        val declared = repository()

        LocalRepositoryRegistry.register(declared)

        LocalRepositoryRegistry.isDeclared(declared) shouldBe true
    }

    test("does not know another repository at the same location") {
        LocalRepositoryRegistry.register(repository())

        LocalRepositoryRegistry.isDeclared(repository()) shouldBe false
        LocalRepositoryRegistry.isDeclared(Any()) shouldBe false
    }

    test("forgets a recorded repository once it points elsewhere") {
        val declared = repository()
        LocalRepositoryRegistry.register(declared)

        declared.setUrl(URI("https://example.com/repository/"))

        LocalRepositoryRegistry.isDeclared(declared) shouldBe false
    }

    test("knows a repository another copy of the registry recorded") {
        val declared = repository()

        registerInSecondCopy(declared)

        LocalRepositoryRegistry.isDeclared(declared) shouldBe true
    }

    test("does not know a repository another copy recorded once it points elsewhere") {
        val declared = repository()
        registerInSecondCopy(declared)

        declared.setUrl(URI("https://example.com/repository/"))

        LocalRepositoryRegistry.isDeclared(declared) shouldBe false
    }

    test("exempts nothing for a value merely set on a repository") {
        val values = listOf(true, false, "yes", Predicate<Any> { true })

        values.forEach { value ->
            val forged = repository("https://example.com/repository/")
            markOf(forged, value)

            LocalRepositoryRegistry.isDeclared(forged) shouldBe false
        }
    }

    test("exempts nothing for the mark of the local repository copied onto another") {
        val declared = repository()
        LocalRepositoryRegistry.register(declared)
        val forged = repository("https://example.com/repository/")

        markOf(forged, (declared as ExtensionAware).extensions.extraProperties.get(MARK) as Any)

        LocalRepositoryRegistry.isDeclared(forged) shouldBe false
    }

    test("knows a repository it declared that was pointed elsewhere afterwards") {
        val declared = repository()
        LocalRepositoryRegistry.register(declared)

        LocalRepositoryRegistry.isRelocated(declared) shouldBe false
        declared.setUrl(URI("https://example.com/repository/"))
        LocalRepositoryRegistry.isRelocated(declared) shouldBe true
    }

    test("knows a repository another copy declared that was pointed elsewhere afterwards") {
        val declared = repository()
        registerInSecondCopy(declared)

        declared.setUrl(URI("https://example.com/repository/"))

        LocalRepositoryRegistry.isRelocated(declared) shouldBe true
    }

    test("does not call a repository it never declared relocated") {
        LocalRepositoryRegistry.isRelocated(repository()) shouldBe false
        LocalRepositoryRegistry.isRelocated(Any()) shouldBe false
    }
})
