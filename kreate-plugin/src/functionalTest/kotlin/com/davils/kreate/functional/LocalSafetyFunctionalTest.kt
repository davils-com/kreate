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
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

private const val GROUP_PATH: String = "com/davils/fixture/library"

private const val LIBRARY: String = "com.davils.fixture:library"

internal const val PLUGIN_REPOSITORIES: String = """
pluginManagement {
    repositories {
        gradlePluginPortal()
    }
}
"""

private const val LOCAL_LIBRARY_BUILD: String = """
plugins { `java-library` }
group = "com.davils.fixture"
version = "1.1.0-local-SNAPSHOT"
"""

private fun pluginClasspathFiles(): String {
    val metadata = java.util.Properties()
    val resource = KreateBuildFixture::class.java.getResourceAsStream("/plugin-under-test-metadata.properties")
    requireNotNull(resource) { "The plugin under test metadata is missing." }.use(metadata::load)
    val classpath = metadata.getProperty("implementation-classpath").split(File.pathSeparator)
    return classpath.joinToString { "\"${File(it).invariantSeparatorsPath}\"" }
}

private fun appliedFromPluginClasspath(name: String): String {
    val files = pluginClasspathFiles()
    return """
        |buildscript { dependencies { classpath(files($files)) } }
        |apply(plugin = "com.davils.kreate.settings")
        |rootProject.name = "$name"
        |""".trimMargin()
}

private fun includeBuildOf(build: KreateBuildFixture): String =
    "\nincludeBuild(\"${build.rootDirectory.invariantSeparatorsPath}\")\n"

internal fun settingsNamed(name: String): String =
    "plugins { id(\"com.davils.kreate.settings\") }\nrootProject.name = \"$name\""

internal fun KreateBuildFixture.admitLocalBuilds() {
    write(
        "gradle/verification-metadata.xml",
        """
        <?xml version="1.0" encoding="UTF-8"?>
        <verification-metadata xmlns="https://schema.gradle.org/dependency-verification">
           <configuration>
              <verify-metadata>true</verify-metadata>
              <verify-signatures>true</verify-signatures>
              <trusted-artifacts>
                 ${KreateBuildFixture.LOCAL_TRUST_RULE}
              </trusted-artifacts>
           </configuration>
           <components/>
        </verification-metadata>
        """.trimIndent()
    )
}

internal fun localProducerIn(workspace: File): KreateBuildFixture {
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

internal fun fakeRemoteIn(workspace: File, version: String): File {
    val remote = File(workspace, "fake-remote-${System.nanoTime()}")
    val directory = File(remote, "$GROUP_PATH/$version")
    directory.mkdirs()
    File(directory, "library-$version.pom").writeText(
        """
        <project xmlns="http://maven.apache.org/POM/4.0.0">
          <modelVersion>4.0.0</modelVersion>
          <groupId>com.davils.fixture</groupId>
          <artifactId>library</artifactId>
          <version>$version</version>
        </project>
        """.trimIndent()
    )
    ZipOutputStream(File(directory, "library-$version.jar").outputStream()).use { jar ->
        jar.putNextEntry(ZipEntry("served.txt"))
        jar.write("served by the fake remote".toByteArray())
        jar.closeEntry()
    }
    File(remote, "$GROUP_PATH/maven-metadata.xml").writeText(
        """
        <metadata>
          <groupId>com.davils.fixture</groupId>
          <artifactId>library</artifactId>
          <versioning>
            <latest>$version</latest>
            <versions><version>$version</version></versions>
          </versioning>
        </metadata>
        """.trimIndent()
    )
    return remote
}

class LocalSafetyFunctionalTest : FunSpec({

    val workspace = kreateWorkspace()

    fun producer(): KreateBuildFixture = localProducerIn(workspace)

    fun fakeRemote(version: String): File = fakeRemoteIn(workspace, version)

    fun printTask(configuration: String): String =
        """
        tasks.register("printResolved") {
            val files = $configuration.incoming.files
            doLast { files.forEach { println("FILE ${'$'}{it.name}") } }
        }
        """.trimIndent()

    context("in CI") {

        test("a buildscript classpath cannot pick a local version from a remote by a dynamic version") {
            val remote = fakeRemote("9.9-local-SNAPSHOT")
            val app = KreateBuildFixture.createIn(workspace)
            app.write("settings.gradle.kts", settingsNamed("app"))
            app.write(
                "build.gradle.kts",
                """
                buildscript {
                    repositories { maven("${remote.toURI()}") }
                    dependencies { classpath("$LIBRARY:9.+") }
                }
                println("CLASSPATH " + buildscript.configurations.getByName("classpath").files.map { it.name })
                """.trimIndent()
            )
            app.withEnvironment("GITHUB_ACTIONS", "true")

            val result = app.buildAndFail("help")

            result.output shouldNotContain "CLASSPATH [library-9.9-local-SNAPSHOT.jar]"
            result.output shouldContain "Could not find any matches for $LIBRARY:9.+"
        }

        test("a detached configuration cannot resolve a local version from a remote") {
            val remote = fakeRemote("1.1.0-local-SNAPSHOT")
            val app = KreateBuildFixture.createIn(workspace)
            app.write("settings.gradle.kts", settingsNamed("app"))
            app.write(
                "build.gradle.kts",
                """
                repositories { maven("${remote.toURI()}") }
                val detached = configurations.detachedConfiguration(dependencies.create("$LIBRARY:1.1.0-local-SNAPSHOT"))
                ${printTask("detached")}
                """.trimIndent()
            )
            app.withEnvironment("GITHUB_ACTIONS", "true")

            val result = app.buildAndFail("printResolved")

            result.output shouldNotContain "FILE library-1.1.0-local-SNAPSHOT.jar"
            result.output shouldContain "Could not find $LIBRARY:1.1.0-local-SNAPSHOT"
        }

        test("a detached configuration cannot resolve a timestamped local version from a remote") {
            val remote = fakeRemote("1.1.0-local-SNAPSHOT")
            val timestamped = "1.1.0-local-20261206.123456-1"
            val directory = File(remote, "$GROUP_PATH/1.1.0-local-SNAPSHOT")
            listOf("jar", "pom").forEach { extension ->
                val published = File(directory, "library-1.1.0-local-SNAPSHOT.$extension")
                published.copyTo(File(directory, "library-$timestamped.$extension"))
            }
            val app = KreateBuildFixture.createIn(workspace)
            app.write("settings.gradle.kts", settingsNamed("app"))
            app.write(
                "build.gradle.kts",
                """
                repositories { maven("${remote.toURI()}") }
                val detached = configurations.detachedConfiguration(dependencies.create("$LIBRARY:$timestamped"))
                ${printTask("detached")}
                """.trimIndent()
            )
            app.withEnvironment("GITHUB_ACTIONS", "true")

            val result = app.buildAndFail("printResolved")

            result.output shouldNotContain "FILE library-$timestamped.jar"
            result.output shouldContain "Could not find $LIBRARY:$timestamped"
        }

        test("a configured list of CI variables cannot switch the defaults off in the settings plugin") {
            val library = producer()
            library.build("kreateLocalPublish")
            val app = KreateBuildFixture.createIn(workspace)
            app.resolvingFrom(library)
            app.write(
                "settings.gradle.kts",
                settingsNamed("app") + "\nkreateSettings { ciEnvironmentVariables = listOf(\"UNUSED\") }"
            )
            app.write("build.gradle.kts", "")
            app.withEnvironment("GITHUB_ACTIONS", "true")

            val result = app.buildAndFail("help")

            result.output shouldContain "while running in CI"
        }

        test("a configured list of CI variables cannot switch the defaults off in the project guard") {
            val included = KreateBuildFixture.createIn(workspace)
            included.write("settings.gradle.kts", "rootProject.name = \"dependency\"")
            included.write("build.gradle.kts", LOCAL_LIBRARY_BUILD)
            val app = producer()
            app.file("settings.gradle.kts").appendText(includeBuildOf(included))
            app.file("build.gradle.kts").appendText(
                """

                kreate { local { ciEnvironmentVariables.set(listOf("UNUSED")) } }
                val library = configurations.create("library")
                dependencies { library("com.davils.fixture:dependency:1.1.0-local-SNAPSHOT") }
                ${printTask("library")}
                """.trimIndent()
            )
            app.withEnvironment("GITHUB_ACTIONS", "true")

            val result = app.buildAndFail("printResolved")

            result.output shouldContain "Kreate refuses to resolve a local build in CI."
            result.output shouldContain "Detected by:   GITHUB_ACTIONS"
        }

        test("a configured list of CI variables cannot switch the defaults off in the project plugin") {
            val library = producer()
            library.file("build.gradle.kts")
                .appendText("\nkreate { local { ciEnvironmentVariables.set(listOf(\"UNUSED\")) } }\n")
            library.withEnvironment("GITHUB_ACTIONS", "true")

            val result = library.buildAndFail("kreateLocalPublish")

            result.output shouldContain "must not run in CI"
        }

        test("CI=false is no CI, so a published library is resolved locally") {
            val library = producer()
            library.build("kreateLocalPublish")
            val app = KreateBuildFixture.createIn(workspace)
            app.resolvingFrom(library)
            app.write("settings.gradle.kts", settingsNamed("app"))
            app.write("build.gradle.kts", "")
            app.withEnvironment("CI", "false")

            val result = app.build("help")

            result.output shouldContain "Kreate local mode is ON"
        }
    }

    context("the settings script") {

        test("keeps working when its own buildscript repositories were used before the plugin applied") {
            val remote = fakeRemote("1.0.0")
            val app = KreateBuildFixture.createIn(workspace)
            app.write(
                "settings.gradle.kts",
                """
                buildscript {
                    repositories { maven("${remote.toURI()}") }
                    dependencies { classpath("$LIBRARY:1.0.0") }
                }
                plugins { id("com.davils.kreate.settings") }
                rootProject.name = "app"
                """.trimIndent()
            )
            app.write("build.gradle.kts", "")

            app.build("help")
        }
    }

    context("the settings plugin an init script applies before the settings script runs") {

        fun applyingInitScript(app: KreateBuildFixture): File = app.write(
            "init.gradle.kts",
            """
            initscript { dependencies { classpath(files(${pluginClasspathFiles()})) } }
            beforeSettings { apply(mapOf("plugin" to com.davils.kreate.settings.KreateSettingsPlugin::class.java)) }
            """.trimIndent()
        )

        fun settingsResolving(remote: File, version: String): String =
            PLUGIN_REPOSITORIES + """
            buildscript {
                repositories { maven("${remote.toURI()}") }
                dependencies { classpath("$LIBRARY:$version") }
            }
            rootProject.name = "app"
            """.trimIndent()

        test("lets the settings script add to its classpath after the plugin applied") {
            val app = KreateBuildFixture.createIn(workspace)
            app.admitLocalBuilds()
            app.write("settings.gradle.kts", settingsResolving(fakeRemote("1.0.0"), "1.0.0"))
            app.write("build.gradle.kts", "")

            val initScript = applyingInitScript(app).absolutePath
            val result = app.build("help", "--init-script", initScript, "--dependency-verification=off")

            result.output shouldNotContain "Cannot mutate"
        }

        test("keeps a local version from a remote off the classpath of the settings script") {
            val app = KreateBuildFixture.createIn(workspace)
            app.admitLocalBuilds()
            val remote = fakeRemote("1.1.0-local-SNAPSHOT")
            app.write("settings.gradle.kts", settingsResolving(remote, "1.1.0-local-SNAPSHOT"))
            app.write("build.gradle.kts", "")

            val result = app.buildAndFail("help", "--init-script", applyingInitScript(app).absolutePath)

            result.output shouldContain "Could not find $LIBRARY:1.1.0-local-SNAPSHOT"
        }
    }

    context("a recorded module served from outside the local repository") {

        test("is refused when its content is nowhere in the local repository") {
            val library = producer()
            library.build("kreateLocalPublish")
            val remote = fakeRemote("1.1.0-local-SNAPSHOT")
            val app = KreateBuildFixture.createIn(workspace)
            app.resolvingFrom(library)
            app.admitLocalBuilds()
            val usedBeforeKreate = """
                buildscript {
                    repositories { maven("${remote.toURI()}") }
                    dependencies { classpath("$LIBRARY:1.1.0-local-SNAPSHOT") }
                }
            """.trimIndent()
            app.write("settings.gradle.kts", PLUGIN_REPOSITORIES + usedBeforeKreate + "\n" + settingsNamed("app"))
            app.write("build.gradle.kts", "")

            val result = app.buildAndFail("help", "--dependency-verification=off")

            result.output shouldContain NOT_SERVED_LOCALLY
            result.output shouldContain "$LIBRARY:1.1.0-local-SNAPSHOT"
        }
    }

    context("a mavenLocal() of the build") {

        test("cannot serve a local version, because only the repository Kreate declared may") {
            val library = producer()
            library.build("kreateLocalPublish")
            val app = KreateBuildFixture.createIn(workspace)
            app.resolvingFrom(library)
            app.write("settings.gradle.kts", settingsNamed("app"))
            app.write(
                "build.gradle.kts",
                """
                repositories { mavenLocal() }
                val library = configurations.create("library") { isTransitive = false }
                dependencies { library("$LIBRARY:1.1.0-local-SNAPSHOT") }
                ${printTask("library")}
                """.trimIndent()
            )

            val result = app.buildAndFail("printResolved", "-Pkreate.local=false")

            result.output shouldContain "Could not find $LIBRARY:1.1.0-local-SNAPSHOT"
        }
    }

    context("a build that admits local builds") {

        test("declares its plugin repositories, because the implicit portal cannot be excluded") {
            val app = KreateBuildFixture.createIn(workspace)
            app.write("settings.gradle.kts", settingsNamed("app"))
            app.write("build.gradle.kts", "")
            app.admitLocalBuilds()

            val result = app.buildAndFail("help", "--dependency-verification=off")

            result.output shouldContain "declares no plugin repositories"
            result.output shouldContain "gradlePluginPortal()"
        }

        test("refuses to build in CI while the pipeline left the rule in place") {
            val app = KreateBuildFixture.createIn(workspace)
            app.write("settings.gradle.kts", PLUGIN_REPOSITORIES + settingsNamed("app"))
            app.write("build.gradle.kts", "")
            app.admitLocalBuilds()
            app.withEnvironment("GITHUB_ACTIONS", "true")

            val result = app.buildAndFail("help", "--dependency-verification=off")

            result.output shouldContain "refuses to build in CI, detected by GITHUB_ACTIONS"
            result.output shouldContain "admits local builds"
        }

        test("refuses to build in CI a build that a GradleBuild task runs while its rule is in place") {
            val app = KreateBuildFixture.createIn(workspace)
            app.write("settings.gradle.kts", PLUGIN_REPOSITORIES + settingsNamed("app"))
            app.write(
                "build.gradle.kts",
                """tasks.register<GradleBuild>("nested") { dir = file("nested"); tasks = listOf("help") }"""
            )
            app.write("nested/settings.gradle.kts", PLUGIN_REPOSITORIES + appliedFromPluginClasspath("nested"))
            app.write("nested/build.gradle.kts", "")
            app.admitLocalBuilds()
            val metadata = app.file("gradle/verification-metadata.xml")
            app.write("nested/gradle/verification-metadata.xml", metadata.readText())
            metadata.delete()
            app.withEnvironment("GITHUB_ACTIONS", "true")

            val result = app.buildAndFail("nested", "--dependency-verification=off")

            result.output shouldContain "refuses to build in CI, detected by GITHUB_ACTIONS"
        }

        test("lets a CI job regenerate the metadata with the rule, while a local version stays refused") {
            val included = KreateBuildFixture.createIn(workspace)
            included.write("settings.gradle.kts", PLUGIN_REPOSITORIES + settingsNamed("library"))
            included.write("build.gradle.kts", LOCAL_LIBRARY_BUILD)
            val app = KreateBuildFixture.createIn(workspace)
            app.write(
                "settings.gradle.kts",
                PLUGIN_REPOSITORIES + settingsNamed("app") + includeBuildOf(included)
            )
            app.write(
                "build.gradle.kts",
                """
                val library = configurations.create("library")
                dependencies { library("$LIBRARY:1.1.0-local-SNAPSHOT") }
                ${printTask("library")}
                """.trimIndent()
            )
            app.admitLocalBuilds()
            app.withEnvironment("GITHUB_ACTIONS", "true")

            val regenerated = app.build("help", "--write-verification-metadata", "sha256")
            val resolving = app.buildAndFail("printResolved", "--write-verification-metadata", "sha256")

            regenerated.output shouldNotContain "refuses to build in CI"
            app.file("gradle/verification-metadata.xml").readText() shouldContain KreateBuildFixture.LOCAL_TRUST_RULE
            resolving.output shouldContain "Kreate refuses to resolve a local build in CI."
        }
    }

    context("a build that prefers project repositories") {

        test("is told to declare the local repository when its settings script declares repositories") {
            val library = producer()
            library.build("kreateLocalPublish")
            val app = KreateBuildFixture.createIn(workspace)
            app.resolvingFrom(library)
            app.write(
                "settings.gradle.kts",
                """
                plugins { id("com.davils.kreate.settings") }
                dependencyResolutionManagement { repositories { mavenCentral() } }
                rootProject.name = "app"
                """.trimIndent()
            )
            app.write("build.gradle.kts", "")

            val result = app.buildAndFail("help")

            result.output shouldContain "would drop every repository of the settings script"
            result.output shouldContain "kreateSettings.localRepository(this)"
        }
    }

    context("a Kreate project") {

        test("accepts a Maven repository declared without a url") {
            val app = producer()
            app.file("build.gradle.kts").appendText("\nafterEvaluate { repositories.maven { name = \"late\" } }\n")

            val result = app.build("help")

            result.output shouldNotContain "NullPointerException"
        }

        test("checks the trust rule even with the local tasks switched off") {
            val app = producer()
            val build = app.file("build.gradle.kts")
            build.writeText(build.readText().replace("project {", "local { enabled = false }\n    project {"))
            app.write(
                "gradle/verification-metadata.xml",
                "<verification-metadata><configuration><trusted-artifacts>" +
                    "${KreateBuildFixture.LOCAL_TRUST_RULE}<trust group=\"com.davils\"/>" +
                    "</trusted-artifacts></configuration></verification-metadata>"
            )

            val result = app.buildAndFail("kreateLocalTrustCheck", "--dependency-verification=off")

            result.output shouldContain
                "<trust group=\"com.davils\"/> may match com.davils artifacts beyond local builds"
            result.output shouldContain "<verify-signatures> is not true."
        }

        test("checks the metadata of the settings directory when the root project is relocated") {
            val app = producer()
            listOf("build.gradle.kts", "src").forEach { name ->
                val target = app.file("app/$name")
                target.parentFile.mkdirs()
                app.file(name).renameTo(target)
            }
            app.file("settings.gradle.kts").appendText("\nrootProject.projectDir = file(\"app\")\n")
            app.write(
                "gradle/verification-metadata.xml",
                "<verification-metadata><configuration><trusted-artifacts>" +
                    "${KreateBuildFixture.LOCAL_TRUST_RULE}<trust group=\"com.davils\"/>" +
                    "</trusted-artifacts></configuration></verification-metadata>"
            )

            val result = app.buildAndFail("kreateLocalTrustCheck", "--dependency-verification=off")

            result.output shouldContain "may match com.davils artifacts beyond local builds"
        }

        test("passes the trust check of a build that does not admit local builds") {
            val app = producer()
            app.write(
                "gradle/verification-metadata.xml",
                "<verification-metadata><configuration><trusted-artifacts>" +
                    "<trust group=\"com.davils\"/></trusted-artifacts></configuration></verification-metadata>"
            )

            app.build("kreateLocalTrustCheck", "--dependency-verification=off")
        }
    }

    context("a chain of local builds") {

        test("publishes a downstream build against its upstream by the declared version") {
            val upstream = producer()
            upstream.build("kreateLocalPublish")
            val downstream = KreateBuildFixture.createIn(workspace)
            downstream.resolvingFrom(upstream)
            downstream.write(
                "settings.gradle.kts",
                """
                plugins { id("com.davils.kreate.settings") }

                dependencyResolutionManagement {
                    repositoriesMode = RepositoriesMode.FAIL_ON_PROJECT_REPOS

                    repositories {
                        val kreateLocal = kreateSettings.localRepository(this)
                        exclusiveContent {
                            forRepositories(*listOfNotNull(kreateLocal).toTypedArray())
                            filter { includeGroupAndSubgroups("com.davils") }
                        }
                        mavenCentral()
                    }
                }

                rootProject.name = "downstream"
                """.trimIndent()
            )
            downstream.writeBuild(
                extra = "dependencies { implementation(\"$LIBRARY:1.1.0\") }",
                kreateBlock = """
                    project {
                        name = "downstream"
                        version { property = "downstream.version" }
                        publish {
                            enabled = true
                            repositories { gitlab { enabled = true } }
                        }
                    }
                    ${KreateBuildFixture.platformBlock}
                """.trimIndent()
            )
            val build = downstream.file("build.gradle.kts")
            build.writeText(build.readText().replace("group = \"com.example\"", "group = \"com.davils.fixture\""))
            downstream.write("gradle.properties", "downstream.version=2.0.0")
            downstream.writeKotlin("Downstream.kt", "class Downstream")

            downstream.build("kreateLocalPublish")

            val published = File(upstream.mavenRepository, "com/davils/fixture/downstream/2.0.0-local-SNAPSHOT")
            val files = published.listFiles().orEmpty()
            val metadata = files.filter { file -> file.extension in setOf("pom", "module") }
            metadata.isNotEmpty() shouldBe true
            metadata.forEach { file -> file.readText() shouldNotContain "1.1.0-local-SNAPSHOT" }
        }
    }
})
