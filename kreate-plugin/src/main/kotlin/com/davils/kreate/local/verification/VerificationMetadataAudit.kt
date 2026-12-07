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
package com.davils.kreate.local.verification

import com.davils.kreate.settings.local.LOCAL_VERSION_SUFFIX
import com.davils.kreate.settings.local.TRUST_RULE_XML
import com.davils.kreate.settings.local.escapedForMessage
import com.davils.kreate.settings.local.isLocalTrustRule
import com.davils.kreate.settings.local.isLocalTrustRuleVariant
import com.davils.kreate.settings.local.ruleStrippingProblemOf
import com.davils.kreate.settings.verification.ComponentEntry
import com.davils.kreate.settings.verification.TrustEntry
import com.davils.kreate.settings.verification.TrustedKeyEntry
import com.davils.kreate.settings.verification.VerificationMetadataDocument
import com.davils.kreate.settings.verification.VerificationMetadataReading
import com.davils.kreate.settings.verification.isDavilsGroup
import com.davils.kreate.settings.verification.mayMatchDavils
import com.davils.kreate.settings.verification.readVerificationMetadata

private const val TRUST_ELEMENT: String = "trust"

private const val TRUSTED_KEY_ELEMENT: String = "trusted-key"

private const val VERIFY_METADATA_ELEMENT: String = "verify-metadata"

private const val VERIFY_SIGNATURES_ELEMENT: String = "verify-signatures"

private const val LOCAL_MARKER: String = "-local-"

private const val STRICT_MODE: String = "strict"

private const val LONG_ID_LENGTH: Int = 16

private const val CONFIGURATION_LOCATION: String = "<configuration>"

private val FINGERPRINT: Regex = Regex("[0-9A-Fa-f]{40}")

private const val ARTIFACT_SEPARATOR: String = ", "

private const val EVERY_GROUP_REASON: String =
    "applies to every group, com.davils included. Restrict it with a literal group outside com.davils."

private const val DAVILS_GROUP_REASON: String =
    "may match com.davils artifacts beyond local builds. Its group has to be a literal outside com.davils, " +
        "or start with one."

internal fun auditVerificationMetadata(bytes: ByteArray, context: TrustCheckContext): List<TrustProblem> =
    when (val reading = readVerificationMetadata(bytes)) {
        is VerificationMetadataReading.Unreadable -> listOf(TrustProblem.Unreadable(reading.problem))
        is VerificationMetadataReading.Refused -> listOf(TrustProblem.Ambiguous(reading.problem))
        is VerificationMetadataReading.Read -> auditDocument(reading.document, bytes, context)
    }

private fun auditDocument(
    document: VerificationMetadataDocument,
    bytes: ByteArray,
    context: TrustCheckContext
): List<TrustProblem> {
    val hasRule = document.trustEntries.any(::isLocalTrustRule)
    val hasVariant = document.trustEntries.any(::isLocalTrustRuleVariant)
    val isAdopted = hasRule || hasVariant || context.settingsPluginApplied

    val missing = listOfNotNull(TrustProblem.RuleMissing.takeIf { !hasRule && context.localModeActive })
    val always = missing + ruleTextProblemsOf(document, bytes)
    if (!isAdopted) return always
    return always + policyProblemsOf(document, context)
}

private fun ruleTextProblemsOf(
    document: VerificationMetadataDocument,
    bytes: ByteArray
): List<TrustProblem> {
    val variants = document.trustEntries.filter(::isLocalTrustRuleVariant)
    val variantProblems = variants.map { entry ->
        TrustProblem.RuleVariant(rendered(TRUST_ELEMENT, entry.attributes))
    }
    val localComponents = document.components.filter { component -> LOCAL_MARKER in component.version }
    val componentProblems = localComponents.map { component -> TrustProblem.LocalChecksums(coordinateOf(component)) }

    val stripping = ruleStrippingProblemOf(bytes, document)
    val notStrippable = listOfNotNull(stripping?.let { problem -> TrustProblem.RuleNotStrippable(problem) })

    val explained: List<TrustProblem> = buildList {
        addAll(variantProblems)
        addAll(componentProblems)
        addAll(notStrippable)
    }
    val remaining = String(bytes, Charsets.UTF_8).replace(TRUST_RULE_XML, "")
    val isStray = LOCAL_VERSION_SUFFIX in remaining && explained.isEmpty()
    return explained + listOfNotNull(TrustProblem.StrayLocalText.takeIf { isStray })
}

private fun policyProblemsOf(document: VerificationMetadataDocument, context: TrustCheckContext): List<TrustProblem> {
    val exceptions = document.trustEntries.mapNotNull(::exceptionOf)
    val switches = switchProblemsOf(document)
    val components = document.components.mapNotNull(::davilsComponentOf)
    val general: List<TrustProblem> = buildList {
        addAll(exceptions)
        addAll(switches)
        addAll(components)
        addAll(modeProblemsOf(context))
    }

    val fingerprint = context.davilsKeyFingerprint
    if (!isFingerprint(fingerprint)) return general + TrustProblem.InvalidFingerprint(escapedForMessage(fingerprint))

    val keys = document.trustedKeys.mapNotNull { key -> foreignKeyOf(key, fingerprint) }
    return buildList {
        addAll(general)
        addAll(keys)
        addAll(ignoredSigningKeysOf(document, fingerprint))
    }
}

private fun isFingerprint(value: String): Boolean = FINGERPRINT.matches(value)

private fun ignoredSigningKeysOf(document: VerificationMetadataDocument, fingerprint: String): List<TrustProblem> {
    val global = document.ignoredKeys.filter { id -> namesKey(id, fingerprint) }
    val globalProblems = global.map { id -> ignoredKeyProblem(CONFIGURATION_LOCATION, id) }
    val perComponent = document.components.flatMap { component ->
        val ignoring = component.ignoredKeys.filter { id -> namesKey(id, fingerprint) }
        ignoring.map { id -> ignoredKeyProblem("The component ${coordinateOf(component)}", id) }
    }
    return globalProblems + perComponent
}

private fun ignoredKeyProblem(location: String, id: String): TrustProblem =
    TrustProblem.IgnoredSigningKey(location, escapedForMessage(id))

private fun namesKey(id: String, fingerprint: String): Boolean {
    val trimmed = id.trim()
    return trimmed.isNotEmpty() && fingerprint.endsWith(trimmed, ignoreCase = true)
}

private fun exceptionOf(entry: TrustEntry): TrustProblem? {
    val isAccepted = isLocalTrustRule(entry) || isLocalTrustRuleVariant(entry) || isSafeTrustForm(entry)
    if (isAccepted) return null

    val reason = exceptionReasonOf(entry) ?: return null
    return TrustProblem.BroaderException(rendered(TRUST_ELEMENT, entry.attributes), reason)
}

private fun exceptionReasonOf(entry: TrustEntry): String? {
    if (entry.group == null) return EVERY_GROUP_REASON

    val mayMatch = mayMatchDavils(entry.group, entry.isRegex)
    return DAVILS_GROUP_REASON.takeIf { mayMatch }
}

private fun switchProblemsOf(document: VerificationMetadataDocument): List<TrustProblem> {
    val metadata = TrustProblem.VerificationOff(VERIFY_METADATA_ELEMENT).takeIf { !document.verifyMetadata }
    val signatures = TrustProblem.VerificationOff(VERIFY_SIGNATURES_ELEMENT).takeIf { !document.verifySignatures }
    return listOfNotNull(metadata, signatures)
}

private fun foreignKeyOf(key: TrustedKeyEntry, fingerprint: String): TrustProblem? {
    val covers = mayMatchDavils(key.group, key.isRegex)
    val isDavilsKey = key.id.equals(fingerprint, ignoreCase = true)
    if (!covers || isDavilsKey) return null

    val attributes = mapOf("id" to key.id) + key.attributes
    val entry = rendered(TRUSTED_KEY_ELEMENT, attributes)
    val isLongId = key.id.length == LONG_ID_LENGTH && fingerprint.endsWith(key.id, ignoreCase = true)
    if (isLongId) return TrustProblem.ShortKeyId(entry, fingerprint)
    return TrustProblem.ForeignKey(entry, fingerprint)
}

private fun davilsComponentOf(component: ComponentEntry): TrustProblem? {
    val isLocalBuild = LOCAL_MARKER in component.version
    val isChecked = isDavilsGroup(component.group) && !isLocalBuild && component.checkedArtifacts.isNotEmpty()
    if (!isChecked) return null

    val artifacts = component.checkedArtifacts.joinToString(ARTIFACT_SEPARATOR, transform = ::escapedForMessage)
    return TrustProblem.DavilsComponent(coordinateOf(component), artifacts)
}

private fun modeProblemsOf(context: TrustCheckContext): List<TrustProblem> {
    val committed = context.committedVerificationMode?.trim()
    val isLenient = committed != null && !committed.equals(STRICT_MODE, ignoreCase = true)
    val shown = escapedForMessage(committed.orEmpty())
    val property = TrustProblem.LenientProperty(shown).takeIf { isLenient }

    val mode = context.effectiveVerificationMode
    val isStrict = mode.equals(STRICT_MODE, ignoreCase = true)
    val ci = TrustProblem.NotStrictInCi(mode).takeIf { context.continuousIntegration && !isStrict }
    return listOfNotNull(property, ci)
}

private fun coordinateOf(component: ComponentEntry): String =
    escapedForMessage("${component.group}:${component.name}:${component.version}")

private fun rendered(element: String, attributes: Map<String, String>): String {
    val rendered = attributes.entries.joinToString(" ") { (key, value) ->
        "${escapedForMessage(key)}=\"${escapedForMessage(value)}\""
    }
    return "<$element $rendered/>"
}
