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

import com.davils.kreate.testRunnerClasspath
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.collections.shouldContainAll
import io.kotest.matchers.collections.shouldNotBeEmpty
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldStartWith

private const val FIXTURES = "com.davils.kreate.configuration.schema.fixtures"
private const val CATALOG_FIXTURES = "$FIXTURES.CatalogFixturesKt"
private const val OBJECT_HOLDER = "$FIXTURES.SchemaHolder"
private const val PLAIN_HOLDER = "$FIXTURES.PlainHolder"
private const val CATALOG_CLASS = "com.davils.konfig.catalog.ConfigCatalog"
private const val SCHEMA_PATH = "server/v1/server.schema.json"

private fun <T> reflecting(block: (SchemaReflection) -> T): T =
    SchemaReflection(testRunnerClasspath()).use(block)

private fun classNameOf(accessor: String, holder: String = CATALOG_FIXTURES): String =
    reflecting { reflection -> reflection.declarationOf(holder, accessor).javaClass.name }

private fun SchemaReflection.catalogNamed(accessor: String): Any {
    val declaration = declarationOf(CATALOG_FIXTURES, accessor)
    return catalogOf(declaration, accessor)
}

private fun SchemaReflection.firstPlan(): CatalogPlan =
    planOf(catalogNamed("serverCatalog"), PreviousCatalog(lock = null, schemas = emptyMap()))

private fun previousOf(plan: CatalogPlan): PreviousCatalog {
    val texts = plan.files.associate { file -> file.path to file.text }
    val schemas = mapOf(SCHEMA_PATH to texts.getValue(SCHEMA_PATH))
    return PreviousCatalog(lock = texts.getValue(LOCK_FILE), schemas = schemas)
}

class SchemaReflectionTest : FunSpec({
    context("reading a declaration") {
        test("reads a declaration named the way a property is named") {
            classNameOf("serverCatalog") shouldBe CATALOG_CLASS
        }

        test("reads a declaration named the way a function is named") {
            classNameOf("changedServerCatalog") shouldBe CATALOG_CLASS
        }

        test("reads a declaration held by a Kotlin object") {
            classNameOf("clientCatalog", holder = OBJECT_HOLDER) shouldBe CATALOG_CLASS
        }

        test("names the accessor it looked for when there is none") {
            val failure = shouldThrow<IllegalArgumentException> {
                reflecting { reflection -> reflection.declarationOf(CATALOG_FIXTURES, "missing") }
            }

            failure.message shouldContain "no no-argument 'missing' or 'getMissing'"
        }

        test("names the class it looked for and the library the tasks read when it is not on the classpath") {
            val failure = shouldThrow<IllegalArgumentException> {
                reflecting { reflection -> reflection.declarationOf("com.example.Missing", "catalog") }
            }

            failure.message shouldContain "'com.example.Missing' is not on this project's runtime classpath"
            failure.message shouldContain "konfig-catalog 2.x"
        }

        test("refuses a declaration that answers with nothing") {
            val failure = shouldThrow<IllegalStateException> {
                reflecting { reflection -> reflection.declarationOf(CATALOG_FIXTURES, "unsetCatalog") }
            }

            failure.message shouldContain "answered with nothing"
        }

        test("refuses a holder that is neither a top level file nor a Kotlin object") {
            val failure = shouldThrow<IllegalArgumentException> {
                reflecting { reflection -> reflection.declarationOf(PLAIN_HOLDER, "catalog") }
            }

            failure.message shouldContain "has no instance to read the declaration from"
        }

        test("surfaces the exception an accessor throws as the cause, naming the accessor") {
            val failure = shouldThrow<IllegalStateException> {
                reflecting { reflection -> reflection.declarationOf(CATALOG_FIXTURES, "failingCatalog") }
            }

            failure.message shouldContain "CatalogFixturesKt.failingCatalog' threw while Kreate read it"
            failure.cause?.message shouldBe "the catalog could not be built"
        }
    }

    context("the catalog of konfig-catalog 2.x") {
        test("refuses a declaration that is no ConfigCatalog") {
            val failure = shouldThrow<IllegalArgumentException> {
                reflecting { reflection -> reflection.catalogNamed("notACatalog") }
            }

            failure.message shouldContain "need the ConfigCatalog of konfig-catalog 2.x"
        }

        test("accepts konfig-catalog 2.x and a version it cannot read") {
            requireSupportedCatalog("2.0.0")
            requireSupportedCatalog("2.4.1-SNAPSHOT")
            requireSupportedCatalog(null)
        }

        test("refuses a konfig-catalog of another major version") {
            val failure = shouldThrow<IllegalStateException> { requireSupportedCatalog("1.1.0") }

            failure.message shouldContain "konfig-catalog 1.1.0"
        }

        test("lists the ids of the catalog and the path of a schema") {
            val ids = reflecting { reflection -> reflection.entryIdsOf(reflection.catalogNamed("serverCatalog")) }
            val path = reflecting { reflection -> reflection.schemaPathOf("server", 1) }

            ids shouldBe listOf("server")
            path shouldBe SCHEMA_PATH
        }
    }

    context("planning an export") {
        test("accepts the first export and plans the lock, the index and the files of each version") {
            val plan = reflecting { reflection -> reflection.firstPlan() }

            plan.isAccepted shouldBe true
            plan.files.map { file -> file.path } shouldContainAll listOf(LOCK_FILE, "index.json", SCHEMA_PATH)
        }

        test("accepts an unchanged catalog against its own export") {
            val plan = reflecting { reflection ->
                val first = reflection.firstPlan()
                reflection.planOf(reflection.catalogNamed("serverCatalog"), previousOf(first))
            }

            plan.isAccepted shouldBe true
            plan.refusals.shouldBeEmpty()
        }

        test("refuses a changed schema that keeps its version, naming the id and the reason") {
            val plan = reflecting { reflection ->
                val first = reflection.firstPlan()
                reflection.planOf(reflection.catalogNamed("changedServerCatalog"), previousOf(first))
            }

            plan.isAccepted shouldBe false
            plan.refusals.shouldNotBeEmpty()
            plan.refusals.first() shouldStartWith "server: version 1, locked 1: "
        }

        test("reports the problems of a broken lock with their line") {
            val plan = reflecting { reflection ->
                val previous = PreviousCatalog(lock = "format 1\nnot a locked version\n", schemas = emptyMap())
                reflection.planOf(reflection.catalogNamed("serverCatalog"), previous)
            }

            plan.isAccepted shouldBe false
            plan.lockProblems.first() shouldStartWith "line "
        }
    }

    context("the outcome of a dry run") {
        test("reports a parsed text as loading and a refused one with its diagnostics") {
            val outcomes = reflecting { reflection ->
                val results = reflection.declarationOf(CATALOG_FIXTURES, "configurationResults")
                reflection.outcomesOf(results)
            }

            outcomes.map { outcome -> outcome.path to outcome.isLoadable } shouldBe listOf(
                "config/server.yaml" to true,
                "config/listed.yaml" to false
            )
            outcomes.last().problems.shouldNotBeEmpty()
            outcomes.first().problems.shouldBeEmpty()
        }

        test("refuses results that are not keyed by the path of their file") {
            val failure = shouldThrow<IllegalArgumentException> {
                reflecting { reflection ->
                    reflection.outcomesOf(reflection.declarationOf(CATALOG_FIXTURES, "listedResults"))
                }
            }

            failure.message shouldContain "a map from the path of each configuration file"
        }

        test("names the lock file in the lines of a refused plan") {
            val plan = CatalogPlan(emptyList(), listOf("server: refused"), listOf("line 2: broken"))

            val lines = refusalLinesOf("inventory", plan)

            lines shouldContain "  inventory: versions.lock line 2: broken"
            lines shouldContain "  inventory: server: refused"
        }
    }
})
