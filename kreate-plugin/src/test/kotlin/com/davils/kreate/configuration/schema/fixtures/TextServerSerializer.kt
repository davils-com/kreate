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

package com.davils.kreate.configuration.schema.fixtures

import kotlinx.serialization.KSerializer
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.descriptors.buildClassSerialDescriptor
import kotlinx.serialization.descriptors.element
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.encoding.decodeStructure
import kotlinx.serialization.encoding.encodeStructure

private const val PORT_INDEX: Int = 0

object TextServerSerializer : KSerializer<TextServer> {
    override val descriptor: SerialDescriptor = buildClassSerialDescriptor("com.example.Server") {
        element<String>("port")
    }

    override fun serialize(encoder: Encoder, value: TextServer) {
        encoder.encodeStructure(descriptor) { encodeStringElement(descriptor, PORT_INDEX, value.port) }
    }

    override fun deserialize(decoder: Decoder): TextServer = decoder.decodeStructure(descriptor) {
        decodeElementIndex(descriptor)
        TextServer(decodeStringElement(descriptor, PORT_INDEX))
    }
}
