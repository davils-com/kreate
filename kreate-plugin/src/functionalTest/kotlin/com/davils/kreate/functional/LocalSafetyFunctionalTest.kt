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

private const val PLUGIN_REPOSITORIES: String = """
pluginManagement {
    repositories {
        gradlePluginPortal()
    }
}
"""

private const val VICTIM_MARKER: String = "VICTIM-LOADED-IN"

private const val VICTIM_PATH: String = "com/davils/victim/1.1.0-local-SNAPSHOT"

private const val INCLUDED_TASK: String = "dependsOn(gradle.includedBuild(\"included\").task(\":y\"))"

private const val NESTED_TASK: String = "dependsOn(gradle.includedBuild(\"nested\").task(\":z\"))"

private const val LOCAL_LIBRARY_BUILD: String = """
plugins { `java-library` }
group = "com.davils.fixture"
version = "1.1.0-local-SNAPSHOT"
"""

private fun includeBuildOf(build: KreateBuildFixture): String =
    "\nincludeBuild(\"${build.rootDirectory.invariantSeparatorsPath}\")\n"

private fun settingsNamed(name: String): String =
    "plugins { id(\"com.davils.kreate.settings\") }\nrootProject.name = \"$name\""

class LocalSafetyFunctionalTest : FunSpec({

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

    fun fakeRemote(version: String): File {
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

    val victimRepository: File by lazy {
        val repository = File(workspace, "victim-repository")
        val directory = File(repository, VICTIM_PATH)
        directory.mkdirs()
        File(directory, "victim-1.1.0-local-SNAPSHOT.pom").writeText(
            """
            <project xmlns="http://maven.apache.org/POM/4.0.0">
              <modelVersion>4.0.0</modelVersion>
              <groupId>com.davils</groupId>
              <artifactId>victim</artifactId>
              <version>1.1.0-local-SNAPSHOT</version>
            </project>
            """.trimIndent()
        )
        ZipOutputStream(File(directory, "victim-1.1.0-local-SNAPSHOT.jar").outputStream()).use { jar ->
            jar.putNextEntry(ZipEntry("victim.txt"))
            jar.write("loaded from a remote that posed as a local build".toByteArray())
            jar.closeEntry()
        }
        repository
    }

    fun victimScript(name: String): String =
        """
        buildscript {
            repositories { maven("${victimRepository.toURI()}") }
            dependencies { classpath("com.davils:victim:1.1.0-local-SNAPSHOT") }
        }
        println("$VICTIM_MARKER-$name " + (buildscript.classLoader.getResource("victim.txt") != null))
        tasks.register("z")
        """.trimIndent()

    fun KreateBuildFixture.admitLocalBuilds() {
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

        fun composite(includedSettings: String, admits: Boolean = true): KreateBuildFixture {
            val app = KreateBuildFixture.createIn(workspace)
            val included = File(app.rootDirectory, "included")
            app.write("included/settings.gradle.kts", includedSettings)
            app.write("included/build.gradle.kts", "")
            app.write(
                "settings.gradle.kts",
                PLUGIN_REPOSITORIES + """
                plugins { id("com.davils.kreate.settings") }
                includeBuild("${included.invariantSeparatorsPath}")
                rootProject.name = "app"
                """.trimIndent()
            )
            app.write("build.gradle.kts", "")
            if (admits) app.admitLocalBuilds()
            return app
        }

        fun includingNested(nestedSettings: String, admits: Boolean = true): KreateBuildFixture {
            val app = composite(
                PLUGIN_REPOSITORIES + """
                plugins { id("com.davils.kreate.settings") }
                includeBuild("nested")
                rootProject.name = "included"
                """.trimIndent(),
                admits
            )
            app.write("included/nested/settings.gradle.kts", nestedSettings)
            app.write("included/nested/build.gradle.kts", victimScript("nested"))
            app.write("included/build.gradle.kts", "tasks.register(\"y\") { $NESTED_TASK }")
            app.write("build.gradle.kts", "tasks.register(\"x\") { $INCLUDED_TASK }")
            return app
        }

        fun includingPluginBuild(pluginSettings: String): KreateBuildFixture {
            val app = composite(
                """
                pluginManagement {
                    repositories { gradlePluginPortal() }
                    includeBuild("plugins")
                }
                plugins { id("com.davils.kreate.settings") }
                rootProject.name = "included"
                """.trimIndent()
            )
            app.write("included/plugins/settings.gradle.kts", pluginSettings)
            app.write("included/plugins/build.gradle.kts", victimScript("plugins"))
            return app
        }

        test("fails while an included build lacks the settings plugin") {
            val app = composite("rootProject.name = \"included\"")

            val result = app.buildAndFail("help", "--dependency-verification=off")

            result.output shouldContain "does not apply the Kreate settings plugin"
            result.output shouldContain "included"
        }

        test("passes once every included build applies the settings plugin") {
            val app = composite(PLUGIN_REPOSITORIES + settingsNamed("included"))

            val result = app.build("help", "--dependency-verification=off")

            result.output shouldNotContain "does not apply the Kreate"
        }

        test("loads the build script of a build without the settings plugin where nothing admits local builds") {
            val app = includingNested("rootProject.name = \"nested\"", admits = false)

            val result = app.build("x", "--dependency-verification=off")

            result.output shouldContain "$VICTIM_MARKER-nested true"
        }

        test("refuses a nested included build without the settings plugin before it is configured") {
            val app = includingNested("rootProject.name = \"nested\"")

            val result = app.buildAndFail("x", "--dependency-verification=off")

            result.output shouldContain "does not apply the Kreate settings plugin"
            result.output shouldContain "nested"
            result.output shouldNotContain VICTIM_MARKER
        }

        test("passes a nested included build that applies the settings plugin") {
            val app = includingNested(PLUGIN_REPOSITORIES + settingsNamed("nested"))
            app.write("included/nested/build.gradle.kts", "tasks.register(\"z\")")

            app.build("x", "--dependency-verification=off")
        }

        test("refuses a plugin build of an included build without the settings plugin before it is configured") {
            val app = includingPluginBuild("rootProject.name = \"plugins\"")

            val result = app.buildAndFail("help", "--dependency-verification=off")

            result.output shouldContain "does not apply the Kreate settings plugin"
            result.output shouldContain "plugins"
            result.output shouldNotContain VICTIM_MARKER
        }

        test("passes a plugin build of an included build that applies the settings plugin") {
            val app = includingPluginBuild(PLUGIN_REPOSITORIES + settingsNamed("plugins"))
            app.write("included/plugins/build.gradle.kts", "")

            app.build("help", "--dependency-verification=off")
        }

        test("refuses a plugin build of the root without the settings plugin, though only after configuring it") {
            val app = KreateBuildFixture.createIn(workspace)
            app.write(
                "settings.gradle.kts",
                """
                pluginManagement {
                    repositories { gradlePluginPortal() }
                    includeBuild("plugins")
                }
                ${settingsNamed("app")}
                """.trimIndent()
            )
            app.write("build.gradle.kts", "")
            app.write("plugins/settings.gradle.kts", "rootProject.name = \"plugins\"")
            app.write("plugins/build.gradle.kts", "")
            app.admitLocalBuilds()

            val result = app.buildAndFail("help", "--dependency-verification=off")

            result.output shouldContain "does not apply the Kreate settings plugin"
            result.output shouldContain "plugins"
        }

        test("refuses buildSrc of the root without the settings plugin before it is configured") {
            val app = KreateBuildFixture.createIn(workspace)
            app.write("settings.gradle.kts", PLUGIN_REPOSITORIES + settingsNamed("app"))
            app.write("build.gradle.kts", "")
            app.write("buildSrc/build.gradle.kts", victimScript("buildSrc"))
            app.admitLocalBuilds()

            val result = app.buildAndFail("help", "--dependency-verification=off")

            result.output shouldContain "does not apply the Kreate settings plugin"
            result.output shouldContain "buildSrc"
            result.output shouldNotContain VICTIM_MARKER
        }

        test("passes buildSrc of the root that applies the settings plugin") {
            val app = KreateBuildFixture.createIn(workspace)
            app.write("settings.gradle.kts", PLUGIN_REPOSITORIES + settingsNamed("app"))
            app.write("build.gradle.kts", "")
            app.write("buildSrc/settings.gradle.kts", PLUGIN_REPOSITORIES + settingsNamed("buildSrc"))
            app.write("buildSrc/build.gradle.kts", "")
            app.admitLocalBuilds()

            app.build("help", "--dependency-verification=off")
        }

        test("refuses buildSrc of an included build without the settings plugin before it is configured") {
            val app = composite(PLUGIN_REPOSITORIES + settingsNamed("included"))
            app.write("included/buildSrc/build.gradle.kts", victimScript("buildSrc"))

            val result = app.buildAndFail("help", "--dependency-verification=off")

            result.output shouldContain "does not apply the Kreate settings plugin"
            result.output shouldContain "buildSrc"
            result.output shouldNotContain VICTIM_MARKER
        }

        test("passes buildSrc of an included build that applies the settings plugin") {
            val app = composite(PLUGIN_REPOSITORIES + settingsNamed("included"))
            app.write("included/buildSrc/settings.gradle.kts", PLUGIN_REPOSITORIES + settingsNamed("buildSrc"))
            app.write("included/buildSrc/build.gradle.kts", "")

            app.build("help", "--dependency-verification=off")
        }

        test("fails while an included build leaves its plugin repositories implicit") {
            val app = composite(settingsNamed("included"))

            val result = app.buildAndFail("help", "--dependency-verification=off")

            result.output shouldContain "declares no plugin repositories"
            result.output shouldContain "included"
        }

        test("fails while a relocated included build leaves its plugin repositories implicit") {
            val app = composite(settingsNamed("included") + "\nrootProject.projectDir = file(\"sub\")")
            app.write("included/sub/build.gradle.kts", "")

            val result = app.buildAndFail("help", "--dependency-verification=off")

            result.output shouldContain "declares no plugin repositories"
            result.output shouldContain "included"
            result.output shouldNotContain "included${File.separator}sub"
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
