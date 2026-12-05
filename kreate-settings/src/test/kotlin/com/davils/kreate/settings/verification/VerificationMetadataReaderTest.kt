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

import io.kotest.core.spec.style.FunSpec
import io.kotest.engine.spec.tempdir
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.types.shouldBeInstanceOf
import java.io.File

private const val RULE: String =
    """<trust group="^com[.]davils(${'$'}|([.].*))" version=".*-local-SNAPSHOT" regex="true" reason="r"/>"""

private const val NAMESPACE_A: String = """xmlns:a="urn:a""""

class VerificationMetadataReaderTest : FunSpec({

    fun document(configuration: String, components: String = "<components/>", root: String = ""): String =
        """
            |<?xml version="1.0" encoding="UTF-8"?>
            |<verification-metadata xmlns="https://schema.gradle.org/dependency-verification" $root>
            |   <configuration>
            |      $configuration
            |   </configuration>
            |   $components
            |</verification-metadata>
        """.trimMargin()

    fun read(content: String): VerificationMetadataReading = readVerificationMetadata(content.toByteArray())

    fun parsed(content: String): VerificationMetadataDocument =
        read(content).shouldBeInstanceOf<VerificationMetadataReading.Read>().document

    fun refused(content: String): String {
        val refusal = read(content).shouldBeInstanceOf<VerificationMetadataReading.Refused>()
        return refusal.problem
    }

    fun trusted(entries: String): String = document("<trusted-artifacts>$entries</trusted-artifacts>")

    context("a file Gradle wrote") {

        test("is read with the namespace and schema attributes on its root") {
            val schema = """xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance" """ +
                """xsi:schemaLocation="https://schema.gradle.org/dependency-verification x.xsd""""

            val read = parsed(document("<trusted-artifacts>$RULE</trusted-artifacts>", root = schema))

            read.trustEntries.single().attributes["version"] shouldBe ".*-local-SNAPSHOT"
        }

        test("reads the defaults Gradle applies when the switches are absent") {
            val read = parsed(document(""))

            read.verifyMetadata shouldBe true
            read.verifySignatures shouldBe false
        }

        test("reads the switches as Gradle does, case-insensitively and without trimming") {
            val switches = "<verify-metadata>FALSE</verify-metadata><verify-signatures>True</verify-signatures>"
            val read = parsed(document(switches))
            val padded = parsed(document("<verify-signatures> true </verify-signatures>"))

            read.verifyMetadata shouldBe false
            read.verifySignatures shouldBe true
            padded.verifySignatures shouldBe false
        }

        test("keeps the default of an empty switch") {
            parsed(document("<verify-metadata></verify-metadata>")).verifyMetadata shouldBe true
        }

        test("reads a switch split by a comment as Gradle does, from its last part") {
            parsed(document("<verify-signatures>tr<!-- x -->ue</verify-signatures>")).verifySignatures shouldBe false
        }

        test("reads regex with parseBoolean") {
            val entry = parsed(trusted("""<trust group=".*" regex="TRUE"/>""")).trustEntries.single()

            entry.isRegex shouldBe true
            entry.group shouldBe ".*"
            entry.name shouldBe null
            entry.version shouldBe null
            entry.file shouldBe null
            entry.reason shouldBe null
        }

        test("reads trusted keys with their own coordinates and with trusting children") {
            val keys = """
                <trusted-keys>
                   <trusted-key id="AAAA" group="com.davils"/>
                   <trusted-key id="BBBB"><trusting group="org.example" regex="true"/><trusting/></trusted-key>
                   <trusted-key id="CCCC"/>
                </trusted-keys>
            """.trimIndent()

            val read = parsed(document(keys))

            read.trustedKeys.map { key -> key.id to key.group } shouldContainExactly
                listOf("AAAA" to "com.davils", "BBBB" to "org.example")
            read.trustedKeys.last().isRegex shouldBe true
        }

        test("reads which artifacts of a component carry checksums but no signature") {
            val components = """
                <components>
                   <component group="com.davils" name="kore" version="1.0">
                      <artifact name="kore-1.0.jar"><pgp value="AAAA"/><sha256 value="1"/></artifact>
                      <artifact name="kore-1.0.pom"><sha256 value="1"><also-trust value="2"/></sha256></artifact>
                      <artifact name="kore-1.0.module"><ignored-keys><ignored-key id="X"/></ignored-keys></artifact>
                   </component>
                </components>
            """.trimIndent()

            val component = parsed(document("", components)).components.single()

            component.group shouldBe "com.davils"
            component.name shouldBe "kore"
            component.version shouldBe "1.0"
            component.unsignedArtifacts shouldContainExactly listOf("kore-1.0.pom")
            component.checkedArtifacts shouldContainExactly listOf("kore-1.0.jar", "kore-1.0.pom")
            component.ignoredKeys shouldContainExactly listOf("X")
        }

        test("reads key servers, ignored keys and the keyring format") {
            val configuration = """
                <key-servers enabled="false"><key-server uri="https://keys.example"/></key-servers>
                <ignored-keys><ignored-key id="X" reason="r"/></ignored-keys>
                <keyring-format>armored</keyring-format>
            """.trimIndent()

            val read = parsed(document(configuration))

            read.trustEntries.shouldBeEmpty()
            read.ignoredKeys shouldContainExactly listOf("X")
        }
    }

    context("a file the pipeline could not strip reliably") {

        test("is refused when it is UTF-16") {
            val declaresUtf16 = document("").replace("UTF-8", "UTF-16")
            val bytes = declaresUtf16.toByteArray(Charsets.UTF_16)

            val reading = readVerificationMetadata(bytes)

            reading.shouldBeInstanceOf<VerificationMetadataReading.Refused>().problem shouldContain "UTF-8"
        }

        test("is refused when it is UTF-16 without a byte order mark") {
            val declaresUtf16 = document("").replace("UTF-8", "UTF-16LE")
            val bytes = declaresUtf16.toByteArray(Charsets.UTF_16LE)

            readVerificationMetadata(bytes).shouldBeInstanceOf<VerificationMetadataReading.Refused>()
        }

        test("is refused when it declares another encoding") {
            refused(document("").replace("UTF-8", "ISO-8859-1")) shouldContain "UTF-8"
        }

        test("is refused when its bytes are not UTF-8") {
            val text = trusted("<trust group=\"org.example\" reason=\"caf\u00E9\"/>")

            val reading = readVerificationMetadata(text.toByteArray(Charsets.ISO_8859_1))

            reading.shouldBeInstanceOf<VerificationMetadataReading.Refused>().problem shouldContain "UTF-8"
        }

        test("is refused with a character reference inside a trust entry") {
            refused(trusted("""<trust group="com&#46;davils"/>""")) shouldContain "reference"
        }

        test("is refused with a reference in the version of an entry that may cover com.davils") {
            refused(trusted("""<trust group="com.davils" version="1&amp;2"/>""")) shouldContain "reference"
        }

        test("is refused with a reference in the regex switch of an entry that may cover com.davils") {
            refused(trusted("""<trust group="^com[.].*" regex="tru&#101;"/>""")) shouldContain "reference"
        }

        test("is refused with a reference in an entry that covers every group") {
            refused(trusted("""<trust version=".*-l&#111;cal-SNAPSHOT" regex="true"/>""")) shouldContain "reference"
        }

        test("is refused with a reference Kreate cannot decode") {
            refused(trusted("""<trust group="org.ex&unknown;" name="x&amp;"/>""")) shouldContain "reference"
            val unknownCodePoint = """<trust group="org.example" name="&amp;" regex="&#xFFFFFFF;"/>"""

            refused(trusted(unknownCodePoint)) shouldContain "reference"
        }

        test("reads an entity reference in the reason of a trust entry") {
            val trust = """<trust group="com.davils" reason="Tom &amp; Jerry"/>"""

            parsed(trusted(trust)).trustEntries.single().reason shouldBe "Tom & Jerry"
        }

        test("reads a reference in an entry that cannot cover com.davils") {
            val trust = """<trust group="org.example" name="a&#45;b" version="1&amp;2"/>"""

            parsed(trusted(trust)).trustEntries.single().name shouldBe "a-b"
        }

        test("reads a decoded regular expression that stays outside com.davils") {
            val trust = """<trust group="^org[.]ex&#97;mple$" version="1&amp;2" regex="true"/>"""

            parsed(trusted(trust)).trustEntries.single().group shouldBe "^org[.]example$"
        }

        test("reads a reference outside the trust entries") {
            val configuration = """<ignored-keys><ignored-key id="X" reason="a &amp; b"/></ignored-keys>"""

            parsed(document(configuration)).ignoredKeys shouldContainExactly listOf("X")
        }

        test("reads a trust entry whose quoted value contains a closing bracket") {
            parsed(trusted("""<trust group="org.example" reason="a > b"/>""")).trustEntries.size shouldBe 1
        }

        test("is refused with a processing instruction") {
            refused(trusted("<?k a?>$RULE")) shouldContain "processing instruction"
        }

        test("is refused with the payload a processing instruction swaps in once the rule is removed") {
            val swapped = "<?k a?$RULE><trust group=\"com.davils\"/><!--?>$RULE -->"

            refused(trusted(swapped)) shouldContain "processing instruction"
        }

        test("accepts a UTF-8 byte order mark") {
            val bytes = byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte()) + document("").toByteArray()

            readVerificationMetadata(bytes).shouldBeInstanceOf<VerificationMetadataReading.Read>()
        }
    }

    context("a file that leaves room for doubt") {

        test("is refused with a prefixed element") {
            val prefixed = RULE.replace("<trust ", "<a:trust ")

            val content = document("<trusted-artifacts>$prefixed</trusted-artifacts>", root = NAMESPACE_A)
            refused(content) shouldContain "<a:trust> is not expected inside <trusted-artifacts>"
        }

        test("is refused with a prefixed attribute") {
            val entry = """<trust group=".*" a:group="com.davils" regex="true"/>"""

            val content = document("<trusted-artifacts>$entry</trusted-artifacts>", root = NAMESPACE_A)
            refused(content) shouldContain "namespaced attribute a:group"
        }

        test("is refused with a namespace declared below the root") {
            val content = trusted("""<trust xmlns="urn:a" group="org.example"/>""")
            refused(content) shouldContain "namespaced attribute xmlns"
        }

        test("is refused with an unknown attribute on trust") {
            refused(trusted("""<trust group="org.example" scope="all"/>""")) shouldContain "unknown attribute scope"
        }

        test("is refused with an unknown attribute on a trusted key") {
            refused(document("""<trusted-keys><trusted-key id="A" scope="x"/></trusted-keys>""")) shouldContain
                "<trusted-key> carries the unknown attribute scope"
        }

        test("is refused with an unknown element") {
            refused(document("<x><trusted-artifacts>$RULE</trusted-artifacts></x>")) shouldContain
                "<x> is not expected inside <configuration>"
        }

        test("is refused with a second configuration") {
            val content = document("").replace("<components/>", "<configuration/><components/>")

            refused(content) shouldContain "more than one <configuration>"
        }

        test("is refused with a second trusted-artifacts section") {
            val content = document("<trusted-artifacts/><trusted-artifacts/>")
            refused(content) shouldContain "more than one <trusted-artifacts>"
        }

        test("is refused with a second components section") {
            refused(document("", "<components/><components/>")) shouldContain "more than one <components>"
        }

        test("is refused with trusted artifacts nested where Gradle does not write them") {
            refused(document("<trusted-keys><trusted-artifacts/></trusted-keys>")) shouldContain
                "<trusted-artifacts> is not expected inside <trusted-keys>"
        }

        test("is refused with another root element") {
            refused("<metadata/>") shouldContain "The root element is <metadata>"
        }

        test("is refused with a component that lacks its coordinates") {
            refused(document("", "<components><component group=\"g\" name=\"n\"/></components>")) shouldContain
                "<component> has no version attribute"
        }
    }

    context("a file that cannot be read") {

        test("is not XML") {
            read("<verification-metadata>").shouldBeInstanceOf<VerificationMetadataReading.Unreadable>()
        }

        test("declares a document type") {
            val content = """
                <?xml version="1.0"?>
                <!DOCTYPE verification-metadata [<!ENTITY rule "x">]>
                <verification-metadata/>
            """.trimIndent()

            read(content).shouldBeInstanceOf<VerificationMetadataReading.Unreadable>().problem shouldContain "DOCTYPE"
        }

        test("does not exist") {
            val missing = File(tempdir(), "absent.xml")

            readVerificationMetadata(missing).shouldBeInstanceOf<VerificationMetadataReading.Unreadable>()
        }

        test("is read from a file like from its bytes") {
            val file = File(tempdir(), "verification-metadata.xml")
            file.writeText(trusted(RULE))

            readVerificationMetadata(file).shouldBeInstanceOf<VerificationMetadataReading.Read>()
        }
    }
})
