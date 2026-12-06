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

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe

class SnapshotVersionTest : FunSpec({

    context("snapshot version") {

        context("deriving a local version") {

            test("appends the suffix to a release version") {
                snapshotVersionOf("3.0.0") shouldBe "3.0.0-SNAPSHOT"
            }

            test("is idempotent, so a snapshot does not grow a second suffix") {
                snapshotVersionOf("3.0.0-SNAPSHOT") shouldBe "3.0.0-SNAPSHOT"
            }

            test("refuses a version that was never resolved") {
                shouldThrow<IllegalArgumentException> { snapshotVersionOf(UNSPECIFIED_VERSION) }
                shouldThrow<IllegalArgumentException> { snapshotVersionOf("  ") }
            }
        }

        context("deriving the version of a local publication") {

            test("appends the local suffix to a release version") {
                localVersionOf("3.0.0") shouldBe "3.0.0-local-SNAPSHOT"
            }

            test("replaces the plain snapshot suffix rather than stacking a second one") {
                localVersionOf("3.0.0-SNAPSHOT") shouldBe "3.0.0-local-SNAPSHOT"
            }

            test("is idempotent") {
                localVersionOf(" 3.0.0-local-SNAPSHOT ") shouldBe "3.0.0-local-SNAPSHOT"
            }

            test("refuses a version that was never resolved") {
                shouldThrow<IllegalArgumentException> { localVersionOf(UNSPECIFIED_VERSION) }
                shouldThrow<IllegalArgumentException> { localVersionOf("") }
            }
        }

        context("recognising a local version") {

            test("accepts only the local suffix") {
                isLocalVersion("3.0.0-local-SNAPSHOT") shouldBe true
                isLocalVersion("3.0.0-SNAPSHOT") shouldBe false
                isLocalVersion("3.0.0") shouldBe false
            }

            test("matches the pattern the content filters and the trust rule use") {
                Regex(LOCAL_VERSION_PATTERN).matches("3.0.0-local-SNAPSHOT") shouldBe true
                Regex(LOCAL_VERSION_PATTERN).matches("3.0.0-SNAPSHOT") shouldBe false
            }
        }
    }
})
