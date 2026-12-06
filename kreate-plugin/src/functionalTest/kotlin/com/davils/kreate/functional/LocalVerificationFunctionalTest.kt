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

import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import java.io.File

private const val LIBRARY: String = "com.davils.fixture:library"

private val TRUST_RULE: String = KreateBuildFixture.LOCAL_TRUST_RULE

class LocalVerificationFunctionalTest : FunSpec({

    val workspace = kreateWorkspace()

    fun producer(): KreateBuildFixture {
        val fixture = KreateBuildFixture.createIn(workspace)
        fixture.writeSettings("library")
        fixture.writeBuild(
            kreateBlock = """
                project {
                    name = "library"
                    version { property = "library.version" }
                    publish {
                        enabled = true
                        repositories { gitlab { enabled = true } }
                    }
                }
                ${KreateBuildFixture.platformBlock}
            """.trimIndent()
        )
        val build = fixture.file("build.gradle.kts")
        build.writeText(build.readText().replace("group = \"com.example\"", "group = \"com.davils.fixture\""))
        fixture.write("gradle.properties", "library.version=1.1.0")
        fixture.writeKotlin("Library.kt", "class Library")
        return fixture
    }

    fun published(): KreateBuildFixture {
        val library = producer()
        library.build("kreateLocalPublish")
        return library
    }

    fun fakeRemoteServingALocalVersion(): File {
        val remote = File(workspace, "fake-remote-${System.nanoTime()}")
        val version = File(remote, "com/davils/fixture/library/1.1.0-local-SNAPSHOT")
        version.mkdirs()
        File(version, "library-1.1.0-local-SNAPSHOT.pom").writeText(
            """
            <project xmlns="http://maven.apache.org/POM/4.0.0">
              <modelVersion>4.0.0</modelVersion>
              <groupId>com.davils.fixture</groupId>
              <artifactId>library</artifactId>
              <version>1.1.0-local-SNAPSHOT</version>
            </project>
            """.trimIndent()
        )
        File(version, "library-1.1.0-local-SNAPSHOT.jar").writeText("served by the fake remote")
        return remote
    }

    fun repositoriesBlock(remote: File, declaresLocal: Boolean, handsLocalToExclusiveContent: Boolean): String {
        val declaration = "val kreateLocal = kreateSettings.localRepository(this)".takeIf { declaresLocal }.orEmpty()
        val exclusive = "fakeRemote, kreateLocal".takeIf { handsLocalToExclusiveContent } ?: "fakeRemote"
        return """
            val fakeRemote = maven("${remote.toURI()}") { name = "FakeRemote" }
            $declaration

            exclusiveContent {
                forRepositories(*listOfNotNull($exclusive).toTypedArray())
                filter { includeGroupAndSubgroups("com.davils") }
            }
        """.trimIndent()
    }

    fun KreateBuildFixture.writeVerificationMetadata(trust: String) {
        write(
            "gradle/verification-metadata.xml",
            """
            <?xml version="1.0" encoding="UTF-8"?>
            <verification-metadata xmlns="https://schema.gradle.org/dependency-verification">
               <configuration>
                  <verify-metadata>true</verify-metadata>
                  <verify-signatures>true</verify-signatures>
                  <key-servers enabled="false"/>
                  <trusted-artifacts>
                     $trust
                  </trusted-artifacts>
               </configuration>
               <components/>
            </verification-metadata>
            """.trimIndent()
        )
    }

    fun consumer(
        producer: KreateBuildFixture,
        trust: String = TRUST_RULE,
        declaresLocal: Boolean = true,
        handsLocalToExclusiveContent: Boolean = true
    ): KreateBuildFixture {
        val fixture = KreateBuildFixture.createIn(workspace)
        fixture.resolvingFrom(producer)
        val remote = fakeRemoteServingALocalVersion()
        val repositories = repositoriesBlock(remote, declaresLocal, handsLocalToExclusiveContent)
        fixture.write(
            "settings.gradle.kts",
            """
            pluginManagement {
                repositories {
                    gradlePluginPortal()
                }
            }

            plugins {
                id("com.davils.kreate.settings")
            }

            dependencyResolutionManagement {
                repositoriesMode = RepositoriesMode.FAIL_ON_PROJECT_REPOS

                repositories {
            ${repositories.prependIndent("        ")}
                }
            }

            rootProject.name = "consumer"
            """.trimIndent()
        )
        fixture.write("gradle.properties", "org.gradle.dependency.verification=strict")
        fixture.writeVerificationMetadata(trust)
        fixture.write(
            "build.gradle.kts",
            """
            val library = configurations.create("library") { isTransitive = false }

            dependencies {
                library("$LIBRARY:1.1.0")
            }

            tasks.register("printResolved") {
                val files = library.incoming.files
                val resolved = library.incoming.resolutionResult.rootComponent.map { root ->
                    root.dependencies
                        .filterIsInstance<org.gradle.api.artifacts.result.ResolvedDependencyResult>()
                        .map { it.selected.moduleVersion?.toString() }
                }
                doLast {
                    resolved.get().forEach { println("RESOLVED ${'$'}it") }
                    files.forEach { println("FILE ${'$'}{it.readText().take(40)}") }
                }
            }
            """.trimIndent()
        )
        return fixture
    }

    context("a build with FAIL_ON_PROJECT_REPOS, exclusiveContent and strict signature verification") {

        test("resolves the local build through the trust rule, never the remote that serves the same version") {
            val app = consumer(published())

            val result = app.build("printResolved")

            result.output shouldContain "RESOLVED $LIBRARY:1.1.0-local-SNAPSHOT"
            result.output shouldNotContain "served by the fake remote"
        }

        test("fails without the trust rule and prints it") {
            val app = consumer(published(), trust = "")

            val result = app.buildAndFail("printResolved")

            result.output shouldContain "has no trust rule for local builds"
            result.output shouldContain """version=".*-local-SNAPSHOT" regex="true""""
        }

        test("fails with a broader exception in place of the trust rule") {
            val broader = """<trust group="^com[.]davils($|([.].*))" version=".*-SNAPSHOT" regex="true"/>"""
            val app = consumer(published(), trust = broader)

            val result = app.buildAndFail("printResolved")

            result.output shouldContain "carries a variant of the trust rule for local builds"
        }

        test("fails with the rule hidden behind a namespace prefix, which Gradle ignores") {
            val prefixed = TRUST_RULE.replace("<trust ", "<a:trust xmlns:a=\"urn:a\" ")
            val app = consumer(published(), trust = prefixed)

            val result = app.buildAndFail("printResolved")

            result.output shouldContain "is refused, because <a:trust> is not expected inside <trusted-artifacts>"
        }

        test("fails with the snippet when the settings script does not declare the local repository") {
            val app = consumer(published(), declaresLocal = false, handsLocalToExclusiveContent = false)

            val result = app.buildAndFail("printResolved")

            result.output shouldContain "cannot reach the local repository"
            result.output shouldContain "repositoriesMode = FAIL_ON_PROJECT_REPOS"
            result.output shouldContain "val kreateLocal = kreateSettings.localRepository(this)"
        }

        test("names the snippet when exclusiveContent keeps the declared local repository out") {
            val app = consumer(published(), handsLocalToExclusiveContent = false)

            val result = app.buildAndFail("printResolved")

            result.output shouldContain "no repository of this build may"
            result.output shouldContain "$LIBRARY:1.1.0-local-SNAPSHOT"
            result.output shouldContain "forRepositories(*listOfNotNull(davilsReleases, davilsSnapshots, kreateLocal)"
        }

        test("declares nothing and resolves nothing local once local mode is off") {
            val app = consumer(published())

            val result = app.buildAndFail("printResolved", "-Pkreate.local=false")

            result.output shouldNotContain "Kreate local mode is ON"
            result.output shouldContain "Could not find $LIBRARY:1.1.0"
        }
    }

    context("writing verification metadata") {

        test("is refused once a resolution reaches a local build, which never enters the committed file") {
            val app = consumer(published())
            val metadata = app.file("gradle/verification-metadata.xml")

            val result = app.buildAndFail("printResolved", "--write-verification-metadata", "sha256")

            result.output shouldContain "Refusing --write-verification-metadata"
            result.output shouldContain "$LIBRARY:1.1.0-local-SNAPSHOT"
            metadata.readText() shouldContain TRUST_RULE
            metadata.readText() shouldNotContain "<component "
        }
    }

    context("in CI") {

        test("refuses a local version that reaches the build some other way") {
            val included = KreateBuildFixture.createIn(workspace)
            included.write("settings.gradle.kts", "rootProject.name = \"library\"")
            included.write(
                "build.gradle.kts",
                """
                plugins { `java-library` }

                group = "com.davils.fixture"
                version = "1.1.0-local-SNAPSHOT"
                """.trimIndent()
            )
            val app = KreateBuildFixture.createIn(workspace)
            app.write(
                "settings.gradle.kts",
                """
                plugins {
                    id("com.davils.kreate.settings")
                }

                includeBuild("${included.rootDirectory.invariantSeparatorsPath}")

                rootProject.name = "consumer"
                """.trimIndent()
            )
            app.write(
                "build.gradle.kts",
                """
                plugins { `java-library` }

                dependencies {
                    implementation("$LIBRARY:1.1.0-local-SNAPSHOT")
                }

                tasks.register("printResolved") {
                    val files = configurations.runtimeClasspath.get().incoming.files
                    doLast { files.forEach { println("FILE ${'$'}{it.name}") } }
                }
                """.trimIndent()
            )
            app.withEnvironment("GITHUB_ACTIONS", "true")

            val result = app.buildAndFail("printResolved")

            result.output shouldContain "Kreate refuses to resolve a local build in CI."
            result.output shouldContain "Detected by:   GITHUB_ACTIONS"
            result.output shouldContain "$LIBRARY:1.1.0-local-SNAPSHOT"
        }
    }
})
