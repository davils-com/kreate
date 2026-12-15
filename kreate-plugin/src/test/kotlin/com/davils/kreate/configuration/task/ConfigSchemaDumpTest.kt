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
import io.kotest.matchers.file.shouldExist
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import org.gradle.api.GradleException
import org.gradle.testfixtures.ProjectBuilder
import java.io.File

private const val CATALOG_FIXTURES = "com.davils.kreate.configuration.schema.fixtures.CatalogFixturesKt"

class ConfigSchemaDumpTest : FunSpec({
    val workspace = tempdir()

    fun dumpTask(schemaDirectory: File, schemas: List<DeclaredSchema>): ConfigSchemaDump {
        val builder = ProjectBuilder.builder()
        builder.withProjectDir(workspace.freshDirectory("project"))
        val project = builder.build()
        val task = project.tasks.register("dump", ConfigSchemaDump::class.java).get()
        task.runtimeClasspath.from(testRunnerClasspath())
        task.schemas.set(schemas)
        task.schemaDirectory.set(schemaDirectory)
        return task
    }

    context("ConfigSchemaDump") {
        test("writes the export of every declared catalog into a directory named after it") {
            val directory = workspace.freshDirectory("schemas").resolve("config-schema")
            val schemas = listOf(DeclaredSchema("inventory", CATALOG_FIXTURES, "serverCatalog"))

            dumpTask(directory, schemas).execute()

            directory.resolve("inventory/versions.lock").readText() shouldContain "server 1 "
            directory.resolve("inventory/index.json").shouldExist()
            directory.resolve("inventory/server/v1/server.schema.json").shouldExist()
        }

        test("refuses to write a changed catalog that keeps its version, and leaves the export as it was") {
            val directory = workspace.freshDirectory("schemas").resolve("config-schema")
            dumpTask(directory, listOf(DeclaredSchema("inventory", CATALOG_FIXTURES, "serverCatalog"))).execute()
            val schema = directory.resolve("inventory/server/v1/server.schema.json")
            val recorded = schema.readText()
            val changed = listOf(DeclaredSchema("inventory", CATALOG_FIXTURES, "changedServerCatalog"))

            val failure = shouldThrow<GradleException> { dumpTask(directory, changed).execute() }

            failure.message shouldContain "The configuration catalog 'inventory' refuses its new export"
            failure.message shouldContain "  inventory: server: version 1, locked 1: "
            schema.readText() shouldBe recorded
        }

        test("creates the schema directory even when nothing is declared") {
            val directory = workspace.freshDirectory("schemas").resolve("config-schema")

            dumpTask(directory, emptyList()).execute()

            directory.shouldExist()
        }
    }
})
