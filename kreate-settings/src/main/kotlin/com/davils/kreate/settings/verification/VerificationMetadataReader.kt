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

import com.davils.kreate.settings.InternalKreateApi
import com.davils.kreate.settings.local.escapedForMessage
import org.xml.sax.InputSource
import org.xml.sax.SAXException
import java.io.ByteArrayInputStream
import java.io.File
import java.io.IOException
import javax.xml.XMLConstants
import javax.xml.parsers.ParserConfigurationException
import javax.xml.parsers.SAXParser
import javax.xml.parsers.SAXParserFactory

private const val DISALLOW_DOCTYPE_FEATURE: String = "http://apache.org/xml/features/disallow-doctype-decl"

private const val EXTERNAL_GENERAL_ENTITIES_FEATURE: String =
    "http://xml.org/sax/features/external-general-entities"

private const val EXTERNAL_PARAMETER_ENTITIES_FEATURE: String =
    "http://xml.org/sax/features/external-parameter-entities"

private const val LOAD_EXTERNAL_DTD_FEATURE: String =
    "http://apache.org/xml/features/nonvalidating/load-external-dtd"

private const val UNREADABLE_FILE: String = "The file cannot be read"

/**
 * Reads dependency verification metadata the way Gradle reads it, and refuses whatever leaves room
 * for doubt.
 *
 * Gradle reads the file with namespaces off, matches elements by their full prefixed name, reads
 * `regex` with [java.lang.Boolean.parseBoolean] and honours a `<trust>` wherever it sits inside
 * `<trusted-artifacts>`. This reader matches that, and it refuses a prefixed element or attribute,
 * an element outside the structure Gradle writes, an unknown attribute on `<trust>`,
 * `<trusted-key>` or `<trusting>`, and a repeated `<configuration>`, `<components>` or section of
 * `<configuration>`, so that what Kreate checks is exactly what Gradle enforces. A document type
 * declaration is refused outright, and the parser runs with secure processing on. A file that is not
 * UTF-8, and a `<trust>` written with a character or entity reference, are refused as well, because
 * the pipeline removes the trust rule for local builds by its exact UTF-8 text.
 *
 * @param bytes The content of the file.
 * @return What Gradle reads, or why the file is refused or unreadable.
 * @since 5.7.0
 */
@InternalKreateApi
public fun readVerificationMetadata(bytes: ByteArray): VerificationMetadataReading {
    val rawProblem = rawTextProblemOf(bytes)
    if (rawProblem != null) return VerificationMetadataReading.Refused(rawProblem)

    val handler = VerificationMetadataHandler()
    val source = InputSource(ByteArrayInputStream(bytes))
    return try {
        secureParser().parse(source, handler)
        VerificationMetadataReading.Read(handler.document)
    } catch (exception: AmbiguousStructureException) {
        VerificationMetadataReading.Refused(exception.problem)
    } catch (exception: SAXException) {
        unreadable(exception)
    } catch (exception: IOException) {
        unreadable(exception)
    } catch (exception: ParserConfigurationException) {
        unreadable(exception)
    }
}

/**
 * Reads dependency verification metadata from a file, see [readVerificationMetadata].
 *
 * @param file The metadata file.
 * @return What Gradle reads, or why the file is refused or unreadable.
 * @since 5.7.0
 */
@InternalKreateApi
public fun readVerificationMetadata(file: File): VerificationMetadataReading {
    val bytes = try {
        file.readBytes()
    } catch (exception: IOException) {
        return unreadable(exception)
    }
    return readVerificationMetadata(bytes)
}

private fun secureParser(): SAXParser {
    val factory = SAXParserFactory.newInstance()
    factory.isNamespaceAware = false
    factory.isValidating = false
    factory.isXIncludeAware = false
    factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true)
    factory.setFeature(DISALLOW_DOCTYPE_FEATURE, true)
    factory.setFeature(EXTERNAL_GENERAL_ENTITIES_FEATURE, false)
    factory.setFeature(EXTERNAL_PARAMETER_ENTITIES_FEATURE, false)
    factory.setFeature(LOAD_EXTERNAL_DTD_FEATURE, false)
    return factory.newSAXParser()
}

private fun unreadable(exception: Exception): VerificationMetadataReading.Unreadable {
    val message = exception.message ?: UNREADABLE_FILE
    return VerificationMetadataReading.Unreadable(escapedForMessage(message))
}
