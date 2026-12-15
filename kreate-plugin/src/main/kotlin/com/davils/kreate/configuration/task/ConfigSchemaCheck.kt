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

package com.davils.kreate.configuration.task

import com.davils.kreate.configuration.schema.DeclaredSchema
import com.davils.kreate.configuration.schema.SchemaReflection
import com.davils.kreate.configuration.schema.directoryIn
import com.davils.kreate.configuration.schema.planOf
import com.davils.kreate.configuration.schema.refusalLinesOf
import com.davils.kreate.configuration.schema.unrecordedFilesIn
import com.davils.kreate.task.KreateTask
import com.davils.kreate.task.KreateTaskGroup
import org.gradle.api.GradleException
import org.gradle.api.file.ConfigurableFileCollection
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.provider.ListProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.InputFiles
import org.gradle.api.tasks.Internal
import org.gradle.api.tasks.OutputFile
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction
import org.gradle.work.DisableCachingByDefault
import java.io.File

private const val COMPATIBLE_SUMMARY = "compatible"

@DisableCachingByDefault(
    because = "Runs the project's own code to read a declaration, which a cached result would skip"
)
internal abstract class ConfigSchemaCheck : KreateTask(
    "Verifies that every configuration catalog accepts its export and that the export is recorded.",
    KreateTaskGroup.CONFIGURATION
) {
    @get:InputFiles
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val runtimeClasspath: ConfigurableFileCollection

    @get:Input
    abstract val schemas: ListProperty<DeclaredSchema>

    @get:InputFiles
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val expectedExports: ConfigurableFileCollection

    @get:Internal
    abstract val schemaDirectory: DirectoryProperty

    @get:Input
    abstract val dumpTaskPath: Property<String>

    @get:OutputFile
    abstract val outcomeFile: RegularFileProperty

    @TaskAction
    fun execute() {
        val root = schemaDirectory.get().asFile
        val findings = SchemaReflection(runtimeClasspath.files).use { reflection ->
            schemas.get().flatMap { declared -> findingsOf(reflection, root, declared) }
        }

        recordOutcome(findings)
        if (findings.isEmpty()) return

        throw GradleException(failureOf(findings))
    }

    private fun findingsOf(reflection: SchemaReflection, root: File, declared: DeclaredSchema): List<String> {
        val directory = declared.directoryIn(root)
        val plan = reflection.planOf(declared, directory)
        if (!plan.isAccepted) return refusalLinesOf(declared.name, plan)

        val unrecorded = unrecordedFilesIn(directory, plan.files)
        return unrecorded.map { path -> "  ${declared.name}: $path is not recorded as the catalog exports it" }
    }

    private fun failureOf(findings: List<String>): String {
        val opening = listOf(
            "A configuration catalog refuses its export, or the export is not the one recorded.",
            ""
        )
        val remedy = listOf(
            "",
            "A refused configuration needs a new version and the migration that leads to it. An export",
            "that is only not recorded yet is written by the dump; commit the result:",
            "",
            "    ./gradlew ${dumpTaskPath.get()}"
        )
        return (opening + findings + remedy).joinToString("\n")
    }

    private fun recordOutcome(findings: List<String>) {
        val marker = outcomeFile.get().asFile
        marker.parentFile.mkdirs()
        marker.writeText(summaryOf(findings))
    }

    private fun summaryOf(findings: List<String>): String {
        if (findings.isEmpty()) return COMPATIBLE_SUMMARY
        return findings.joinToString("\n")
    }
}
