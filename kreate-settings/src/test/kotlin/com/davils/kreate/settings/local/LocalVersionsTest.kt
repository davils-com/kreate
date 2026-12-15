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
import io.kotest.datatest.withData
import io.kotest.matchers.shouldBe

class LocalVersionsTest : FunSpec({
    context("a local build older than the declared version") {
        withData(
            "3.0.1-local-SNAPSHOT" to "4.0.0",
            "4.0.0-local-SNAPSHOT" to "4.0.1",
            "1.9-local-SNAPSHOT" to "1.10",
            "2.0.0" to "2.0.0.1",
            "99999999999999999999.0-local-SNAPSHOT" to "100000000000000000000"
        ) { (local, declared) ->
            isOlderThanDeclared(local, declared) shouldBe true
        }
    }

    context("a local build that is substituted") {
        withData(
            "4.0.0-local-SNAPSHOT" to "4.0.0",
            "4.0.1-local-SNAPSHOT" to "4.0.0",
            "4.0.0-local-SNAPSHOT" to "4.0.0-rc1",
            "4.0.0-local-SNAPSHOT" to "4.0.0.0",
            "5.0-local-SNAPSHOT" to "4.9.9"
        ) { (local, declared) ->
            isOlderThanDeclared(local, declared) shouldBe false
        }
    }

    context("a declared version that is not exact keeps the substitution") {
        withData(
            nameFn = { declared: String -> "'$declared'" },
            "[4.0,5.0)",
            "4.+",
            "4+",
            "latest.release",
            "",
            "4.0.0,5.0.0",
            "release"
        ) { declared ->
            isOlderThanDeclared("1.0.0-local-SNAPSHOT", declared) shouldBe false
        }
    }
})
