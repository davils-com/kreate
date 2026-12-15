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
import com.davils.kreate.configuration.schema.writeExport
import com.davils.kreate.task.KreateTask
import com.davils.kreate.task.KreateTaskGroup
import org.gradle.api.GradleException
import org.gradle.api.file.ConfigurableFileCollection
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.provider.ListProperty
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.InputFiles
import org.gradle.api.tasks.OutputDirectory
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction
import org.gradle.work.DisableCachingByDefault
import java.io.File

@DisableCachingByDefault(
    because = "Runs the project's own code to read a declaration, which a cached result would skip"
)
internal abstract class ConfigSchemaDump : KreateTask(
    "Writes the export of every declared configuration catalog of konfig-catalog 2.x.",
    KreateTaskGroup.CONFIGURATION
) {
    @get:InputFiles
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val runtimeClasspath: ConfigurableFileCollection

    @get:Input
    abstract val schemas: ListProperty<DeclaredSchema>

    @get:OutputDirectory
    abstract val schemaDirectory: DirectoryProperty

    @TaskAction
    fun execute() {
        val root = schemaDirectory.get().asFile
        root.mkdirs()

        SchemaReflection(runtimeClasspath.files).use { reflection ->
            schemas.get().forEach { declared -> dump(reflection, root, declared) }
        }
    }

    private fun dump(reflection: SchemaReflection, root: File, declared: DeclaredSchema) {
        val directory = declared.directoryIn(root)
        val plan = reflection.planOf(declared, directory)
        if (!plan.isAccepted) throw GradleException(refusedFailure(declared, refusalLinesOf(declared.name, plan)))
        writeExport(directory, plan.files)
    }

    private fun refusedFailure(declared: DeclaredSchema, lines: List<String>): String {
        val opening = listOf(
            "The configuration catalog '${declared.name}' refuses its new export, so nothing was written.",
            ""
        )
        val remedy = listOf(
            "",
            "A changed configuration needs a new version and the migration that leads to it; a version",
            "that was exported once never changes."
        )
        return (opening + lines + remedy).joinToString("\n")
    }
}
