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

import com.davils.kreate.settings.local.isLocalTrustRule
import com.davils.kreate.settings.local.isLocalVersion
import com.davils.kreate.xml.UntrustedXml
import com.davils.kreate.xml.attributeValue
import com.davils.kreate.xml.child
import com.davils.kreate.xml.children
import com.davils.kxml.core.node.XmlNode
import java.util.regex.PatternSyntaxException

private const val ROOT_ELEMENT: String = "verification-metadata"
private const val CONFIGURATION_ELEMENT: String = "configuration"
private const val TRUSTED_ARTIFACTS_ELEMENT: String = "trusted-artifacts"
private const val TRUST_ELEMENT: String = "trust"
private const val COMPONENTS_ELEMENT: String = "components"
private const val COMPONENT_ELEMENT: String = "component"

private const val GROUP_ATTRIBUTE: String = "group"
private const val NAME_ATTRIBUTE: String = "name"
private const val VERSION_ATTRIBUTE: String = "version"
private const val FILE_ATTRIBUTE: String = "file"
private const val REGEX_ATTRIBUTE: String = "regex"
private const val REGEX_ENABLED: String = "true"

private const val NAMESPACE: String = "com.davils"
private const val NAMESPACE_PREFIX: String = "$NAMESPACE."
private const val NAMESPACE_MARKER: String = "davils"

private val SAMPLE_GROUPS: List<String> = listOf(NAMESPACE, "com.davils.kreate", "com.davils.kore")

private val SAMPLE_FILES: List<String> = listOf(
    "kreate-5.6.3.jar",
    "kreate-5.6.3.pom",
    "kreate-5.6.3.module",
    "kore-core-jvm-2.6.0.jar",
    "kore-core-2.6.0.klib",
    "kore-core-2.6.0-all.jar",
    "konnect-ipc-1.0.0-linux-x86_64.jar",
    "kreate-5.6.3.aar",
    "kreate-5.6.3.zip"
)

private const val EVERY_GROUP_REASON: String =
    "applies to every group, com.davils included. Restrict it with a group attribute."

private const val DAVILS_GROUP_REASON: String =
    "trusts com.davils artifacts beyond local builds."

private const val INVALID_PATTERN_REASON: String =
    "carries a pattern that is not a valid regular expression."

internal fun auditVerificationMetadata(bytes: ByteArray): List<TrustProblem> {
    val root = UntrustedXml.rootOf(bytes) ?: return listOf(TrustProblem.Unreadable)
    val isMetadata = root.name.local == ROOT_ELEMENT
    if (!isMetadata) return listOf(TrustProblem.Unreadable)

    val trusted = root.child(CONFIGURATION_ELEMENT)?.child(TRUSTED_ARTIFACTS_ELEMENT)
    val trustElements = trusted?.children(TRUST_ELEMENT).orEmpty()
    val entries = trustElements.map(::attributesOf)
    val ruleProblems = listOfNotNull(TrustProblem.RuleMissing.takeIf { entries.none(::isLocalTrustRule) })

    val exceptions = entries.filterNot(::isLocalTrustRule).mapNotNull(::exceptionOf)
    val checksums = localComponentsOf(root).map { component -> TrustProblem.LocalChecksums(component) }
    return ruleProblems + exceptions + checksums
}

private fun attributesOf(element: XmlNode.Element): Map<String, String> =
    element.attributes.associate { attribute -> attribute.name.local to attribute.value }

private fun exceptionOf(entry: Map<String, String>): TrustProblem? {
    val reason = try {
        exceptionReasonOf(entry)
    } catch (_: PatternSyntaxException) {
        INVALID_PATTERN_REASON
    }
    if (reason == null) return null
    return TrustProblem.BroaderException(rendered(entry), reason)
}

private fun exceptionReasonOf(entry: Map<String, String>): String? {
    val isRegex = entry[REGEX_ATTRIBUTE] == REGEX_ENABLED
    val group = entry[GROUP_ATTRIBUTE]
    if (group != null) return DAVILS_GROUP_REASON.takeIf { targetsNamespace(group, isRegex) }

    val file = entry[FILE_ATTRIBUTE] ?: return EVERY_GROUP_REASON
    val coversArtifacts = SAMPLE_FILES.any { sample -> matches(file, isRegex, sample) }
    return EVERY_GROUP_REASON.takeIf { coversArtifacts }
}

private fun targetsNamespace(group: String, isRegex: Boolean): Boolean {
    if (!isRegex) return group == NAMESPACE || group.startsWith(NAMESPACE_PREFIX)

    val mentionsNamespace = group.contains(NAMESPACE_MARKER, ignoreCase = true)
    return mentionsNamespace || SAMPLE_GROUPS.any { sample -> matches(group, isRegex = true, value = sample) }
}

private fun matches(pattern: String, isRegex: Boolean, value: String): Boolean {
    if (!isRegex) return pattern == value
    return Regex(pattern).matches(value)
}

private fun localComponentsOf(root: XmlNode.Element): List<String> {
    val section = root.child(COMPONENTS_ELEMENT)
    val components = section?.children(COMPONENT_ELEMENT).orEmpty()
    return components.mapNotNull(::localCoordinateOf)
}

private fun localCoordinateOf(component: XmlNode.Element): String? {
    val version = component.attributeValue(VERSION_ATTRIBUTE) ?: return null
    if (!isLocalVersion(version)) return null

    val group = component.attributeValue(GROUP_ATTRIBUTE).orEmpty()
    val name = component.attributeValue(NAME_ATTRIBUTE).orEmpty()
    return "$group:$name:$version"
}

private fun rendered(entry: Map<String, String>): String {
    val attributes = entry.entries.joinToString(" ") { (key, value) -> "$key=\"$value\"" }
    return "<$TRUST_ELEMENT $attributes/>"
}
