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
import io.kotest.matchers.shouldBe

class DavilsNamespaceTest : FunSpec({

    context("a literal group") {

        test("is Davils for com.davils and its subgroups only") {
            isDavilsGroup("com.davils") shouldBe true
            isDavilsGroup("com.davils.kreate") shouldBe true
            isDavilsGroup("com.davilsx") shouldBe false
            isDavilsGroup("org.jetbrains") shouldBe false
        }

        test("may match Davils exactly when it is Davils") {
            mayMatchDavils("com.davils.kore", isRegex = false) shouldBe true
            mayMatchDavils("org.jetbrains", isRegex = false) shouldBe false
        }

        test("is absent and so matches every group") {
            mayMatchDavils(null, isRegex = false) shouldBe true
            mayMatchDavils(null, isRegex = true) shouldBe true
        }
    }

    context("a group regular expression") {

        test("is safe when it is a literal outside com.davils") {
            mayMatchDavils("gradle", isRegex = true) shouldBe false
            mayMatchDavils("^org[.]jetbrains$", isRegex = true) shouldBe false
            mayMatchDavils("org\\.jetbrains", isRegex = true) shouldBe false
        }

        test("is Davils when it is the literal com.davils") {
            mayMatchDavils("^com[.]davils$", isRegex = true) shouldBe true
        }

        test("is safe when it starts with a literal prefix outside com.davils") {
            mayMatchDavils("org[.]jetbrains[.].*", isRegex = true) shouldBe false
            mayMatchDavils("com[.]davilsx.*", isRegex = true) shouldBe false
            mayMatchDavils("org[.]jetbrains+", isRegex = true) shouldBe false
        }

        test("may match Davils when its prefix could continue into com.davils") {
            mayMatchDavils("com[.].*", isRegex = true) shouldBe true
            mayMatchDavils("com[.]d.vils[.]k(?!re|or)[a-z]+", isRegex = true) shouldBe true
            mayMatchDavils("com[.]davils[.]kore.*", isRegex = true) shouldBe true
            mayMatchDavils(".*", isRegex = true) shouldBe true
        }

        test("may match Davils when a quantifier makes the end of its prefix optional") {
            mayMatchDavils("com[.]davilsx?", isRegex = true) shouldBe true
            mayMatchDavils("orgx*", isRegex = true) shouldBe false
        }

        test("may match Davils with an alternation or a leading flag") {
            mayMatchDavils("org[.]x|com[.]davils", isRegex = true) shouldBe true
            mayMatchDavils("(?i)org[.]x", isRegex = true) shouldBe true
            mayMatchDavils("^(?!com[.]davils).*", isRegex = true) shouldBe true
        }

        test("reads the namespace form Gradle writes for subgroups") {
            mayMatchDavils("^org[.]jetbrains($|([.].*))", isRegex = true) shouldBe false
            mayMatchDavils("^com[.]davils($|([.].*))", isRegex = true) shouldBe true
            mayMatchDavils("^com($|([.].*))", isRegex = true) shouldBe true
            mayMatchDavils("^com[.]davils[.]kore($|([.].*))", isRegex = true) shouldBe true
        }
    }
})
