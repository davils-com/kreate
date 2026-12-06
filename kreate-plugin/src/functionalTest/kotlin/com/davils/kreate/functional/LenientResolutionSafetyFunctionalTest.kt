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

private const val EVIL_PLUGIN: String = "evil.gradle.kts"

class LenientResolutionSafetyFunctionalTest : FunSpec({

    val workspace = kreateWorkspace()

    val victimRepository: File by lazy { writeVictimRepository(File(workspace, "victim-repository")) }

    fun rootBuild(settings: String): KreateBuildFixture {
        val app = KreateBuildFixture.createIn(workspace)
        app.write("settings.gradle.kts", settings)
        app.write("build.gradle.kts", "")
        app.admitLocalBuilds()
        return app
    }

    context("a script plugin whose resolution fails but hands out files leniently") {

        LenientResolution.entries.forEach { resolution ->
            test("gets no local version from a remote when it resolves ${resolution.name.lowercase()} leniently") {
                val app = rootBuild(PLUGIN_REPOSITORIES + settingsNamed("app"))
                app.write("build.gradle.kts", "apply(from = \"$EVIL_PLUGIN\")")
                val repositories = "buildscript { repositories { maven(\"${victimRepository.toURI()}\") } }"
                app.write(EVIL_PLUGIN, repositories + "\n" + resolution.script())

                val result = app.build("help", "--dependency-verification=off")

                result.output shouldContain "$LENIENT_MARKER []"
                result.output shouldNotContain VICTIM_MARKER
            }
        }
    }

    context("a settings script whose repositories Gradle used before Kreate saw them") {

        fun usedBeforeKreate(repository: File = victimRepository): String {
            writeHarmlessModule(repository)
            return """
                |buildscript {
                |    repositories { maven("${repository.toURI()}") }
                |    dependencies { classpath("$HARMLESS_MODULE") }
                |}
                |""".trimMargin()
        }

        LenientResolution.entries.forEach { resolution ->
            test("is refused a local version a failed resolution hands out, ${resolution.name.lowercase()}") {
                val app = rootBuild(
                    PLUGIN_REPOSITORIES + usedBeforeKreate() + settingsNamed("app") + "\n" + resolution.script()
                )

                val result = app.buildAndFail("help", "--dependency-verification=off")

                result.output shouldContain NOT_SERVED_LOCALLY
                result.output shouldContain "$VICTIM_MODULE:$VICTIM_VERSION"
                result.output shouldNotContain VICTIM_MARKER
            }
        }

        test("is refused a local version a failed resolution hides, even when a view reselects its variant") {
            val repository = writeHiddenVariantVictims(File(workspace, "hidden-variant-repository"))
            val app = rootBuild(
                PLUGIN_REPOSITORIES + usedBeforeKreate(repository) + settingsNamed("app") + "\n" + RESELECTING_SCRIPT
            )

            val result = app.buildAndFail("help", "--dependency-verification=off")

            result.output shouldContain NOT_SERVED_LOCALLY
            result.output shouldContain "$VICTIM_MODULE:$VICTIM_VERSION"
            result.output shouldNotContain VICTIM_MARKER
        }

        test("is refused a timestamped local version, which Kreate never installs") {
            val timestamped = VICTIM_VERSION.replace("SNAPSHOT", "20261206.123456-1")
            val directory = File(victimRepository, "com/davils/victim/$VICTIM_VERSION")
            listOf("jar", "pom").forEach { extension ->
                val published = File(directory, "victim-$VICTIM_VERSION.$extension")
                published.copyTo(File(directory, "victim-$timestamped.$extension"), overwrite = true)
            }
            val resolution = """
                |val direct = buildscript.configurations.detachedConfiguration(
                |    buildscript.dependencies.create("$VICTIM_MODULE:$timestamped")
                |)
                |println("$VICTIM_MARKER-direct " + direct.files.map { it.name })
                |""".trimMargin()
            val app = rootBuild(PLUGIN_REPOSITORIES + usedBeforeKreate() + settingsNamed("app") + "\n" + resolution)

            val result = app.buildAndFail("help", "--dependency-verification=off")

            result.output shouldContain NOT_SERVED_LOCALLY
            result.output shouldContain "$VICTIM_MODULE:$VICTIM_VERSION:20261206.123456-1"
            result.output shouldNotContain VICTIM_MARKER
        }
    }

    context("the local repository Kreate declared") {

        test("serves nothing once the build points it elsewhere") {
            val upstream = localProducerIn(workspace)
            upstream.build("kreateLocalPublish")
            val remote = fakeRemoteIn(workspace, "1.1.0-local-SNAPSHOT")
            val app = KreateBuildFixture.createIn(workspace)
            app.resolvingFrom(upstream)
            app.admitLocalBuilds()
            app.write(
                "settings.gradle.kts",
                PLUGIN_REPOSITORIES + """
                plugins { id("com.davils.kreate.settings") }

                dependencyResolutionManagement {
                    repositoriesMode = RepositoriesMode.FAIL_ON_PROJECT_REPOS
                    repositories {
                        val kreateLocal = kreateSettings.localRepository(this)
                        kreateLocal?.setUrl("${remote.toURI()}")
                        exclusiveContent {
                            forRepositories(*listOfNotNull(kreateLocal).toTypedArray())
                            filter { includeGroupAndSubgroups("com.davils") }
                        }
                    }
                }

                rootProject.name = "app"
                """.trimIndent()
            )
            app.write(
                "build.gradle.kts",
                """
                plugins { `java-library` }
                dependencies { implementation("com.davils.fixture:library:1.1.0") }
                tasks.register("printResolved") {
                    val files = configurations.runtimeClasspath.get().incoming.files
                    doLast { files.forEach { println("FILE " + it.absolutePath) } }
                }
                """.trimIndent()
            )

            val result = app.buildAndFail("printResolved")

            result.output shouldContain "com.davils.fixture:library:1.1.0-local-SNAPSHOT"
            result.output shouldNotContain remote.path
        }
    }
})
