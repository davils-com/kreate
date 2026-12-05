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

import io.kotest.core.spec.style.FunSpec
import io.kotest.engine.spec.tempdir
import io.kotest.matchers.shouldBe
import java.io.File

class LocalTrustRuleTest : FunSpec({

    val rule = mapOf(
        "group" to "^com[.]davils($|([.].*))",
        "version" to ".*-local-SNAPSHOT",
        "regex" to "true",
        "reason" to "Local builds are unsigned."
    )

    context("the rule") {

        test("is the rule Kreate prints") {
            val expected = """<trust group="^com[.]davils(${'$'}|([.].*))" version=".*-local-SNAPSHOT" regex="true" """

            TRUST_RULE_XML shouldBe expected + """reason="$TRUST_RULE_REASON"/>"""
        }

        test("is recognised with any reason") {
            isLocalTrustRule(rule) shouldBe true
        }

        test("is not recognised without a reason") {
            isLocalTrustRule(rule + ("reason" to " ")) shouldBe false
            isLocalTrustRule(rule - "reason") shouldBe false
        }

        test("is not recognised for a broader version") {
            isLocalTrustRule(rule + ("version" to ".*-SNAPSHOT")) shouldBe false
        }

        test("is not recognised for a broader group") {
            isLocalTrustRule(rule + ("group" to "^com[.].*")) shouldBe false
        }

        test("is not recognised as a literal") {
            isLocalTrustRule(rule + ("regex" to "false")) shouldBe false
        }

        test("is not recognised with an extra attribute") {
            isLocalTrustRule(rule + ("file" to ".*")) shouldBe false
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

        test("ignores a rule outside the trusted artifacts") {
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

            localTrustRuleStateOf(file) shouldBe LocalTrustRuleState.MISSING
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
        }

        test("finds no metadata where a directory stands in its place") {
            val directory = workspace.freshDirectory()
            val file = File(directory, "verification-metadata.xml")
            file.mkdirs()

            localTrustRuleStateOf(file) shouldBe LocalTrustRuleState.NO_METADATA
        }
    }
})
