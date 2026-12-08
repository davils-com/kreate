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
package com.davils.kreate.toolchain.task

import com.davils.kreate.task.KreateTask
import com.davils.kreate.task.KreateTaskGroup
import com.davils.kreate.toolchain.install.ToolchainAudit
import org.gradle.api.GradleException
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.tasks.Internal
import org.gradle.api.tasks.TaskAction
import org.gradle.api.tasks.UntrackedTask

private const val DOWNLOADED_ITSELF: String = "The Kotlin/Native compiler downloaded %s itself, past dependency " +
    "verification. Delete them from %s and run the build again. If they come back, the compiler needs an archive " +
    "that Kreate does not resolve yet."

@UntrackedTask(because = "It audits the Kotlin/Native data directory, which may change between any two runs")
internal abstract class NativeToolchainGuard : KreateTask(
    "Fails the build when the Kotlin/Native compiler downloaded parts of its toolchain itself.",
    KreateTaskGroup.NATIVE_TOOLCHAIN
) {
    @get:Internal
    abstract val dependenciesDirectory: DirectoryProperty

    @TaskAction
    fun audit() {
        val dependencies = dependenciesDirectory.get().asFile.toPath()
        val foreign = ToolchainAudit.foreignEntries(dependencies)
        if (foreign.isEmpty()) return

        throw GradleException(DOWNLOADED_ITSELF.format(foreign.joinToString(", "), dependencies))
    }
}
