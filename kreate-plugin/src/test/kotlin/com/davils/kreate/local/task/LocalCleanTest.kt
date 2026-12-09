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

import com.davils.kreate.capturedLogOf
import com.davils.kreate.freshDirectory
import com.davils.kreate.settings.local.LocalLibrary
import com.davils.kreate.settings.local.LocalModule
import com.davils.kreate.settings.local.STATE_EXTENSION
import com.davils.kreate.settings.local.groupDirectory
import com.davils.kreate.settings.local.moduleDirectory
import com.davils.kreate.settings.local.writeLocalLibrary
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.engine.spec.tempdir
import io.kotest.matchers.file.shouldExist
import io.kotest.matchers.file.shouldNotExist
import io.kotest.matchers.string.shouldContain
import kotlinx.coroutines.runInterruptible
import org.gradle.testfixtures.ProjectBuilder
import java.io.File
import java.nio.file.Files

private const val VERSION = "1.0.0-local-SNAPSHOT"
private const val GROUP = "com.acme"

class LocalCleanTest : FunSpec({
    val workspace = tempdir()

    fun library(name: String): LocalLibrary = LocalLibrary(
        library = name,
        group = GROUP,
        repository = File("/work/$name"),
        version = VERSION,
        publishedAt = null,
        kreateVersion = "4.0.0",
        modules = listOf(LocalModule(GROUP, name))
    )

    fun installed(repository: File, module: String, version: String): File {
        val directory = moduleDirectory(repository, LocalModule(GROUP, module), version)
        directory.mkdirs()
        directory.resolve("$module-$version.jar").writeText("")
        return directory
    }

    fun cleanTask(state: File, repository: File, sweepAll: Boolean, isCi: Boolean): LocalClean {
        val builder = ProjectBuilder.builder()
        builder.withProjectDir(workspace.freshDirectory("project"))
        val project = builder.build()
        val task = project.tasks.register("clean", LocalClean::class.java).get()
        task.stateDirectory.set(state)
        task.mavenLocal.set(repository)
        task.sweepAll.set(sweepAll)
        task.continuousIntegration.set(isCi)
        return task
    }

    context("LocalClean") {
        test("refuses to run in CI") {
            val state = workspace.freshDirectory("state")
            val repository = workspace.freshDirectory("m2")
            val task = cleanTask(state, repository, sweepAll = false, isCi = true)

            val failure = shouldThrow<IllegalStateException> { task.clean() }

            failure.message shouldContain "must not run in CI"
        }

        test("removes the one recorded publication, its record and the emptied state directory") {
            val state = workspace.freshDirectory("state")
            val repository = workspace.freshDirectory("m2")
            writeLocalLibrary(state, library("core"))
            val published = installed(repository, "core", VERSION)
            val task = cleanTask(state, repository, sweepAll = false, isCi = false)

            val log = capturedLogOf { task.clean() }

            published.shouldNotExist()
            groupDirectory(repository, GROUP).shouldNotExist()
            state.shouldNotExist()
            log shouldContain "Removed 1 directory and 1 record(s)."
        }

        test("does not follow a directory link out of the Maven repository")
            .config(enabledIf = { File.separatorChar == '/' }) {
                val state = workspace.freshDirectory("state")
                val repository = workspace.freshDirectory("m2")
                val outside = workspace.freshDirectory("outside")
                val precious = outside.resolve("precious.txt")
                precious.writeText("keep")
                writeLocalLibrary(state, library("core"))
                val published = installed(repository, "core", VERSION)
                runInterruptible { Files.createSymbolicLink(published.resolve("link").toPath(), outside.toPath()) }

                cleanTask(state, repository, sweepAll = false, isCi = false).clean()

                published.shouldNotExist()
                precious.shouldExist()
            }

        test("leaves a publication alone that resolves outside the Maven repository")
            .config(enabledIf = { File.separatorChar == '/' }) {
                val state = workspace.freshDirectory("state")
                val repository = workspace.freshDirectory("m2")
                val outside = workspace.freshDirectory("outside")
                val precious = outside.resolve("precious.txt")
                precious.writeText("keep")
                writeLocalLibrary(state, library("core"))
                val published = moduleDirectory(repository, LocalModule(GROUP, "core"), VERSION)
                published.parentFile.mkdirs()
                runInterruptible { Files.createSymbolicLink(published.toPath(), outside.toPath()) }

                cleanTask(state, repository, sweepAll = false, isCi = false).clean()

                precious.shouldExist()
            }

        test("leaves other snapshots of the group alone unless asked to sweep") {
            val state = workspace.freshDirectory("state")
            val repository = workspace.freshDirectory("m2")
            writeLocalLibrary(state, library("core"))
            installed(repository, "core", VERSION)
            val stale = installed(repository, "core", "0.9.0-SNAPSHOT")
            val task = cleanTask(state, repository, sweepAll = false, isCi = false)

            capturedLogOf { task.clean() }

            stale.shouldExist()
        }

        test("sweeps every snapshot of the recorded groups when asked to") {
            val state = workspace.freshDirectory("state")
            val repository = workspace.freshDirectory("m2")
            writeLocalLibrary(state, library("core"))
            installed(repository, "core", VERSION)
            val stale = installed(repository, "core", "0.9.0-SNAPSHOT")
            val release = installed(repository, "core", "0.8.0")
            val task = cleanTask(state, repository, sweepAll = true, isCi = false)

            val log = capturedLogOf { task.clean() }

            stale.shouldNotExist()
            release.shouldExist()
            log shouldContain "Removed 2 directories and 1 record(s)."
        }

        test("never sweeps beyond the recorded groups, whatever a record claims") {
            val state = workspace.freshDirectory("state")
            val repository = workspace.freshDirectory("m2")
            val modules = listOf(LocalModule(".", "core"), LocalModule(GROUP, "core"))
            val traversing = library("core").copy(modules = modules)
            writeLocalLibrary(state, traversing)
            installed(repository, "core", VERSION)
            val foreign = moduleDirectory(repository, LocalModule("org.other", "lib"), "2.0.0-SNAPSHOT")
            foreign.mkdirs()
            foreign.resolve("lib-2.0.0-SNAPSHOT.jar").writeText("")
            val task = cleanTask(state, repository, sweepAll = true, isCi = false)

            capturedLogOf { task.clean() }

            foreign.shouldExist()
        }

        test("keeps a state directory that still holds other files") {
            val state = workspace.freshDirectory("state")
            val repository = workspace.freshDirectory("m2")
            writeLocalLibrary(state, library("core"))
            state.resolve("notes.txt").writeText("keep")
            installed(repository, "core", VERSION)
            val task = cleanTask(state, repository, sweepAll = false, isCi = false)

            capturedLogOf { task.clean() }

            state.resolve("notes.txt").shouldExist()
        }

        test("removes a record of an older Kreate together with its plain snapshot") {
            val state = workspace.freshDirectory("state")
            val repository = workspace.freshDirectory("m2")
            val record = File(state, "$GROUP.old$STATE_EXTENSION")
            record.writeText("library=old\ngroup=$GROUP\nversion=1.0.0-SNAPSHOT\nmodules=$GROUP:old\n")
            val published = installed(repository, "old", "1.0.0-SNAPSHOT")
            val task = cleanTask(state, repository, sweepAll = false, isCi = false)

            capturedLogOf { task.clean() }

            published.shouldNotExist()
            record.shouldNotExist()
        }
    }
})
