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
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldStartWith

class LocalSetupSnippetsTest : FunSpec({

    test("the repository snippet declares the local repository and hands it to exclusiveContent") {
        LOCAL_REPOSITORY_SNIPPET shouldStartWith "dependencyResolutionManagement {"
        LOCAL_REPOSITORY_SNIPPET shouldContain "repositoriesMode = RepositoriesMode.FAIL_ON_PROJECT_REPOS"
        LOCAL_REPOSITORY_SNIPPET shouldContain "val kreateLocal = $LOCAL_REPOSITORY_CALL"
        LOCAL_REPOSITORY_SNIPPET shouldContain
            "forRepositories(*listOfNotNull(davilsReleases, davilsSnapshots, kreateLocal).toTypedArray())"
        LOCAL_REPOSITORY_SNIPPET shouldContain "includeGroupAndSubgroups(\"com.davils\")"
    }

    test("the trust snippet wraps the rule in the trusted artifacts") {
        TRUST_RULE_SNIPPET shouldBe "<trusted-artifacts>\n   $TRUST_RULE_XML\n</trusted-artifacts>"
    }

    test("indenting a snippet indents every line that has content") {
        indentedSnippet("a {\n\n    b\n}", 2) shouldBe "  a {\n\n      b\n  }"
    }
})
