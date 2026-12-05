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

import com.davils.kreate.settings.verification.TrustEntry
import io.kotest.core.spec.style.FunSpec
import io.kotest.engine.spec.tempdir
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import java.io.File

class LocalTrustRuleTest : FunSpec({

    val rule = TrustEntry(
        mapOf(
            "group" to "^com[.]davils($|([.].*))",
            "version" to ".*-local-SNAPSHOT",
            "regex" to "true",
            "reason" to TRUST_RULE_REASON
        )
    )

    fun TrustEntry.with(attribute: String, value: String): TrustEntry = TrustEntry(attributes + (attribute to value))

    fun TrustEntry.without(attribute: String): TrustEntry = TrustEntry(attributes - attribute)

    context("the rule") {

        test("is the rule Kreate prints") {
            val expected = """<trust group="^com[.]davils(${'$'}|([.].*))" version=".*-local-SNAPSHOT" regex="true" """

            TRUST_RULE_XML shouldBe expected + """reason="$TRUST_RULE_REASON"/>"""
        }

        test("is recognised exactly as printed") {
            isLocalTrustRule(rule) shouldBe true
            isLocalTrustRuleVariant(rule) shouldBe false
        }

        test("is a variant with another reason or none") {
            isLocalTrustRule(rule.with("reason", "Local builds are unsigned.")) shouldBe false
            isLocalTrustRuleVariant(rule.with("reason", "Local builds are unsigned.")) shouldBe true
            isLocalTrustRuleVariant(rule.without("reason")) shouldBe true
        }

        test("is a variant with regex spelled in another case") {
            isLocalTrustRule(rule.with("regex", "TRUE")) shouldBe false
            isLocalTrustRuleVariant(rule.with("regex", "TRUE")) shouldBe true
        }

        test("is a variant for a broader version") {
            isLocalTrustRuleVariant(rule.with("version", ".*-SNAPSHOT")) shouldBe true
        }

        test("is a variant for a broader group that still names local versions") {
            isLocalTrustRuleVariant(rule.with("group", "^com[.].*")) shouldBe true
        }

        test("is a variant with an extra attribute") {
            isLocalTrustRuleVariant(rule.with("file", ".*")) shouldBe true
        }

        test("leaves unrelated entries alone") {
            isLocalTrustRuleVariant(TrustEntry(mapOf("file" to ".*-sources[.]jar", "regex" to "true"))) shouldBe false
        }
    }

    context("reading the verification metadata") {

        val workspace = tempdir()

        fun metadata(content: String): File {
            val file = File(workspace.freshDirectory(), "verification-metadata.xml")
            file.writeText(content)
            return file
        }

        fun withTrusted(vararg entries: String): File = metadata(
            """
                <?xml version="1.0" encoding="UTF-8"?>
                <verification-metadata xmlns="https://schema.gradle.org/dependency-verification">
                   <configuration>
                      <trusted-artifacts>
                         ${entries.joinToString("")}
                      </trusted-artifacts>
                   </configuration>
                   <components/>
                </verification-metadata>
            """.trimIndent()
        )

        test("finds no metadata where there is none") {
            localTrustRuleStateOf(File(workspace, "absent.xml")) shouldBe LocalTrustRuleState.NO_METADATA
        }

        test("finds the rule among other entries") {
            val file = withTrusted("""<trust file=".*-sources[.]jar" regex="true"/>""", TRUST_RULE_XML)

            localTrustRuleStateOf(file) shouldBe LocalTrustRuleState.PRESENT
        }

        test("misses the rule when only a broader exception exists") {
            val file = withTrusted("""<trust group="com.davils" version=".*-SNAPSHOT" regex="true"/>""")

            localTrustRuleStateOf(file) shouldBe LocalTrustRuleState.MISSING
        }

        test("reports a rule the pipeline could not remove by its text") {
            val reordered = """<trust version=".*-local-SNAPSHOT" group="$TRUST_RULE_GROUP" regex="true" """ +
                """reason="$TRUST_RULE_REASON"/>"""

            localTrustRuleStateOf(withTrusted(reordered)) shouldBe LocalTrustRuleState.NOT_STRIPPABLE
            verificationMetadataProblemOf(withTrusted(reordered)).orEmpty() shouldContain "1 time(s)"
        }

        test("reports a rule that is written only inside a comment next to an equivalent entry") {
            val reordered = """<trust version=".*-local-SNAPSHOT" group="$TRUST_RULE_GROUP" regex="true" """ +
                """reason="$TRUST_RULE_REASON"/>"""

            val file = withTrusted("<!-- $TRUST_RULE_XML -->", reordered)

            localTrustRuleStateOf(file) shouldBe LocalTrustRuleState.NOT_STRIPPABLE
            verificationMetadataProblemOf(file).orEmpty() shouldContain "comment"
        }

        test("refuses a second copy of the rule written with character references (V20)") {
            val encoded = TRUST_RULE_XML.replace("$", "&#36;")

            localTrustRuleStateOf(withTrusted(TRUST_RULE_XML, encoded)) shouldBe LocalTrustRuleState.AMBIGUOUS
        }

        test("refuses a file that is not UTF-8 (V25)") {
            val file = withTrusted(TRUST_RULE_XML)
            val declaresUtf16 = file.readText().replace("UTF-8", "UTF-16")
            file.writeBytes(declaresUtf16.toByteArray(Charsets.UTF_16LE))

            localTrustRuleStateOf(file) shouldBe LocalTrustRuleState.AMBIGUOUS
            verificationMetadataProblemOf(file).orEmpty() shouldContain "UTF-8"
        }

        test("reports a variant of the rule") {
            val variant = TRUST_RULE_XML.replace(TRUST_RULE_REASON, "Local builds are unsigned.")

            localTrustRuleStateOf(withTrusted(variant)) shouldBe LocalTrustRuleState.VARIANT
        }

        test("refuses a rule outside the trusted artifacts") {
            val file = metadata(
                """
                    <verification-metadata xmlns="https://schema.gradle.org/dependency-verification">
                       <configuration>
                          <ignored-keys>
                             $TRUST_RULE_XML
                          </ignored-keys>
                       </configuration>
                    </verification-metadata>
                """.trimIndent()
            )

            localTrustRuleStateOf(file) shouldBe LocalTrustRuleState.AMBIGUOUS
            verificationMetadataProblemOf(file).orEmpty() shouldContain "<trust> is not expected inside <ignored-keys>"
        }

        test("refuses a rule hidden behind a namespace prefix") {
            val prefixed = TRUST_RULE_XML.replace("<trust ", "<a:trust ")
            val file = metadata(
                """
                    <verification-metadata xmlns="https://schema.gradle.org/dependency-verification" xmlns:a="urn:a">
                       <configuration><trusted-artifacts>$prefixed</trusted-artifacts></configuration>
                    </verification-metadata>
                """.trimIndent()
            )

            localTrustRuleStateOf(file) shouldBe LocalTrustRuleState.AMBIGUOUS
        }

        test("describes no problem for a file it reads") {
            verificationMetadataProblemOf(withTrusted(TRUST_RULE_XML)) shouldBe null
        }

        test("reports a file that is no XML as unreadable") {
            localTrustRuleStateOf(metadata("<verification-metadata>")) shouldBe LocalTrustRuleState.UNREADABLE
        }

        test("refuses a document type declaration") {
            val file = metadata(
                """
                    <?xml version="1.0"?>
                    <!DOCTYPE verification-metadata [<!ENTITY rule "x">]>
                    <verification-metadata><configuration><trusted-artifacts>&rule;</trusted-artifacts></configuration></verification-metadata>
                """.trimIndent()
            )

            localTrustRuleStateOf(file) shouldBe LocalTrustRuleState.UNREADABLE
            verificationMetadataProblemOf(file).orEmpty() shouldContain "DOCTYPE"
        }

        test("finds no metadata where a directory stands in its place") {
            val directory = workspace.freshDirectory()
            val file = File(directory, "verification-metadata.xml")
            file.mkdirs()

            localTrustRuleStateOf(file) shouldBe LocalTrustRuleState.NO_METADATA
        }
    }
})
