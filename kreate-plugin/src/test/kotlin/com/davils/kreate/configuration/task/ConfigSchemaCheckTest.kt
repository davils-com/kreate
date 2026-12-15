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
import com.davils.kreate.freshDirectory
import com.davils.kreate.testRunnerClasspath
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.engine.spec.tempdir
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import org.gradle.api.GradleException
import org.gradle.api.Project
import org.gradle.testfixtures.ProjectBuilder
import java.io.File

private const val CATALOG_FIXTURES = "com.davils.kreate.configuration.schema.fixtures.CatalogFixturesKt"
private const val DUMP_PATH = ":kreateConfigSchemaDump"

class ConfigSchemaCheckTest : FunSpec({
    val workspace = tempdir()

    fun project(): Project {
        val builder = ProjectBuilder.builder()
        builder.withProjectDir(workspace.freshDirectory("project"))
        return builder.build()
    }

    fun dump(schemaDirectory: File) {
        val tasks = project().tasks
        val task = tasks.register("dump", ConfigSchemaDump::class.java).get()
        task.runtimeClasspath.from(testRunnerClasspath())
        task.schemas.set(listOf(DeclaredSchema("inventory", CATALOG_FIXTURES, "serverCatalog")))
        task.schemaDirectory.set(schemaDirectory)
        task.execute()
    }

    fun checkTask(schemaDirectory: File, accessor: String = "serverCatalog"): ConfigSchemaCheck {
        val tasks = project().tasks
        val task = tasks.register("check", ConfigSchemaCheck::class.java).get()
        task.runtimeClasspath.from(testRunnerClasspath())
        task.schemas.set(listOf(DeclaredSchema("inventory", CATALOG_FIXTURES, accessor)))
        task.schemaDirectory.set(schemaDirectory)
        task.dumpTaskPath.set(DUMP_PATH)
        task.outcomeFile.set(schemaDirectory.resolve("outcome/schema-check.txt"))
        return task
    }

    fun outcomeOf(task: ConfigSchemaCheck): String {
        val outcome = task.outcomeFile.get()
        return outcome.asFile.readText()
    }

    context("ConfigSchemaCheck") {
        test("records a compatible outcome when the recorded export is the one the catalog plans") {
            val directory = workspace.freshDirectory("schemas")
            dump(directory)
            val task = checkTask(directory)

            task.execute()

            outcomeOf(task) shouldBe "compatible"
        }

        test("fails on a changed schema that keeps its version, records it and names the reason") {
            val directory = workspace.freshDirectory("schemas")
            dump(directory)
            val task = checkTask(directory, accessor = "changedServerCatalog")

            val failure = shouldThrow<GradleException> { task.execute() }

            failure.message shouldContain "A configuration catalog refuses its export"
            failure.message shouldContain "  inventory: server: version 1, locked 1: "
            outcomeOf(task) shouldContain "  inventory: server: version 1, locked 1: "
        }

        test("fails when the export has not been recorded yet and names the dump task") {
            val directory = workspace.freshDirectory("schemas")
            val task = checkTask(directory)

            val failure = shouldThrow<GradleException> { task.execute() }

            failure.message shouldContain "  inventory: versions.lock is not recorded as the catalog exports it"
            failure.message shouldContain "./gradlew $DUMP_PATH"
        }

        test("fails on a broken lock with the line of each problem") {
            val directory = workspace.freshDirectory("schemas")
            dump(directory)
            directory.resolve("inventory/versions.lock").appendText("not a locked version\n")
            val task = checkTask(directory)

            val failure = shouldThrow<GradleException> { task.execute() }

            failure.message shouldContain "  inventory: versions.lock line "
        }
    }
})
