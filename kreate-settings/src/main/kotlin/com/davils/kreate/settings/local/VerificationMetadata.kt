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

import com.davils.kreate.settings.InternalKreateApi
import com.davils.kreate.settings.verification.VerificationMetadataReading
import com.davils.kreate.settings.verification.readVerificationMetadata
import java.io.File
import java.io.IOException

private const val UNREADABLE_FILE: String = "the file cannot be read"

/**
 * Reads whether a build's dependency verification metadata admits local builds.
 *
 * The file is read with [readVerificationMetadata], exactly as the trust check of the project plugin
 * reads it, so the two can never disagree.
 *
 * @param metadata The `gradle/verification-metadata.xml` of the build.
 * @return The state of the trust rule.
 * @since 5.7.0
 */
@InternalKreateApi
public fun localTrustRuleStateOf(metadata: File): LocalTrustRuleState {
    if (!metadata.isFile) return LocalTrustRuleState.NO_METADATA

    val bytes = metadataBytesOf(metadata) ?: return LocalTrustRuleState.UNREADABLE
    val reading = readVerificationMetadata(bytes)
    return when (reading) {
        is VerificationMetadataReading.Unreadable -> LocalTrustRuleState.UNREADABLE
        is VerificationMetadataReading.Refused -> LocalTrustRuleState.AMBIGUOUS
        is VerificationMetadataReading.Read -> ruleStateOf(bytes, reading)
    }
}

/**
 * Describes why a build's dependency verification metadata is refused or unreadable.
 *
 * @param metadata The `gradle/verification-metadata.xml` of the build.
 * @return The problem with control characters escaped, or `null` when the file is read and removing
 * the trust rule by its exact text is safe.
 * @since 5.7.0
 */
@InternalKreateApi
public fun verificationMetadataProblemOf(metadata: File): String? {
    val bytes = metadataBytesOf(metadata) ?: return UNREADABLE_FILE
    val reading = readVerificationMetadata(bytes)
    return when (reading) {
        is VerificationMetadataReading.Unreadable -> reading.problem
        is VerificationMetadataReading.Refused -> reading.problem
        is VerificationMetadataReading.Read -> ruleStrippingProblemOf(bytes, reading.document)
    }
}

private fun metadataBytesOf(metadata: File): ByteArray? = try {
    metadata.readBytes()
} catch (ignored: IOException) {
    null
}

private fun ruleStateOf(bytes: ByteArray, reading: VerificationMetadataReading.Read): LocalTrustRuleState {
    val isStrippable = ruleStrippingProblemOf(bytes, reading.document) == null
    if (!isStrippable) return LocalTrustRuleState.NOT_STRIPPABLE

    val entries = reading.document.trustEntries
    if (entries.any(::isLocalTrustRule)) return LocalTrustRuleState.PRESENT
    if (entries.any(::isLocalTrustRuleVariant)) return LocalTrustRuleState.VARIANT
    return LocalTrustRuleState.MISSING
}
