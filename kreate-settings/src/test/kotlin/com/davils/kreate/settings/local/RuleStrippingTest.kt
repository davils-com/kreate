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

import com.davils.kreate.settings.verification.VerificationMetadataReading
import com.davils.kreate.settings.verification.readVerificationMetadata
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.types.shouldBeInstanceOf

private const val REORDERED_RULE: String =
    """<trust version=".*-local-SNAPSHOT" group="$TRUST_RULE_GROUP" regex="true" reason="$TRUST_RULE_REASON"/>"""

class RuleStrippingTest : FunSpec({

    fun file(trusted: String, verifyMetadata: String = "true"): ByteArray =
        """
            |<?xml version="1.0" encoding="UTF-8"?>
            |<verification-metadata xmlns="https://schema.gradle.org/dependency-verification">
            |   <configuration>
            |      <verify-metadata>$verifyMetadata</verify-metadata>
            |      <trusted-artifacts>
            |         $trusted
            |      </trusted-artifacts>
            |   </configuration>
            |</verification-metadata>
        """.trimMargin().toByteArray()

    fun problemOf(bytes: ByteArray): String? {
        val reading = readVerificationMetadata(bytes).shouldBeInstanceOf<VerificationMetadataReading.Read>()
        return ruleStrippingProblemOf(bytes, reading.document)
    }

    test("passes the rule written exactly as Kreate prints it") {
        problemOf(file(TRUST_RULE_XML)).shouldBeNull()
    }

    test("passes a file without the rule") {
        problemOf(file("")).shouldBeNull()
    }

    test("passes the rule written twice, which the pipeline removes twice") {
        problemOf(file(TRUST_RULE_XML + TRUST_RULE_XML)).shouldBeNull()
    }

    test("refuses the rule in another attribute order, which the pipeline would not find") {
        problemOf(file(REORDERED_RULE)).shouldNotBeNull() shouldContain "1 time(s), but it is written exactly"
    }

    test("refuses the rule written inside a comment, next to an equivalent entry (V21)") {
        problemOf(file("<!-- $TRUST_RULE_XML -->$REORDERED_RULE")).shouldNotBeNull() shouldContain "comment"
    }

    test("refuses the rule written only inside a comment") {
        problemOf(file("<!-- $TRUST_RULE_XML -->")).shouldNotBeNull() shouldContain "comment"
    }

    test("refuses the rule written inside a CDATA section") {
        problemOf(file("<![CDATA[$TRUST_RULE_XML]]>$REORDERED_RULE")).shouldNotBeNull() shouldContain "CDATA"
    }

    test("refuses a variant that survives the removal of the rule") {
        val variant = TRUST_RULE_XML.replace(TRUST_RULE_REASON, "r")

        problemOf(file(TRUST_RULE_XML + variant)).shouldNotBeNull() shouldContain "still admits local builds"
    }

    test("refuses the rule inside a processing instruction") {
        val document = readVerificationMetadata(file(TRUST_RULE_XML))
            .shouldBeInstanceOf<VerificationMetadataReading.Read>()
        val hidden = file("<?k $TRUST_RULE_XML ?>")

        ruleStrippingProblemOf(hidden, document.document).shouldNotBeNull() shouldContain "processing instruction"
    }

    test("refuses a removal that changes more of the file than the rule") {
        val document = readVerificationMetadata(file(TRUST_RULE_XML))
            .shouldBeInstanceOf<VerificationMetadataReading.Read>()
        val larger = file(TRUST_RULE_XML + """<trust group="com.davils"/>""")

        ruleStrippingProblemOf(larger, document.document).shouldNotBeNull() shouldContain "changes more of the file"
    }
})
