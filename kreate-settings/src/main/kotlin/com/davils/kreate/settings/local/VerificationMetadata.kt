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
import org.gradle.api.logging.Logger
import org.gradle.api.logging.Logging
import org.w3c.dom.Element
import org.w3c.dom.Node
import org.xml.sax.SAXException
import java.io.File
import java.io.IOException
import javax.xml.parsers.ParserConfigurationException

private const val TRUSTED_ARTIFACTS_ELEMENT: String = "trusted-artifacts"

private const val TRUST_ELEMENT: String = "trust"

private const val ANY_NAMESPACE: String = "*"

private val logger: Logger = Logging.getLogger(LocalTrustRuleState::class.java)

/**
 * Reads whether [metadata] carries the trust rule that admits local builds.
 *
 * The settings plugin reads the file with the JDK parser, refusing any `DOCTYPE`, because it must
 * not carry an XML library of its own into the settings class loader of every consuming build.
 * The full check, which also rejects every broader exception, runs in the project plugin.
 *
 * @param metadata The `verification-metadata.xml` of a build.
 * @return The state of the rule.
 * @since 5.7.0
 */
@InternalKreateApi
public fun localTrustRuleStateOf(metadata: File): LocalTrustRuleState {
    if (!metadata.isFile) return LocalTrustRuleState.NO_METADATA

    val entries = trustEntriesOrNull(metadata) ?: return LocalTrustRuleState.UNREADABLE
    val hasRule = entries.any(::isLocalTrustRule)
    if (hasRule) return LocalTrustRuleState.PRESENT
    return LocalTrustRuleState.MISSING
}

private fun trustEntriesOrNull(metadata: File): List<Map<String, String>>? =
    try {
        trustEntriesOf(metadata)
    } catch (exception: IOException) {
        unreadable(metadata, exception)
    } catch (exception: SAXException) {
        unreadable(metadata, exception)
    } catch (exception: ParserConfigurationException) {
        unreadable(metadata, exception)
    }

private fun unreadable(metadata: File, cause: Exception): List<Map<String, String>>? {
    logger.info("Kreate cannot read the dependency verification metadata $metadata.", cause)
    return null
}

private fun trustEntriesOf(metadata: File): List<Map<String, String>> {
    val document = entityFreeDocumentBuilder().parse(metadata)
    val nodes = document.getElementsByTagNameNS(ANY_NAMESPACE, TRUST_ELEMENT)
    val elements = (0 until nodes.length).mapNotNull { index -> nodes.item(index) as? Element }
    val trusted = elements.filter { element -> element.parentNode.isTrustedArtifacts() }
    return trusted.map(::attributesOf)
}

private fun Node?.isTrustedArtifacts(): Boolean = this?.localName == TRUSTED_ARTIFACTS_ELEMENT

private fun attributesOf(element: Element): Map<String, String> {
    val attributes = element.attributes
    val nodes = (0 until attributes.length).map { index -> attributes.item(index) }
    return nodes.associate { node -> (node.localName ?: node.nodeName) to node.nodeValue }
}
