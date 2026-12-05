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

package com.davils.kreate.local.task

import com.davils.kreate.freshDirectory
import com.davils.kreate.settings.local.TRUST_RULE_XML
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.engine.spec.tempdir
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import org.gradle.api.GradleException
import org.gradle.testfixtures.ProjectBuilder
import java.io.File

class LocalTrustCheckTest : FunSpec({
    val workspace = tempdir()

    fun checkOf(metadata: String?): Pair<LocalTrustCheck, File> {
        val directory = workspace.freshDirectory("project")
        val file = File(directory, "gradle/verification-metadata.xml")
        if (metadata != null) {
            file.parentFile.mkdirs()
            file.writeText(metadata)
        }

        val builder = ProjectBuilder.builder()
        val project = builder.withProjectDir(directory).build()
        val task = project.tasks.register("trust", LocalTrustCheck::class.java).get()
        val result = File(directory, "build/trust.txt")
        task.verificationMetadata.from(file)
        task.settingsPluginApplied.set(false)
        task.localModeActive.set(true)
        task.signingKeyFingerprint.set("36F578E8AD2D4391E0FA6C18154C625FAD370063")
        task.continuousIntegration.set(false)
        task.effectiveVerificationMode.set("STRICT")
        task.result.set(result)
        return task to result
    }

    fun withTrusted(entries: String): String =
        "<verification-metadata><configuration><verify-signatures>true</verify-signatures>" +
            "<trusted-artifacts>$entries</trusted-artifacts></configuration></verification-metadata>"

    test("passes a build without verification metadata") {
        val (task, result) = checkOf(null)
        result.parentFile.mkdirs()

        task.check()

        result.readText() shouldBe "No gradle/verification-metadata.xml, nothing is verified.\n"
    }

    test("passes metadata that carries the rule and nothing broader") {
        val (task, result) = checkOf(withTrusted(TRUST_RULE_XML))
        result.parentFile.mkdirs()

        task.check()

        result.readText() shouldContain "admits local builds and nothing broader"
    }

    test("fails metadata without the rule, naming it") {
        val (task, _) = checkOf(withTrusted(""))

        val failure = shouldThrow<GradleException> { task.check() }

        failure.message.orEmpty() shouldContain "  - Local mode is on, but the trust rule for local builds is missing."
        failure.message.orEmpty() shouldContain "    Add inside <trusted-artifacts>: $TRUST_RULE_XML"
    }

    test("fails metadata with a broader exception for com.davils") {
        val broader = """<trust group="com.davils" version=".*" regex="true"/>"""
        val (task, _) = checkOf(withTrusted("$TRUST_RULE_XML$broader"))

        val failure = shouldThrow<GradleException> { task.check() }

        failure.message.orEmpty() shouldContain "may match com.davils artifacts beyond local builds"
        failure.message.orEmpty() shouldContain "Every other com.davils artifact stays verified by its signature."
    }

    test("passes metadata without the rule while local mode is off, as in CI after the pipeline removed it") {
        val (task, result) = checkOf(withTrusted(""))
        task.localModeActive.set(false)
        task.continuousIntegration.set(true)
        result.parentFile.mkdirs()

        task.check()

        result.readText() shouldContain "admits local builds and nothing broader"
    }

    test("holds the policy where the settings plugin is applied, even without the rule") {
        val (task, _) = checkOf(withTrusted("""<trust group="com.davils"/>"""))
        task.localModeActive.set(false)
        task.settingsPluginApplied.set(true)
        task.committedVerificationMode.set("off")

        val failure = shouldThrow<GradleException> { task.check() }

        failure.message.orEmpty() shouldContain "may match com.davils artifacts beyond local builds"
        failure.message.orEmpty() shouldContain "org.gradle.dependency.verification=off"
    }
})
