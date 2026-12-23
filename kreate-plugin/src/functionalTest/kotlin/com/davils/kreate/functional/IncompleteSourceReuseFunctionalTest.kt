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
package com.davils.kreate.functional

import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import org.gradle.testkit.runner.TaskOutcome
import java.net.InetAddress
import java.net.InetSocketAddress

private const val HTTP_OK: Int = 200

private const val HTTP_NOT_FOUND: Int = 404

private const val STANDARD_PATH: String = "/ecma-404"

private const val INGEST: String = "kreateAssuranceIngest"

private val DOCUMENTS_OF_NETWORK_SOURCES: Map<String, String> = mapOf(
    "kreateAdvisoryAudit" to "osv",
    "kreateDependencyTrust" to "trust",
    "kreateDependencyConfusion" to "confusion",
    "kreateDependencyOutdated" to "outdated",
    "kreateStandardsAudit" to "standards"
)

private fun HttpExchange.answer(status: Int, text: String) {
    val body = text.toByteArray()
    sendResponseHeaders(status, body.size.toLong())
    responseBody.use { stream -> stream.write(body) }
}

private fun KreateBuildFixture.document(name: String): String =
    file("build/kreate/assurance/documents/$name.json").readText()

class IncompleteSourceReuseFunctionalTest : FunSpec({
    val workspace = kreateWorkspace()
    val server = HttpServer.create(InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0)
    server.createContext("/") { exchange -> exchange.answer(HTTP_NOT_FOUND, "Not found") }
    server.createContext(STANDARD_PATH) { exchange -> exchange.answer(HTTP_OK, "The JSON syntax.") }
    server.createContext("/v1/querybatch") { exchange ->
        val query = exchange.requestBody.readBytes().decodeToString()
        val entries = query.split("\"ecosystem\"").drop(1)
        exchange.answer(HTTP_OK, """{"results":[${entries.joinToString(",") { "{}" }}]}""")
    }
    server.start()
    afterSpec { server.stop(0) }

    val address = "http://${server.address.address.hostAddress}:${server.address.port}"
    val network = arrayOf("-Pkreate.network.osvUrl=$address", "-Pkreate.network.depsDevUrl=$address")

    fun newBuild(): KreateBuildFixture {
        val fixture = KreateBuildFixture.createIn(workspace)
        fixture.writeSettings()
        fixture.writeBuild(
            kreateBlock = """
                ${KreateBuildFixture.platformBlock}

                assurance {
                    enabled = true
                    advisories { enabled = true }
                    trust { enabled = true }
                    confusion {
                        enabled = true
                        checkPublicRepository = true
                        publicRepository = "$address"
                    }
                    dependencyPolicy {
                        enabled = true
                        checkOutdated = true
                    }
                    standards {
                        enabled = true
                        document("ECMA-404") { reviewEvery = Duration.ofDays(3650); url = "$address$STANDARD_PATH" }
                    }
                }
            """.trimIndent(),
            extra = """dependencies { implementation("org.apache.commons:commons-lang3:3.14.0") }"""
        )
        val script = fixture.file("build.gradle.kts")
        fixture.write("build.gradle.kts", "import java.time.Duration\n\n" + script.readText())
        return fixture
    }

    context("a source of findings") {
        test("that could not reach its service runs again, and only a finished one is reused") {
            val fixture = newBuild()
            val sources = DOCUMENTS_OF_NETWORK_SOURCES.keys.toTypedArray()
            fixture.build("dependencies", "--configuration", "runtimeClasspath")
            fixture.build(*sources, "--offline", *network)
            val unreachable = DOCUMENTS_OF_NETWORK_SOURCES.mapValues { (_, name) -> fixture.document(name) }

            val reachable = fixture.build(*sources, *network)
            val unchanged = fixture.build(*sources, *network)

            DOCUMENTS_OF_NETWORK_SOURCES.forEach { (task, name) ->
                unreachable.getValue(task) shouldContain "\"INCOMPLETE\""
                reachable.task(":$task")?.outcome shouldBe TaskOutcome.SUCCESS
                fixture.document(name) shouldContain "\"COMPLETE\""
                unchanged.task(":$task")?.outcome shouldBe TaskOutcome.UP_TO_DATE
            }
            unchanged.output shouldContain "Reusing configuration cache."
        }

        test("that had nothing to check is reused") {
            val fixture = newBuild()
            fixture.build(INGEST)

            val second = fixture.build(INGEST)

            fixture.document("quality") shouldContain "\"SKIPPED\""
            second.task(":$INGEST")?.outcome shouldBe TaskOutcome.UP_TO_DATE
        }
    }
})
