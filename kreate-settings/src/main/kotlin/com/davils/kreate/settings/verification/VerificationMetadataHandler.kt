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

import com.davils.kreate.settings.local.escapedForMessage
import com.davils.kreate.settings.verification.VerificationGrammar.ARTIFACT
import com.davils.kreate.settings.verification.VerificationGrammar.CHECKSUMS
import com.davils.kreate.settings.verification.VerificationGrammar.CHILDREN
import com.davils.kreate.settings.verification.VerificationGrammar.CLOSED_ATTRIBUTES
import com.davils.kreate.settings.verification.VerificationGrammar.COMPONENT
import com.davils.kreate.settings.verification.VerificationGrammar.COORDINATE_ATTRIBUTES
import com.davils.kreate.settings.verification.VerificationGrammar.GROUP
import com.davils.kreate.settings.verification.VerificationGrammar.ID
import com.davils.kreate.settings.verification.VerificationGrammar.IGNORED_KEY
import com.davils.kreate.settings.verification.VerificationGrammar.NAME
import com.davils.kreate.settings.verification.VerificationGrammar.NAMESPACE_DECLARATION
import com.davils.kreate.settings.verification.VerificationGrammar.NAMESPACE_DECLARATION_PREFIX
import com.davils.kreate.settings.verification.VerificationGrammar.PGP
import com.davils.kreate.settings.verification.VerificationGrammar.PREFIX_SEPARATOR
import com.davils.kreate.settings.verification.VerificationGrammar.ROOT
import com.davils.kreate.settings.verification.VerificationGrammar.SCHEMA_LOCATION
import com.davils.kreate.settings.verification.VerificationGrammar.SINGLE_CHILDREN
import com.davils.kreate.settings.verification.VerificationGrammar.TRUST
import com.davils.kreate.settings.verification.VerificationGrammar.TRUSTED_KEY
import com.davils.kreate.settings.verification.VerificationGrammar.TRUSTING
import com.davils.kreate.settings.verification.VerificationGrammar.VERIFY_METADATA
import com.davils.kreate.settings.verification.VerificationGrammar.VERIFY_SIGNATURES
import com.davils.kreate.settings.verification.VerificationGrammar.VERSION
import org.xml.sax.Attributes
import org.xml.sax.helpers.DefaultHandler

internal class VerificationMetadataHandler : DefaultHandler() {
    private val path: ArrayDeque<ElementFrame> = ArrayDeque()

    private val trustEntries: MutableList<TrustEntry> = mutableListOf()

    private val trustedKeys: MutableList<TrustedKeyEntry> = mutableListOf()

    private val components: MutableList<ComponentEntry> = mutableListOf()

    private val unsignedArtifacts: MutableList<String> = mutableListOf()

    private val checkedArtifacts: MutableList<String> = mutableListOf()

    private val componentIgnoredKeys: MutableList<String> = mutableListOf()

    private val ignoredKeys: MutableList<String> = mutableListOf()

    private var verifyMetadata: Boolean = true

    private var verifySignatures: Boolean = false

    private var trustedKeyId: String = ""

    private var component: Map<String, String> = emptyMap()

    private var artifact: String = ""

    private var artifactHasChecksum: Boolean = false

    private var artifactHasPgp: Boolean = false

    val document: VerificationMetadataDocument
        get() = VerificationMetadataDocument(
            verifyMetadata = verifyMetadata,
            verifySignatures = verifySignatures,
            trustEntries = trustEntries.toList(),
            trustedKeys = trustedKeys.toList(),
            components = components.toList(),
            ignoredKeys = ignoredKeys.toList()
        )

    override fun startElement(uri: String?, localName: String?, qName: String, attributes: Attributes) {
        val values = attributesOf(attributes)
        placeElement(qName)
        checkAttributes(qName, values)
        path.addLast(ElementFrame(qName))
        record(qName, values)
    }

    override fun endElement(uri: String?, localName: String?, qName: String) {
        val frame = path.removeLast()
        when (qName) {
            VERIFY_METADATA -> verifyMetadata = booleanOf(frame, verifyMetadata)
            VERIFY_SIGNATURES -> verifySignatures = booleanOf(frame, verifySignatures)
            ARTIFACT -> closeArtifact()
            COMPONENT -> closeComponent()
        }
    }

    override fun processingInstruction(target: String, data: String?) {
        refuse("The file contains the processing instruction <?${shown(target)}?>.")
    }

    override fun characters(characters: CharArray, start: Int, length: Int) {
        val frame = path.lastOrNull() ?: return
        val chunk = String(characters, start, length)
        frame.text.append(chunk)
        frame.lastChunk = chunk
    }

    private fun placeElement(name: String) {
        val parent = path.lastOrNull()
        if (parent == null) {
            if (name != ROOT) refuse("The root element is <${shown(name)}>, not <$ROOT>.")
            return
        }

        val allowed = CHILDREN[parent.name].orEmpty()
        if (name !in allowed) refuse("<${shown(name)}> is not expected inside <${parent.name}>.")

        val isRepeated = name in parent.children && name in SINGLE_CHILDREN
        if (isRepeated) refuse("<${parent.name}> contains more than one <$name>.")
        parent.children.add(name)
    }

    private fun checkAttributes(element: String, values: Map<String, String>) {
        val isRoot = element == ROOT
        values.keys.forEach { attribute -> checkAttribute(element, attribute, isRoot) }

        val closed = CLOSED_ATTRIBUTES[element] ?: return
        val unknown = values.keys.firstOrNull { attribute -> attribute !in closed } ?: return
        refuse("<$element> carries the unknown attribute ${shown(unknown)}.")
    }

    private fun checkAttribute(element: String, attribute: String, isRoot: Boolean) {
        if (isRoot && isRootAttribute(attribute)) return

        val isPrefixed = PREFIX_SEPARATOR in attribute || attribute == NAMESPACE_DECLARATION
        if (isPrefixed) refuse("<$element> carries the namespaced attribute ${shown(attribute)}.")
    }

    private fun isRootAttribute(attribute: String): Boolean {
        val declaresNamespace = attribute == NAMESPACE_DECLARATION
        val declaresPrefix = attribute.startsWith(NAMESPACE_DECLARATION_PREFIX)
        return declaresNamespace || declaresPrefix || attribute == SCHEMA_LOCATION
    }

    private fun record(element: String, values: Map<String, String>) {
        when (element) {
            TRUST -> trustEntries.add(TrustEntry(values))
            TRUSTED_KEY -> openTrustedKey(values)
            TRUSTING -> recordTrustedKey(values)
            COMPONENT -> openComponent(values)
            ARTIFACT -> openArtifact(values)
            PGP -> artifactHasPgp = true
            IGNORED_KEY -> recordIgnoredKey(values)
        }
        if (element in CHECKSUMS) artifactHasChecksum = true
    }

    private fun openTrustedKey(values: Map<String, String>) {
        trustedKeyId = required(TRUSTED_KEY, values, ID)
        recordTrustedKey(values)
    }

    private fun recordTrustedKey(values: Map<String, String>) {
        val coordinates = values.filterKeys { attribute -> attribute in COORDINATE_ATTRIBUTES }
        if (coordinates.isEmpty()) return
        trustedKeys.add(TrustedKeyEntry(trustedKeyId, values - ID))
    }

    private fun recordIgnoredKey(values: Map<String, String>) {
        val id = values[ID].orEmpty()
        val isInsideArtifact = path.any { frame -> frame.name == ARTIFACT }
        if (isInsideArtifact) {
            componentIgnoredKeys.add(id)
            return
        }
        ignoredKeys.add(id)
    }

    private fun openComponent(values: Map<String, String>) {
        listOf(GROUP, NAME, VERSION).forEach { attribute -> required(COMPONENT, values, attribute) }
        component = values
        unsignedArtifacts.clear()
        checkedArtifacts.clear()
        componentIgnoredKeys.clear()
    }

    private fun closeComponent() {
        val entry = ComponentEntry(
            group = component.getValue(GROUP),
            name = component.getValue(NAME),
            version = component.getValue(VERSION),
            unsignedArtifacts = unsignedArtifacts.toList(),
            checkedArtifacts = checkedArtifacts.toList(),
            ignoredKeys = componentIgnoredKeys.toList()
        )
        components.add(entry)
    }

    private fun openArtifact(values: Map<String, String>) {
        artifact = required(ARTIFACT, values, NAME)
        artifactHasChecksum = false
        artifactHasPgp = false
    }

    private fun closeArtifact() {
        val isUnsigned = artifactHasChecksum && !artifactHasPgp
        if (isUnsigned) unsignedArtifacts.add(artifact)
        val isChecked = artifactHasChecksum || artifactHasPgp
        if (isChecked) checkedArtifacts.add(artifact)
    }

    private fun required(element: String, values: Map<String, String>, attribute: String): String =
        values[attribute] ?: refuse("<$element> has no $attribute attribute.")

    private fun booleanOf(frame: ElementFrame, absent: Boolean): Boolean {
        val last = frame.lastChunk ?: return absent
        val whole = frame.text.toString()
        return whole.toBoolean() && last.toBoolean()
    }

    private fun attributesOf(attributes: Attributes): Map<String, String> =
        (0 until attributes.length).associate { index -> attributes.getQName(index) to attributes.getValue(index) }

    private fun shown(value: String): String = escapedForMessage(value)

    private fun refuse(problem: String): Nothing = throw AmbiguousStructureException(problem)
}
