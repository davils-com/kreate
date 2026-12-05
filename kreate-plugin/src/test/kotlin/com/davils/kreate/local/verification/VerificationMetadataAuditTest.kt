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

import com.davils.kreate.settings.local.TRUST_RULE_XML
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.types.shouldBeInstanceOf

class VerificationMetadataAuditTest : FunSpec({

    fun metadata(trusted: String, components: String = ""): ByteArray =
        """
            <verification-metadata xmlns="https://schema.gradle.org/dependency-verification">
               <configuration>
                  <verify-signatures>true</verify-signatures>
                  <trusted-artifacts>
                     $trusted
                  </trusted-artifacts>
               </configuration>
               <components>
                  $components
               </components>
            </verification-metadata>
        """.trimIndent().toByteArray()

    fun broader(trust: String): List<TrustProblem> = auditVerificationMetadata(metadata("$TRUST_RULE_XML$trust"))

    context("the trust rule") {

        test("is all that a well-kept file needs") {
            auditVerificationMetadata(metadata(TRUST_RULE_XML)).shouldBeEmpty()
        }

        test("is reported missing when absent") {
            auditVerificationMetadata(metadata("")) shouldContainExactly listOf(TrustProblem.RuleMissing)
        }

        test("is reported missing in a file without trusted artifacts") {
            val bytes = "<verification-metadata/>".toByteArray()

            auditVerificationMetadata(bytes) shouldContainExactly listOf(TrustProblem.RuleMissing)
        }
    }

    context("a broader exception") {

        test("is reported for a literal com.davils group") {
            val problems = broader("""<trust group="com.davils" name="kore-core"/>""")

            val problem = problems.single().shouldBeInstanceOf<TrustProblem.BroaderException>()
            problem.entry shouldBe """<trust group="com.davils" name="kore-core"/>"""
            problem.summary shouldContain "trusts com.davils artifacts beyond local builds"
        }

        test("is reported for a literal subgroup of com.davils") {
            broader("""<trust group="com.davils.kreate"/>""").size shouldBe 1
        }

        test("is reported for a pattern that names davils") {
            broader("""<trust group="^com[.]dav(ils)$" version=".*-SNAPSHOT" regex="true"/>""").size shouldBe 1
        }

        test("is reported for a pattern that matches com.davils without naming it") {
            broader("""<trust group="^com[.].*" regex="true"/>""").size shouldBe 1
        }

        test("is reported for a file pattern that covers every group") {
            val problem = broader("""<trust file=".*[.]jar" regex="true"/>""").single()

            problem.summary shouldContain "applies to every group"
        }

        test("is reported for an entry that names no group and no file") {
            broader("""<trust name="kore-core"/>""").size shouldBe 1
        }

        test("is reported for an invalid pattern") {
            val problem = broader("""<trust group="^com[.](" regex="true"/>""").single()

            problem.summary shouldContain "not a valid regular expression"
        }

        test("is not reported for other groups") {
            broader("""<trust group="^org[.]jetbrains([.].*)?$" regex="true"/>""").shouldBeEmpty()
            broader("""<trust group="org.jetbrains.kotlin"/>""").shouldBeEmpty()
        }

        test("is not reported for a file pattern that covers no artifact") {
            broader("""<trust file=".*-javadoc[.]txt" regex="true"/>""").shouldBeEmpty()
            broader("""<trust file="gradle-wrapper.jar"/>""").shouldBeEmpty()
        }
    }

    context("recorded checksums") {

        test("of a local build are reported") {
            val components = """<component group="com.davils" name="kore-core" version="3.1.0-local-SNAPSHOT">""" +
                """<artifact name="kore-core-3.1.0-local-SNAPSHOT.jar"/></component>""" +
                """<component group="com.davils" name="kaml" version="1.1.0"/>""" +
                """<component group="com.davils" name="versionless"/>"""

            val problems = auditVerificationMetadata(metadata(TRUST_RULE_XML, components))

            val expected = TrustProblem.LocalChecksums("com.davils:kore-core:3.1.0-local-SNAPSHOT")
            problems shouldContainExactly listOf(expected)
            problems.single().fix shouldContain "Remove its <component> entry"
        }
    }

    context("a file that is no verification metadata") {

        test("is unreadable when it is no XML") {
            auditVerificationMetadata("<verification-metadata>".toByteArray()) shouldBe listOf(TrustProblem.Unreadable)
        }

        test("is unreadable when its root is another element") {
            auditVerificationMetadata("<project/>".toByteArray()) shouldBe listOf(TrustProblem.Unreadable)
        }
    }
})
