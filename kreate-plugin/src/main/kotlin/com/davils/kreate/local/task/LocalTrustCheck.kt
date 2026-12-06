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

import com.davils.kreate.local.verification.TrustCheckContext
import com.davils.kreate.local.verification.TrustProblem
import com.davils.kreate.local.verification.auditVerificationMetadata
import com.davils.kreate.settings.local.VERIFICATION_METADATA_PATH
import com.davils.kreate.task.KreateTask
import com.davils.kreate.task.KreateTaskGroup
import org.gradle.api.GradleException
import org.gradle.api.file.ConfigurableFileCollection
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.CacheableTask
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.InputFiles
import org.gradle.api.tasks.Optional
import org.gradle.api.tasks.OutputFile
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction

@CacheableTask
internal abstract class LocalTrustCheck : KreateTask(
    "Checks that $VERIFICATION_METADATA_PATH admits local builds of com.davils and nothing broader.",
    KreateTaskGroup.LOCAL
) {
    @get:InputFiles
    @get:PathSensitive(PathSensitivity.RELATIVE)
    public abstract val verificationMetadata: ConfigurableFileCollection

    @get:Input
    public abstract val settingsPluginApplied: Property<Boolean>

    @get:Input
    public abstract val localModeActive: Property<Boolean>

    @get:Input
    public abstract val signingKeyFingerprint: Property<String>

    @get:Input
    @get:Optional
    public abstract val committedVerificationMode: Property<String>

    @get:Input
    public abstract val continuousIntegration: Property<Boolean>

    @get:Input
    public abstract val effectiveVerificationMode: Property<String>

    @get:OutputFile
    public abstract val result: RegularFileProperty

    @TaskAction
    public fun check() {
        val output = result.get().asFile
        val metadata = verificationMetadata.files.firstOrNull { candidate -> candidate.isFile }
        if (metadata == null) {
            output.writeText("No $VERIFICATION_METADATA_PATH, nothing is verified.\n")
            return
        }

        val problems = auditVerificationMetadata(metadata.readBytes(), contextOf())
        if (problems.isNotEmpty()) throw GradleException(failureOf(problems))

        output.writeText("$VERIFICATION_METADATA_PATH admits local builds and nothing broader.\n")
    }

    private fun contextOf(): TrustCheckContext = TrustCheckContext(
        settingsPluginApplied = settingsPluginApplied.get(),
        localModeActive = localModeActive.get(),
        davilsKeyFingerprint = signingKeyFingerprint.get(),
        committedVerificationMode = committedVerificationMode.orNull,
        continuousIntegration = continuousIntegration.get(),
        effectiveVerificationMode = effectiveVerificationMode.get()
    )

    private fun failureOf(problems: List<TrustProblem>): String = buildString {
        appendLine("$VERIFICATION_METADATA_PATH does not admit local builds the way Kreate requires:")
        problems.forEach { problem ->
            appendLine()
            appendLine("  - ${problem.summary}")
            appendLine("    ${problem.fix}")
        }
        appendLine()
        append(
            "Local builds of com.davils are unsigned, so exactly one rule admits them, and it matches only " +
                "versions ending in -local-SNAPSHOT, which no remote repository may serve. Every other " +
                "com.davils artifact stays verified by its signature."
        )
    }
}
