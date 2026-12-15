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
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import java.io.File
import java.util.jar.Attributes
import java.util.jar.JarOutputStream
import java.util.jar.Manifest

private const val GROUP: String = "com.davils.fixture"

private const val USED: String = "$GROUP:used"

private const val UNUSED: String = "$GROUP:unused"

private const val LOCAL: String = "1.1.0-local-SNAPSHOT"

private const val REPORT: String = "build/kreate/assurance/reports/report.json"

class LocalSubstitutionFunctionalTest : FunSpec({

    val workspace = kreateWorkspace()

    fun producer(name: String, extra: String = "", locations: KreateBuildFixture? = null): KreateBuildFixture {
        val fixture = KreateBuildFixture.createIn(workspace)
        locations?.let { first -> fixture.resolvingFrom(first) }
        fixture.writeSettings(name)
        fixture.writeBuild(
            kreateBlock = """
                project {
                    name = "$name"
                    version { property = "library.version" }
                    publish {
                        enabled = true
                        repositories { gitlab { enabled = true } }
                    }
                }
                ${KreateBuildFixture.platformBlock}
            """.trimIndent(),
            extra = extra
        )
        val build = fixture.file("build.gradle.kts")
        build.writeText(build.readText().replace("group = \"com.example\"", "group = \"$GROUP\""))
        fixture.write("gradle.properties", "library.version=1.1.0")
        fixture.writeKotlin("Library.kt", "class Library")
        fixture.build("kreateLocalPublish")
        return fixture
    }

    val locals by lazy {
        val agent = """tasks.jar { manifest { attributes("Premain-Class" to "com.davils.fixture.Agent") } }"""
        val used = producer("used", extra = agent)
        producer("unused", locations = used)
        used
    }

    fun released(name: String, release: String = "1.1.0"): File {
        val repository = File(workspace, "releases")
        val version = File(repository, "com/davils/fixture/$name/$release")
        version.mkdirs()
        File(version, "$name-$release.pom").writeText(
            """
            <project xmlns="http://maven.apache.org/POM/4.0.0">
              <modelVersion>4.0.0</modelVersion>
              <groupId>$GROUP</groupId>
              <artifactId>$name</artifactId>
              <version>$release</version>
            </project>
            """.trimIndent()
        )
        val manifest = Manifest()
        manifest.mainAttributes[Attributes.Name.MANIFEST_VERSION] = "1.0"
        JarOutputStream(File(version, "$name-$release.jar").outputStream(), manifest).close()
        return repository
    }

    fun consumer(dependency: String?, declared: String = "1.1.0"): KreateBuildFixture {
        val releases = released("used")
        released("used", "2.0.0")
        released("unused")
        val fixture = KreateBuildFixture.createIn(workspace)
        fixture.resolvingFrom(locals)
        fixture.write(
            "settings.gradle.kts",
            """
            plugins {
                id("com.davils.kreate.settings")
            }

            dependencyResolutionManagement {
                repositoriesMode = RepositoriesMode.FAIL_ON_PROJECT_REPOS

                repositories {
                    mavenCentral()
                    val releases = maven("${releases.toURI()}") { name = "FakeReleases" }
                    val kreateLocal = kreateSettings.localRepository(this)

                    exclusiveContent {
                        forRepositories(*listOfNotNull(releases, kreateLocal).toTypedArray())
                        filter { includeGroupAndSubgroups("com.davils") }
                    }
                }
            }

            rootProject.name = "consumer"
            """.trimIndent()
        )
        val declaration = dependency?.let { module -> """dependencies { implementation("$module:$declared") }""" }
        fixture.writeBuild(
            kreateBlock = """
                ${KreateBuildFixture.platformBlock}

                project {
                    name = "consumer"
                    description = "Fixture"
                    dependencyLocking { enabled = true }
                }

                assurance {
                    enabled = true
                    failOn = com.davils.kreate.assurance.Severity.LOW
                    ignore("VERIFICATION_DISABLED") { reason = "The fixture verifies nothing."; expires = "2999-01-31" }
                    ignore("CONFIG_TRIVY_DISABLED") { reason = "The fixture runs offline."; expires = "2999-01-31" }
                    dependencyPolicy { enabled = true }
                    inspection { enabled = true }
                }
            """.trimIndent(),
            extra = declaration.orEmpty()
        )
        fixture.writeKotlin("com/example/Consumer.kt", "package com.example\n\nclass Consumer")
        return fixture
    }

    fun KreateBuildFixture.check(): String {
        val result = build("check")
        result.output shouldContain "Kreate local mode is ON"
        result.output shouldContain "Kreate assurance [PASSED]"
        return file(REPORT).readText()
    }

    context("a local build the consumer never requests") {

        test("leaves no trace: no override, no finding, and locks may be written") {
            val app = consumer(dependency = null)

            val locking = app.build("kreateResolveAndLockAll", "--write-locks")

            locking.output shouldContain "Kreate local mode is ON"
            locking.output shouldNotContain "Refusing --write-locks"
            val locks = app.file("gradle.lockfile").readText()
            locks shouldContain "compileClasspath"
            locks shouldNotContain "-local-SNAPSHOT"
            val report = app.check()
            report shouldNotContain "DEPENDENCY_OVERRIDE"
            report shouldNotContain "LENIENT_LOCKING"
            report shouldNotContain "LOCAL_BUILD"
            report shouldNotContain GROUP
        }
    }

    context("a local build the consumer requests") {

        test("is resolved in place of the release, reported as a notice, and passes check with assurance") {
            val app = consumer(dependency = USED)
            app.build("kreateResolveAndLockAll", "--write-locks", "-Pkreate.local=false")

            val report = app.check()

            report shouldContain "LOCAL_BUILD"
            report shouldContain "$USED is resolved from a local build, $LOCAL"
            report shouldNotContain "DEPENDENCY_OVERRIDE"
            report shouldNotContain "LENIENT_LOCKING"
            report shouldNotContain UNUSED
            app.file("gradle.lockfile").readText() shouldNotContain "-local-SNAPSHOT"
        }

        test("keeps a finding that is only reported from blocking") {
            val app = consumer(dependency = USED)
            app.build("kreateResolveAndLockAll", "--write-locks", "-Pkreate.local=false")

            val report = app.check()

            report shouldContain "JAVA_AGENT"
        }

        test("keeps a declared release that is newer than the local build and reports it once") {
            val app = consumer(dependency = USED, declared = "2.0.0")
            app.build("kreateResolveAndLockAll", "--write-locks", "-Pkreate.local=false")

            val result = app.build("dependencies", "--configuration", "runtimeClasspath")

            result.output shouldContain "$USED:2.0.0"
            result.output shouldNotContain "-> $LOCAL"
            result.output.split("Kreate local mode keeps $USED:2.0.0").size shouldBe 2
        }

        test("refuses --write-locks and names only the module it resolves from a local build") {
            val app = consumer(dependency = USED)
            app.build("kreateResolveAndLockAll", "--write-locks", "-Pkreate.local=false")
            val committed = app.file("gradle.lockfile").readText()

            val result = app.buildAndFail("kreateResolveAndLockAll", "--write-locks")

            result.output shouldContain "Refusing --write-locks while resolving from the local Maven repository."
            result.output shouldContain "$USED:$LOCAL"
            result.output shouldNotContain UNUSED
            app.file("gradle.lockfile").readText() shouldNotContain "-local-SNAPSHOT"
            app.file("gradle.lockfile").readText() shouldBe committed
        }
    }
})
