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

package com.davils.kreate.cinterop.task

import com.davils.kreate.task.KreateTask
import com.davils.kreate.task.KreateTaskGroup
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.provider.ListProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.CacheableTask
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.OutputFile
import org.gradle.api.tasks.TaskAction

private const val SEPARATOR: String = " "

@CacheableTask
internal abstract class SystemInteropDefinition : KreateTask(
    "Writes the cinterop definition of a system interop.",
    KreateTaskGroup.C_INTEROP
) {
    @get:Input
    abstract val headers: ListProperty<String>

    @get:Input
    abstract val headerFilter: ListProperty<String>

    @get:Input
    abstract val packageName: Property<String>

    @get:Input
    abstract val compilerOptions: ListProperty<String>

    @get:OutputFile
    abstract val definitionFile: RegularFileProperty

    @TaskAction
    fun write() {
        val file = definitionFile.get().asFile
        file.parentFile.mkdirs()
        file.writeText(definitionText())
    }

    internal fun definitionText(): String {
        val lines = listOf(
            "headers = ${headers.get().joinToString(SEPARATOR)}",
            "headerFilter = ${headerFilter.get().joinToString(SEPARATOR)}",
            "package = ${packageName.get()}"
        )
        val options = compilerOptions.get()
        val compilerLine = options.takeIf { declared -> declared.isNotEmpty() }?.joinToString(SEPARATOR)
        val optional = listOfNotNull(compilerLine?.let { joined -> "compilerOpts = $joined" })
        return (lines + optional).joinToString(separator = "\n", postfix = "\n")
    }
}
