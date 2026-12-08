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

import com.davils.kreate.archive.ArchiveExtractor
import com.davils.kreate.archive.ArchiveLimits
import com.davils.kreate.digest.Sha256
import com.davils.kreate.task.KreateTask
import com.davils.kreate.task.KreateTaskGroup
import com.davils.kreate.toolchain.install.ResolvedArchive
import com.davils.kreate.toolchain.install.ToolchainInstaller
import org.gradle.api.GradleException
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.provider.ListProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.Internal
import org.gradle.api.tasks.TaskAction
import org.gradle.api.tasks.UntrackedTask
import java.io.File

private const val MAX_TOOLCHAIN_BYTES: Long = 16L * 1024 * 1024 * 1024

private const val MAX_TOOLCHAIN_ENTRIES: Int = 1_000_000

private val TOOLCHAIN_LIMITS: ArchiveLimits = ArchiveLimits(
    maxExtractedBytes = MAX_TOOLCHAIN_BYTES,
    maxEntries = MAX_TOOLCHAIN_ENTRIES
)

private const val MISSING_REPOSITORY: String =
    "The project has a Kotlin/Native target, but the build declares no repository for its toolchain, so " +
        "Gradle cannot verify LLVM, the sysroots, libffi and lldb before the compiler uses them. Apply the " +
        "plugin com.davils.kreate.settings in settings.gradle.kts and declare the repository inside " +
        "dependencyResolutionManagement { repositories { } }: kreateSettings.nativeToolchainRepository(this)"

private const val UNSUPPORTED_HOST: String =
    "Kreate verifies the Kotlin/Native toolchain only on macOS on ARM64, Linux on x86_64 and Windows on " +
        "x86_64. This host is none of them, so the compiler would download its toolchain unverified, and no " +
        "native task runs here. Build the native targets on one of those hosts."

private const val REMOVED_FOREIGN: String = "Removed %s from %s: the Kotlin/Native compiler had downloaded " +
    "them itself, past dependency verification."

@UntrackedTask(because = "It installs into the Kotlin/Native data directory, which it checks on every run")
internal abstract class NativeToolchainInstall : KreateTask(
    "Installs the verified Kotlin/Native toolchain into the Kotlin/Native data directory.",
    KreateTaskGroup.NATIVE_TOOLCHAIN
) {
    @get:Input
    abstract val repositoryMissing: Property<Boolean>

    @get:Input
    abstract val hostSupported: Property<Boolean>

    @get:Internal
    abstract val archiveNames: ListProperty<String>

    @get:Internal
    abstract val archiveFiles: ListProperty<File>

    @get:Internal
    abstract val dependenciesDirectory: DirectoryProperty

    @TaskAction
    fun install() {
        if (!hostSupported.get()) throw GradleException(UNSUPPORTED_HOST)
        if (repositoryMissing.get()) throw GradleException(MISSING_REPOSITORY)

        val names = archiveNames.get()
        val files = archiveFiles.get()
        check(names.size == files.size) { "The toolchain archives and their names do not match." }
        val archives = names.zip(files) { name, file ->
            val path = file.toPath()
            ResolvedArchive(name, path, Sha256.hexOf(path))
        }
        val dependencies = dependenciesDirectory.get().asFile.toPath()
        val installer = ToolchainInstaller(dependencies, ArchiveExtractor(TOOLCHAIN_LIMITS))
        val removed = installer.install(archives)
        if (removed.isNotEmpty()) logger.warn(REMOVED_FOREIGN.format(removed.joinToString(", "), dependencies))
        logger.info("Kotlin/Native toolchain: ${archives.size} verified archive(s) in $dependencies")
    }
}
