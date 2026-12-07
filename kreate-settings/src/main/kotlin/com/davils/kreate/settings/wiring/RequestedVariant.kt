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

import org.gradle.api.Action
import org.gradle.api.artifacts.VariantSelectionDetails
import org.gradle.api.artifacts.component.ComponentSelector
import org.gradle.api.attributes.Attribute
import org.gradle.api.attributes.AttributeContainer

private const val COORDINATE_SEPARATOR: Char = ':'

internal class RequestedVariant(private val requested: ComponentSelector) : Action<VariantSelectionDetails> {
    override fun execute(details: VariantSelectionDetails) {
        val source = requested.attributes
        details.attributes { source.keySet().forEach { key -> copyAttribute(key, source, this) } }

        val capabilities = requested.requestedCapabilities.map { capability ->
            "${capability.group}$COORDINATE_SEPARATOR${capability.name}"
        }
        if (capabilities.isEmpty()) return

        details.capabilities { capabilities.forEach { capability -> requireCapability(capability) } }
    }
}

private fun <T : Any> copyAttribute(key: Attribute<T>, source: AttributeContainer, target: AttributeContainer) {
    val value = source.getAttribute(key) ?: return
    target.attribute(key, value)
}
