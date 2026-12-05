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

import com.davils.kreate.settings.local.TRUST_RULE_REASON
import com.davils.kreate.settings.local.TRUST_RULE_XML
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.types.shouldBeInstanceOf

private const val DAVILS_KEY: String = "36F578E8AD2D4391E0FA6C18154C625FAD370063"

private const val DAVILS_TRUSTED_KEY: String =
    """<trusted-key id="$DAVILS_KEY" group="^com[.]davils(${'$'}|([.].*))" regex="true"/>"""

private inline fun <reified T : TrustProblem> List<TrustProblem>.only(): T = single().shouldBeInstanceOf<T>()

class VerificationMetadataAuditTest : FunSpec({

    val local = TrustCheckContext(
        settingsPluginApplied = false,
        localModeActive = false,
        davilsKeyFingerprint = DAVILS_KEY,
        committedVerificationMode = "strict",
        continuousIntegration = false,
        effectiveVerificationMode = "STRICT"
    )

    val ci = local.copy(continuousIntegration = true)

    fun metadata(
        trusted: String,
        components: String = "",
        keys: String = DAVILS_TRUSTED_KEY,
        switches: String = "<verify-metadata>true</verify-metadata><verify-signatures>true</verify-signatures>"
    ): ByteArray =
        """
            |<?xml version="1.0" encoding="UTF-8"?>
            |<verification-metadata xmlns="https://schema.gradle.org/dependency-verification">
            |   <configuration>
            |      $switches
            |      <key-servers enabled="false"/>
            |      <trusted-artifacts>
            |         $trusted
            |      </trusted-artifacts>
            |      <trusted-keys>
            |         $keys
            |      </trusted-keys>
            |   </configuration>
            |   <components>
            |      $components
            |   </components>
            |</verification-metadata>
        """.trimMargin().toByteArray()

    fun audit(bytes: ByteArray, context: TrustCheckContext = local): List<TrustProblem> =
        auditVerificationMetadata(bytes, context)

    fun withRule(trust: String): List<TrustProblem> = audit(metadata("$TRUST_RULE_XML\n$trust"))

    context("the trust rule") {

        test("is all that a well-kept file needs") {
            audit(metadata(TRUST_RULE_XML)).shouldBeEmpty()
        }

        test("is required while local mode is on") {
            val problems = audit(metadata(""), local.copy(localModeActive = true))
            problems shouldContainExactly listOf(TrustProblem.RuleMissing)
        }

        test("may be absent in CI, where the pipeline removed it") {
            audit(metadata(""), ci).shouldBeEmpty()
        }

        test("is reported as a variant when its reason differs") {
            val variant = TRUST_RULE_XML.replace(TRUST_RULE_REASON, "Local builds are unsigned.")

            audit(metadata(variant)).only<TrustProblem.RuleVariant>()
        }

        test("is reported as a variant, not as a broader exception, when its reason is missing") {
            val variant = TRUST_RULE_XML.replace(""" reason="$TRUST_RULE_REASON"""", "")

            val problem = audit(metadata(variant)).only<TrustProblem.RuleVariant>()
            problem.fix shouldContain TRUST_RULE_XML
        }

        test("is reported when not written as Kreate prints it, so the pipeline cannot remove it") {
            val reordered = """<trust version=".*-local-SNAPSHOT" group="^com[.]davils(${'$'}|([.].*))" """ +
                """regex="true" reason="$TRUST_RULE_REASON"/>"""

            audit(metadata(reordered)) shouldContainExactly listOf(TrustProblem.RuleNotVerbatim)
        }

        test("is the only place that may mention local versions") {
            val bytes = metadata("$TRUST_RULE_XML<!-- 1.0.0-local-SNAPSHOT -->")

            audit(bytes) shouldContainExactly listOf(TrustProblem.StrayLocalText)
        }

        test("leaves no checksums of local builds behind") {
            val component = """<component group="com.davils" name="kaml" version="1.0.0-local-SNAPSHOT">""" +
                """<artifact name="kaml.jar"><sha256 value="a"/><pgp value="$DAVILS_KEY"/></artifact></component>"""

            val problem = audit(metadata(TRUST_RULE_XML, component)).single()

            problem shouldBe TrustProblem.LocalChecksums("com.davils:kaml:1.0.0-local-SNAPSHOT")
        }
    }

    context("an exception next to the rule") {

        test("is accepted in each form the Davils repositories use") {
            val inventory = """
                <trust file=".*-javadoc[.]jar" regex="true" reason="Javadoc"/>
                <trust file=".*-sources[.]jar" regex="true"/>
                <trust group="gradle" name="gradle" file="gradle-.*-src[.]zip" regex="true" reason="Sources"/>
                <trust group="^(?!com[.]davils).*" file=".*-javadoc[.]jar" regex="true" reason="Javadoc"/>
                <trust group="^(?!com[.]davils).*" file=".*-sources[.]jar" regex="true" reason="Sources"/>
            """.trimIndent()

            withRule(inventory).shouldBeEmpty()
        }

        test("is accepted for a literal group outside com.davils, or one that starts with one") {
            withRule("""<trust group="org.jetbrains" name="annotations"/>""").shouldBeEmpty()
            withRule("""<trust group="org[.]jetbrains[.].*" regex="true"/>""").shouldBeEmpty()
        }

        test("is refused for a literal com.davils group") {
            val problem = withRule("""<trust group="com.davils" name="kore-core"/>""").single()

            val exception = problem.shouldBeInstanceOf<TrustProblem.BroaderException>()
            exception.entry shouldBe """<trust group="com.davils" name="kore-core"/>"""
            exception.summary shouldContain "may match com.davils artifacts beyond local builds"
        }

        test("is refused for every group, whatever case regex is written in (X1)") {
            withRule("""<trust group=".*" regex="TRUE" reason="x"/>""").only<TrustProblem.BroaderException>()
        }

        test("is refused for a file pattern without a group (X1b, X6)") {
            withRule("""<trust file=".*" regex="True"/>""") shouldHaveSize 1
            withRule("""<trust file="lib-1[.]0[.].*" regex="true"/>""").single().summary shouldContain
                "applies to every group"
        }

        test("is refused without group and file") {
            withRule("""<trust name="kotlin-stdlib" reason="x"/>""") shouldHaveSize 1
        }

        test("is refused for a group pattern that does not start with a literal outside com.davils (X7)") {
            withRule("""<trust group="com[.]d.vils[.]k(?!re|or)[a-z]+" regex="true"/>""") shouldHaveSize 1
        }

        test("echoes the entry with its control characters escaped") {
            val problem = withRule("<trust group=\"com.davils\" name=\"a&#10;b\"/>").single()

            problem.summary shouldContain "a\\u000Ab"
        }
    }

    context("the policy of a build that admits local builds") {

        test("trusts only the Davils key for com.davils (X8)") {
            val foreign = """<trusted-key id="0123456789ABCDEF0123456789ABCDEF01234567" group="com.davils"/>"""

            val problem = audit(metadata(TRUST_RULE_XML, keys = foreign)).single()

            problem.shouldBeInstanceOf<TrustProblem.ForeignKey>().summary shouldContain "0123456789ABCDEF"
        }

        test("trusts any key for groups outside com.davils") {
            val keys = """
                $DAVILS_TRUSTED_KEY
                <trusted-key id="AAAA" group="org.jetbrains"/>
                <trusted-key id="BBBB"><trusting group="^org[.]jetbrains($|([.].*))" regex="true"/></trusted-key>
            """.trimIndent()

            audit(metadata(TRUST_RULE_XML, keys = keys)).shouldBeEmpty()
        }

        test("refuses a key trusted for every group") {
            audit(metadata(TRUST_RULE_XML, keys = """<trusted-key id="AAAA" name="kotlin-stdlib"/>""")) shouldHaveSize 1
        }

        test("verifies metadata and signatures (X9)") {
            val switches = "<verify-metadata>false</verify-metadata><verify-signatures>false</verify-signatures>"

            audit(metadata(TRUST_RULE_XML, switches = switches)) shouldContainExactly listOf(
                TrustProblem.VerificationOff("verify-metadata"),
                TrustProblem.VerificationOff("verify-signatures")
            )
        }

        test("verifies every com.davils component by its signature (X10)") {
            val component = """<component group="com.davils" name="lib" version="1.0">""" +
                """<artifact name="lib-1.0.jar"><sha256 value="aaaa"/></artifact></component>"""

            val problem = audit(metadata(TRUST_RULE_XML, component)).single()

            problem shouldBe TrustProblem.UnsignedComponent("com.davils:lib:1.0", "lib-1.0.jar")
        }

        test("accepts checksums of components outside com.davils") {
            val component = """<component group="org.jetbrains" name="annotations" version="1.0">""" +
                """<artifact name="annotations-1.0.jar"><sha256 value="aaaa"/></artifact></component>"""

            audit(metadata(TRUST_RULE_XML, component)).shouldBeEmpty()
        }

        test("refuses a lenient or disabled mode in gradle.properties") {
            audit(metadata(TRUST_RULE_XML), local.copy(committedVerificationMode = "lenient")) shouldContainExactly
                listOf(TrustProblem.LenientProperty("lenient"))
            audit(metadata(TRUST_RULE_XML), local.copy(committedVerificationMode = " OFF")) shouldHaveSize 1
        }

        test("runs strict in CI") {
            audit(metadata(TRUST_RULE_XML), ci.copy(effectiveVerificationMode = "LENIENT")) shouldContainExactly
                listOf(TrustProblem.NotStrictInCi("LENIENT"))
            audit(metadata(TRUST_RULE_XML), local.copy(effectiveVerificationMode = "LENIENT")).shouldBeEmpty()
        }

        test("holds where only the settings plugin is applied, as in CI after the rule was removed") {
            val bytes = metadata("""<trust group="com.davils"/>""")

            audit(bytes, ci.copy(settingsPluginApplied = true)).only<TrustProblem.BroaderException>()
        }
    }

    context("a build that does not admit local builds") {

        test("passes with exceptions Kreate would refuse otherwise") {
            val bytes = metadata("""<trust group="com.davils"/>""", switches = "")

            audit(bytes).shouldBeEmpty()
        }
    }

    context("an ambiguous or unreadable file") {

        fun ambiguous(bytes: ByteArray) = audit(bytes).only<TrustProblem.Ambiguous>()

        test("is refused with a namespaced attribute (X2b)") {
            val entry = """<trust group=".*" z:group="^com[.]davils(${'$'}|([.].*))" version=".*" regex="true"/>"""
            val text = String(metadata(entry))
            val bytes = text.replace("<verification-metadata ", "<verification-metadata xmlns:z=\"urn:z\" ")

            ambiguous(bytes.toByteArray()).summary shouldContain "z:group"
        }

        test("is refused with a second trusted-artifacts section (X3)") {
            val nested = "<trusted-artifacts><trust group=\".*\" regex=\"true\"/></trusted-artifacts>"
            val bytes = String(metadata(TRUST_RULE_XML)).replace("<trusted-keys>", "$nested<trusted-keys>")

            ambiguous(bytes.toByteArray())
        }

        test("is refused with a second configuration (X4)") {
            val bytes = String(metadata(TRUST_RULE_XML)).replace("<components>", "<configuration/><components>")

            ambiguous(bytes.toByteArray())
        }

        test("is refused with trusted artifacts inside an unknown element (X5)") {
            val bytes = String(metadata(TRUST_RULE_XML))
                .replace("<trusted-keys>", "<x><trusted-artifacts/></x><trusted-keys>")

            ambiguous(bytes.toByteArray())
        }

        test("is refused with a second components section (X11)") {
            val text = String(metadata(TRUST_RULE_XML))
            val bytes = text.replace("</verification-metadata>", "<components/></verification-metadata>")

            ambiguous(bytes.toByteArray())
        }

        test("is refused with a prefixed trust element (X12)") {
            val bytes = String(metadata(TRUST_RULE_XML.replace("<trust ", "<a:trust ")))
                .replace("<verification-metadata ", "<verification-metadata xmlns:a=\"urn:a\" ")

            ambiguous(bytes.toByteArray())
        }

        test("is reported when it is not XML") {
            audit("<verification-metadata>".toByteArray()).only<TrustProblem.Unreadable>()
        }
    }
})
