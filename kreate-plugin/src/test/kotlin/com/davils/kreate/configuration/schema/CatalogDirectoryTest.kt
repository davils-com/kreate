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

package com.davils.kreate.configuration.schema

import com.davils.kreate.freshDirectory
import com.davils.kreate.testRunnerClasspath
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.engine.spec.tempdir
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.maps.shouldBeEmpty
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain

private const val CATALOG_FIXTURES = "com.davils.kreate.configuration.schema.fixtures.CatalogFixturesKt"

private const val LOCK: String = """# The frozen versions of the configuration catalog.
format 1
gateway 1 aa
server 1 bb
server 3 cc
server 2 dd
"""

class CatalogDirectoryTest : FunSpec({
    val workspace = tempdir()

    context("the lock") {
        test("takes the highest locked version of every id and skips comments and the format line") {
            highestVersionsOf(LOCK) shouldBe mapOf("gateway" to 1, "server" to 3)
        }

        test("finds nothing without a lock") {
            highestVersionsOf(null).shouldBeEmpty()
        }
    }

    context("the previous export") {
        test("reads the lock and the schema of the highest locked version of every entry") {
            val directory = workspace.freshDirectory("catalog")
            directory.resolve(LOCK_FILE).writeText("format 1\nserver 2 aa\nserver 1 bb\n")
            val schema = directory.resolve("server/v2/server.schema.json")
            schema.parentFile.mkdirs()
            schema.writeText("{}")

            val previous = SchemaReflection(testRunnerClasspath()).use { reflection ->
                val catalog = reflection.declarationOf(CATALOG_FIXTURES, "serverCatalog")
                reflection.previousIn(directory, catalog)
            }

            previous.lock shouldBe "format 1\nserver 2 aa\nserver 1 bb\n"
            previous.schemas shouldBe mapOf("server/v2/server.schema.json" to "{}")
        }

        test("has neither a lock nor schemas before the first export") {
            val directory = workspace.freshDirectory("catalog")

            val previous = SchemaReflection(testRunnerClasspath()).use { reflection ->
                val catalog = reflection.declarationOf(CATALOG_FIXTURES, "serverCatalog")
                reflection.previousIn(directory, catalog)
            }

            previous.lock shouldBe null
            previous.schemas.shouldBeEmpty()
        }
    }

    context("the files of an export") {
        test("writes every file below the directory and then finds all of them recorded") {
            val directory = workspace.freshDirectory("catalog")
            val files = listOf(
                ExportedFile(LOCK_FILE, "format 1\n"),
                ExportedFile("server/v1/server.yaml", "port: 1\n")
            )

            writeExport(directory, files)

            directory.resolve("server/v1/server.yaml").readText() shouldBe "port: 1\n"
            unrecordedFilesIn(directory, files).shouldBeEmpty()
        }

        test("finds a missing file and a changed one unrecorded") {
            val directory = workspace.freshDirectory("catalog")
            directory.resolve(LOCK_FILE).writeText("format 0\n")
            val files = listOf(ExportedFile(LOCK_FILE, "format 1\n"), ExportedFile("index.json", "{}"))

            unrecordedFilesIn(directory, files) shouldBe listOf(LOCK_FILE, "index.json")
        }

        test("refuses a path that leaves the directory") {
            val directory = workspace.freshDirectory("catalog")

            val failure = shouldThrow<IllegalArgumentException> { fileIn(directory, "../outside.json") }

            failure.message shouldContain "leaves the schema directory"
        }
    }
})
