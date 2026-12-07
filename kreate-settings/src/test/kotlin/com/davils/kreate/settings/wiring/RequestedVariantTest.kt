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
import io.kotest.matchers.collections.shouldContainExactly
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import org.gradle.api.Action
import org.gradle.api.artifacts.ModuleDependencyCapabilitiesHandler
import org.gradle.api.artifacts.VariantSelectionDetails
import org.gradle.api.artifacts.component.ComponentSelector
import org.gradle.api.attributes.Attribute
import org.gradle.api.attributes.AttributeContainer
import org.gradle.api.capabilities.Capability

private val CATEGORY: Attribute<String> = Attribute.of("org.gradle.category", String::class.java)

class RequestedVariantTest : FunSpec({

    fun capability(group: String, name: String): Capability {
        val capability = mockk<Capability>()
        every { capability.group } returns group
        every { capability.name } returns name
        every { capability.version } returns null
        return capability
    }

    fun requested(attributes: Map<Attribute<String>, String>, capabilities: List<Capability>): ComponentSelector {
        val container = mockk<AttributeContainer>()
        every { container.keySet() } returns attributes.keys
        attributes.forEach { (key, value) -> every { container.getAttribute(key) } returns value }
        val requested = mockk<ComponentSelector>()
        every { requested.attributes } returns container
        every { requested.requestedCapabilities } returns capabilities
        return requested
    }

    fun copiedAttributes(details: VariantSelectionDetails): AttributeContainer {
        val action = slot<Action<in AttributeContainer>>()
        verify { details.attributes(capture(action)) }
        val target = mockk<AttributeContainer>(relaxed = true)
        action.captured.execute(target)
        return target
    }

    context("the variant of a substituted module") {

        test("keeps every attribute the dependency requested, such as a platform") {
            val details = mockk<VariantSelectionDetails>(relaxed = true)

            RequestedVariant(requested(mapOf(CATEGORY to "platform"), emptyList())).execute(details)

            val copied = copiedAttributes(details)
            verify { copied.attribute(CATEGORY, "platform") }
            verify(exactly = 0) { details.capabilities(any()) }
        }

        test("keeps every capability the dependency requested, such as its test fixtures") {
            val details = mockk<VariantSelectionDetails>(relaxed = true)
            val fixtures = capability("com.example", "used-test-fixtures")

            RequestedVariant(requested(emptyMap(), listOf(fixtures))).execute(details)

            val action = slot<Action<in ModuleDependencyCapabilitiesHandler>>()
            verify { details.capabilities(capture(action)) }
            val required = mutableListOf<Any>()
            val handler = mockk<ModuleDependencyCapabilitiesHandler>()
            every { handler.requireCapability(capture(required)) } returns Unit
            action.captured.execute(handler)
            required shouldContainExactly listOf("com.example:used-test-fixtures")
        }

        test("asks for nothing more than a plain dependency did") {
            val details = mockk<VariantSelectionDetails>(relaxed = true)

            RequestedVariant(requested(emptyMap(), emptyList())).execute(details)

            val copied = copiedAttributes(details)
            verify(exactly = 0) { copied.attribute(any<Attribute<String>>(), any()) }
            verify(exactly = 0) { details.capabilities(any()) }
        }
    }
})
