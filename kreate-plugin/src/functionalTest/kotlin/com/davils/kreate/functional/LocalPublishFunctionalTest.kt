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
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import org.gradle.testkit.runner.TaskOutcome

class LocalPublishFunctionalTest : FunSpec({

    val workspace = kreateWorkspace()

    fun producer(
        version: String = "1.4.0",
        extraPlugins: List<String> = emptyList(),
        extra: String = ""
    ): KreateBuildFixture {
        val fixture = KreateBuildFixture.createIn(workspace)
        fixture.writeSettings("producer")
        fixture.writeBuild(
            extraPlugins = extraPlugins,
            extra = extra,
            kreateBlock = """
                project {
                    name = "producer"
                    version {
                        environment = "PRODUCER_VERSION"
                        property = "producer.version"
                    }
                    publish {
                        enabled = true
                        // The same shape every Davils library uses. Without a target Kreate
                        // registers no publication at all, and `publishToMavenLocal` would
                        // quietly have nothing to install.
                        repositories {
                            gitlab {
                                enabled = true
                            }
                        }
                    }
                }
                ${KreateBuildFixture.platformBlock}
            """.trimIndent()
        )
        fixture.write("gradle.properties", "producer.version=$version")
        fixture.writeKotlin("Sample.kt", "class Sample")
        return fixture
    }

    fun KreateBuildFixture.enableDependencyLocking() {
        val script = file("build.gradle.kts").readText()
        val withLocking = script.replace(
            "publish {",
            """
            dependencyLocking {
                enabled = true
            }
            publish {
            """.trimIndent()
        )
        write("build.gradle.kts", withLocking)
    }

    context("kreateLocalPublish") {
        context("publishing") {
            test("installs the build at a snapshot version without anyone naming one") {
                val fixture = producer(version = "1.4.0")

                val result = fixture.build("kreateLocalPublish")

                result.task(":kreateLocalPublish")?.outcome shouldBe TaskOutcome.SUCCESS
                fixture.mavenRepository.resolve("com/example/producer/1.4.0-local-SNAPSHOT")
                    .isDirectory shouldBe true
            }

            test("leaves the released version alone, so a local build cannot shadow it") {
                val fixture = producer(version = "1.4.0")

                fixture.build("kreateLocalPublish")

                val release = fixture.mavenRepository.resolve("com/example/producer/1.4.0")
                release.exists() shouldBe false
            }

            test("records the coordinates it installed") {
                val fixture = producer()

                fixture.build("kreateLocalPublish")

                val record = fixture.stateDirectory.resolve("com.example.producer.properties")
                record.isFile shouldBe true

                val contents = record.readText()
                contents shouldContain "version=1.4.0-local-SNAPSHOT"
                contents shouldContain "producer"
            }

            test("does not suffix the version of an ordinary build") {
                val fixture = producer(version = "1.4.0")

                val result = fixture.build("publishToMavenLocal")

                result.task(":publishToMavenLocal")?.outcome shouldBe TaskOutcome.SUCCESS
                fixture.mavenRepository.resolve("com/example/producer/1.4.0").isDirectory shouldBe true
                fixture.stateDirectory.exists() shouldBe false
            }

            test("invalidates the configuration cache, so the next build sees the new build") {
                val fixture = producer()

                fixture.build("kreateLocalPublish")
                val afterPublish = fixture.build("kreateLocalPublish")

                afterPublish.output shouldContain "configuration cache cannot be reused"
                afterPublish.output shouldContain "LocalWorkspaceSource"
            }

            test("leaves the configuration cache reusable when the local state is unchanged") {
                val fixture = producer()
                fixture.build("kreateLocalPublish")

                fixture.build("kreateLocalStatus")
                val second = fixture.build("kreateLocalStatus")

                second.output shouldContain "Reusing configuration cache"
            }
        }

        context("refusals") {
            test("will not run in CI, where a local publication has no meaning") {
                val fixture = producer()
                fixture.withEnvironment("GITLAB_CI", "true")

                val result = fixture.buildAndFail("kreateLocalPublish")

                result.output shouldContain "must not run in CI"
            }

            test("says so when the build publishes nothing at all") {
                val fixture = KreateBuildFixture.createIn(workspace)
                fixture.writeSettings("silent")
                fixture.writeBuild(
                    kreateBlock = """
                        project {
                            name = "silent"
                            version { property = "silent.version" }
                        }
                        ${KreateBuildFixture.platformBlock}
                    """.trimIndent()
                )
                fixture.write("gradle.properties", "silent.version=1.0.0")
                fixture.writeKotlin("Sample.kt", "class Sample")

                val result = fixture.buildAndFail("kreateLocalPublish")

                result.output shouldContain "found no Maven publications"
            }
        }

        context("kreateLocalStatus") {
            test("says nothing is published before the first publish") {
                val fixture = producer()

                val result = fixture.build("kreateLocalStatus")

                result.output shouldContain "Nothing is published locally"
            }

            test("lists the publication and the version it will substitute") {
                val fixture = producer(version = "2.0.0")
                fixture.build("kreateLocalPublish")

                val result = fixture.build("kreateLocalStatus")

                result.output shouldContain "producer"
                result.output shouldContain "2.0.0-local-SNAPSHOT"
                result.output shouldContain "Local mode is ON"
            }
        }

        context("kreateLocalStatus diagnosing the setup") {
            test("names every gap with its fix") {
                val fixture = producer()

                val result = fixture.build("kreateLocalStatus")

                result.output shouldContain "Setup of this build:"
                result.output shouldContain "GAP  The settings plugin is applied in settings.gradle.kts"
                result.output shouldContain "kreateSettings.localRepository(this)"
                result.output shouldContain "gap(s) in the setup. Each one names its fix."
            }

            test("names a switch in the project properties") {
                val fixture = producer()
                fixture.write("gradle.properties", "producer.version=1.4.0\nkreate.local=false")

                val result = fixture.build("kreateLocalStatus")

                result.output shouldContain "Remove kreate.local=false from gradle.properties."
            }
        }

        context("kreateLocalTrustCheck") {
            test("runs with check") {
                val fixture = producer()

                val result = fixture.build("check", "--dry-run")

                result.output shouldContain ":kreateLocalTrustCheck SKIPPED"
            }

            test("fails verification metadata that trusts com.davils beyond the trust rule") {
                val fixture = producer()
                fixture.write(
                    "gradle/verification-metadata.xml",
                    """
                    <verification-metadata xmlns="https://schema.gradle.org/dependency-verification">
                       <configuration>
                          <verify-metadata>true</verify-metadata>
                          <verify-signatures>true</verify-signatures>
                          <trusted-artifacts>
                             ${KreateBuildFixture.LOCAL_TRUST_RULE}
                             <trust group="com.davils" regex="false"/>
                          </trusted-artifacts>
                       </configuration>
                    </verification-metadata>
                    """.trimIndent()
                )

                val result = fixture.buildAndFail("kreateLocalTrustCheck", "--dependency-verification=off")

                result.output shouldContain "may match com.davils artifacts beyond local builds"
            }
        }

        context("kreateLocalClean") {
            test("removes exactly what was published, and the record with it") {
                val fixture = producer(version = "1.4.0")
                fixture.build("kreateLocalPublish")

                fixture.build("kreateLocalClean")

                fixture.mavenRepository.resolve("com/example/producer/1.4.0-local-SNAPSHOT")
                    .exists() shouldBe false
                fixture.stateDirectory.resolve("com.example.producer.properties")
                    .exists() shouldBe false
            }

            test("leaves a release in the same repository untouched") {
                val fixture = producer(version = "1.4.0")
                fixture.build("publishToMavenLocal")
                fixture.build("kreateLocalPublish")

                fixture.build("kreateLocalClean")

                val releasePutThereByTheDeveloper = fixture.mavenRepository.resolve("com/example/producer/1.4.0")
                releasePutThereByTheDeveloper.isDirectory shouldBe true
            }

            test("is a no-op when nothing is published") {
                val fixture = producer()

                val result = fixture.build("kreateLocalClean")

                result.output shouldContain "Nothing to clean"
            }
        }

        context("guards that hold once local mode is on") {
            test("writes the lock file of a build that resolves no local build") {
                val fixture = producer()
                fixture.enableDependencyLocking()
                fixture.build("kreateResolveAndLockAll", "--write-locks")
                fixture.build("kreateLocalPublish")

                val result = fixture.build("kreateResolveAndLockAll", "--write-locks")

                result.output shouldNotContain "Refusing --write-locks"
                fixture.file("gradle.lockfile").readText() shouldNotContain "-local-SNAPSHOT"
            }

            test("keeps dependency locking strict in a build that resolves no local build") {
                val fixture = producer()
                fixture.enableDependencyLocking()
                fixture.build("kreateResolveAndLockAll", "--write-locks")
                fixture.build("kreateLocalPublish")
                fixture.file("gradle.lockfile").delete()

                val result = fixture.buildAndFail("dependencies", "--configuration", "runtimeClasspath")

                result.output shouldContain "Locking strict mode"
            }

            test("refuses to push a build made against local artefacts to a shared registry") {
                val mavenPublishForTheTypeSafeAccessor = listOf("""id("maven-publish")""")
                val fileBackedStandInForTheSharedRegistry = """
                    publishing {
                        repositories {
                            maven {
                                name = "Shared"
                                url = uri(layout.buildDirectory.dir("shared-registry"))
                            }
                        }
                    }
                """.trimIndent()
                val fixture = producer(
                    extraPlugins = mavenPublishForTheTypeSafeAccessor,
                    extra = fileBackedStandInForTheSharedRegistry
                )
                fixture.build("kreateLocalPublish")

                val result = fixture.buildAndFail("publishAllPublicationsToSharedRepository")

                result.output shouldContain "Refusing to publish to a remote repository"
                result.output shouldContain "producer:1.4.0-local-SNAPSHOT"
            }

            test("refuses to upload a local build to any repository but the local one") {
                val fixture = producer(
                    extraPlugins = listOf("""id("maven-publish")"""),
                    extra = """
                        publishing {
                            repositories {
                                maven {
                                    name = "Shared"
                                    url = uri(layout.buildDirectory.dir("shared-registry"))
                                }
                            }
                        }
                    """.trimIndent()
                )

                val upload = "publishAllPublicationsToSharedRepository"
                val result = fixture.buildAndFail(upload, "-Pkreate.local.publish=true")

                result.output shouldContain "Refusing to publish com.example:producer:1.4.0-local-SNAPSHOT"
                result.output shouldContain "to the repository 'Shared'"
                fixture.file("build/shared-registry").exists() shouldBe false
            }

            test("refuses to upload a local build to an Ivy repository") {
                val fixture = producer(
                    extraPlugins = listOf("""id("ivy-publish")"""),
                    extra = """
                        publishing {
                            publications { create<IvyPublication>("ivy") { from(components["java"]) } }
                            repositories {
                                ivy {
                                    name = "SharedIvy"
                                    url = uri(layout.buildDirectory.dir("shared-ivy"))
                                }
                            }
                        }
                    """.trimIndent()
                )

                val result = fixture.buildAndFail(
                    "publishIvyPublicationToSharedIvyRepository",
                    "-Pkreate.local.publish=true"
                )

                result.output shouldContain "Refusing to publish com.example:producer:1.4.0-local-SNAPSHOT"
                result.output shouldContain "'SharedIvy'"
            }

            test("refuses to upload a local build to the Gradle Plugin Portal") {
                val fixture = producer(
                    extra = """
                        tasks.register("publishPlugins") {
                            doLast { println("UPLOADED TO THE PORTAL") }
                        }
                    """.trimIndent()
                )

                val result = fixture.buildAndFail("publishPlugins", "-Pkreate.local.publish=true")

                result.output shouldContain "Refusing to publish com.example:producer:1.4.0-local-SNAPSHOT"
                result.output shouldContain "'Gradle Plugin Portal'"
                result.output shouldNotContain "UPLOADED TO THE PORTAL"
            }

            test("writes the verification metadata of a build that resolves no local build") {
                val fixture = producer()
                fixture.build("kreateLocalPublish")

                val result = fixture.build("help", "--write-verification-metadata", "sha256")

                result.output shouldNotContain "Refusing --write-verification-metadata"
                fixture.file("gradle/verification-metadata.xml").readText() shouldNotContain "-local-SNAPSHOT"
            }

            test("still allows the local publication itself, which is the point") {
                val fixture = producer()
                fixture.build("kreateLocalPublish")

                val result = fixture.build("publishToMavenLocal")

                result.task(":publishToMavenLocal")?.outcome shouldBe TaskOutcome.SUCCESS
            }
        }

        context("the task listing") {
            test("groups the tasks so a developer can find them without documentation") {
                val fixture = producer()

                val result = fixture.build("tasks", "--group", "kreate local")

                val listedTasks = result.output.lines().map { it.substringBefore(" - ").trim() }
                listOf("kreateLocalPublish", "kreateLocalStatus", "kreateLocalClean").forEach { task ->
                    listedTasks shouldContain task
                }
            }
        }
    }
})
