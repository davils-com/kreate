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
import io.kotest.matchers.shouldBe

class EscapedTextTest : FunSpec({

    test("leaves printable text alone") {
        escapedForMessage("com.davils:kore:1.0.0-local-SNAPSHOT äß") shouldBe "com.davils:kore:1.0.0-local-SNAPSHOT äß"
    }

    test("escapes line breaks, escape sequences and deletes") {
        escapedForMessage("a\nb\u001B[31mc\u007F") shouldBe "a\\u000Ab\\u001B[31mc\\u007F"
    }

    test("escapes bidirectional overrides and other format characters") {
        escapedForMessage("a‮b‍c") shouldBe "a\\u202Eb\\u200Dc"
    }

    test("escapes surrogates") {
        escapedForMessage("a\uD800b") shouldBe "a\\uD800b"
    }
})
