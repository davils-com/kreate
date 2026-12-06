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
package com.davils.kreate.settings.verification

internal object VerificationGrammar {
    const val ROOT: String = "verification-metadata"
    const val CONFIGURATION: String = "configuration"
    const val COMPONENTS: String = "components"
    const val VERIFY_METADATA: String = "verify-metadata"
    const val VERIFY_SIGNATURES: String = "verify-signatures"
    const val KEY_SERVERS: String = "key-servers"
    const val KEY_SERVER: String = "key-server"
    const val TRUSTED_ARTIFACTS: String = "trusted-artifacts"
    const val TRUST: String = "trust"
    const val IGNORED_KEYS: String = "ignored-keys"
    const val IGNORED_KEY: String = "ignored-key"
    const val TRUSTED_KEYS: String = "trusted-keys"
    const val TRUSTED_KEY: String = "trusted-key"
    const val TRUSTING: String = "trusting"
    const val KEYRING_FORMAT: String = "keyring-format"
    const val COMPONENT: String = "component"
    const val ARTIFACT: String = "artifact"
    const val PGP: String = "pgp"
    const val ALSO_TRUST: String = "also-trust"

    const val ID: String = "id"
    const val GROUP: String = "group"
    const val NAME: String = "name"
    const val VERSION: String = "version"
    const val FILE: String = "file"
    const val REGEX: String = "regex"
    const val REASON: String = "reason"
    const val ORIGIN: String = "origin"

    const val NAMESPACE_DECLARATION: String = "xmlns"
    const val NAMESPACE_DECLARATION_PREFIX: String = "xmlns:"
    const val SCHEMA_LOCATION: String = "xsi:schemaLocation"
    const val PREFIX_SEPARATOR: Char = ':'

    val CHECKSUMS: Set<String> = setOf("md5", "sha1", "sha256", "sha512")

    val CHILDREN: Map<String, Set<String>> = mapOf(
        ROOT to setOf(CONFIGURATION, COMPONENTS),
        CONFIGURATION to setOf(
            VERIFY_METADATA,
            VERIFY_SIGNATURES,
            KEY_SERVERS,
            TRUSTED_ARTIFACTS,
            IGNORED_KEYS,
            TRUSTED_KEYS,
            KEYRING_FORMAT
        ),
        KEY_SERVERS to setOf(KEY_SERVER),
        TRUSTED_ARTIFACTS to setOf(TRUST),
        IGNORED_KEYS to setOf(IGNORED_KEY),
        TRUSTED_KEYS to setOf(TRUSTED_KEY),
        TRUSTED_KEY to setOf(TRUSTING),
        COMPONENTS to setOf(COMPONENT),
        COMPONENT to setOf(ARTIFACT),
        ARTIFACT to CHECKSUMS + setOf(PGP, IGNORED_KEYS)
    ).plus(CHECKSUMS.associateWith { setOf(ALSO_TRUST) })

    val SINGLE_CHILDREN: Set<String> = setOf(CONFIGURATION, COMPONENTS) + CHILDREN.getValue(CONFIGURATION)

    val TRUST_ATTRIBUTES: Set<String> = setOf(GROUP, NAME, VERSION, FILE, REGEX, REASON)

    val TRUSTING_ATTRIBUTES: Set<String> = setOf(GROUP, NAME, VERSION, FILE, REGEX, ORIGIN, REASON)

    val TRUSTED_KEY_ATTRIBUTES: Set<String> = TRUSTING_ATTRIBUTES + ID

    val CLOSED_ATTRIBUTES: Map<String, Set<String>> = mapOf(
        TRUST to TRUST_ATTRIBUTES,
        TRUSTED_KEY to TRUSTED_KEY_ATTRIBUTES,
        TRUSTING to TRUSTING_ATTRIBUTES
    )

    val COORDINATE_ATTRIBUTES: List<String> = listOf(GROUP, NAME, VERSION, FILE)
}
