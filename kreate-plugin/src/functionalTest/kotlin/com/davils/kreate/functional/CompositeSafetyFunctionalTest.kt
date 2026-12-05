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
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

private const val VICTIM_MARKER: String = "VICTIM-LOADED-IN"

private const val VICTIM_NOT_FOUND: String = "Could not find com.davils:victim:1.1.0-local-SNAPSHOT"

private const val VICTIM_PATH: String = "com/davils/victim/1.1.0-local-SNAPSHOT"

private const val INCLUDED_TASK: String = "dependsOn(gradle.includedBuild(\"included\").task(\":y\"))"

private const val NESTED_TASK: String = "dependsOn(gradle.includedBuild(\"nested\").task(\":z\"))"

private const val PROVIDED_PLUGIN: String = """
plugins { `java-gradle-plugin` }
gradlePlugin { plugins { create("provided") { id = "provided"; implementationClass = "provided.Provided" } } }
"""

private const val PROVIDED_SOURCE: String = """
package provided;

public class Provided implements org.gradle.api.Plugin<org.gradle.api.initialization.Settings> {
    public void apply(org.gradle.api.initialization.Settings settings) {
    }
}
"""

private const val ROOT_WITH_PLUGIN_BUILD: String = """
pluginManagement {
    repositories { gradlePluginPortal() }
    includeBuild("plugins")
}
plugins {
    id("provided")
    id("com.davils.kreate.settings")
}
rootProject.name = "app"
"""

private fun dependingOn(build: String, task: String): String =
    """tasks.register("x") { dependsOn(gradle.includedBuild("$build").task(":$task")) }"""

class CompositeSafetyFunctionalTest : FunSpec({

    val workspace = kreateWorkspace()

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

    context("a composite whose root build admits local builds") {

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
                plugins {
                    id("com.davils.kreate.settings")
                    id("provided")
                }
                rootProject.name = "included"
                """.trimIndent()
            )
            app.write("included/plugins/settings.gradle.kts", pluginSettings)
            app.write("included/plugins/build.gradle.kts", victimScript("plugins"))
            app.write("included/plugins/src/main/java/provided/Provided.java", PROVIDED_SOURCE)
            return app
        }

        fun providingPlugin(app: KreateBuildFixture, pluginSettings: String) {
            app.write("settings.gradle.kts", ROOT_WITH_PLUGIN_BUILD)
            app.write("plugins/settings.gradle.kts", pluginSettings)
            app.write("plugins/build.gradle.kts", PROVIDED_PLUGIN)
            app.write("plugins/src/main/java/provided/Provided.java", PROVIDED_SOURCE)
            app.admitLocalBuilds()
        }

        val unprotected = "\nrootProject.name = \"unprotected\""

        test("loads the build script of a build without the settings plugin where nothing admits local builds") {
            val app = includingNested(PLUGIN_REPOSITORIES + unprotected, admits = false)

            val result = app.build("x", "--dependency-verification=off")

            result.output shouldContain "$VICTIM_MARKER-nested true"
        }

        test("protects an included build without the settings plugin") {
            val app = composite(PLUGIN_REPOSITORIES + unprotected)
            app.write("included/build.gradle.kts", victimScript("included").replace("tasks.register(\"z\")", ""))
            app.write("build.gradle.kts", dependingOn("unprotected", "help"))

            val result = app.buildAndFail("x", "--dependency-verification=off")

            result.output shouldContain VICTIM_NOT_FOUND
            result.output shouldNotContain VICTIM_MARKER
        }

        test("protects the settings script of an included build before it runs") {
            val app = composite(
                PLUGIN_REPOSITORIES + """
                buildscript {
                    repositories { maven("${victimRepository.toURI()}") }
                    dependencies { classpath("com.davils:victim:1.1.0-local-SNAPSHOT") }
                }
                println("$VICTIM_MARKER-settings " + (buildscript.classLoader.getResource("victim.txt") != null))
                rootProject.name = "included"
                """.trimIndent()
            )

            val result = app.buildAndFail("help", "--dependency-verification=off")

            result.output shouldContain VICTIM_NOT_FOUND
            result.output shouldNotContain VICTIM_MARKER
        }

        test("passes once every included build applies the settings plugin") {
            val app = composite(PLUGIN_REPOSITORIES + settingsNamed("included"))

            app.build("help", "--dependency-verification=off")
        }

        test("protects a nested included build without the settings plugin") {
            val app = includingNested(PLUGIN_REPOSITORIES + "\nrootProject.name = \"nested\"")

            val result = app.buildAndFail("x", "--dependency-verification=off")

            result.output shouldContain VICTIM_NOT_FOUND
            result.output shouldNotContain VICTIM_MARKER
        }

        test("refuses a nested included build without plugin repositories before it is configured") {
            val app = includingNested("rootProject.name = \"nested\"")

            val result = app.buildAndFail("x", "--dependency-verification=off")

            result.output shouldContain "declares no plugin repositories"
            result.output shouldContain "nested"
            result.output shouldNotContain VICTIM_MARKER
        }

        test("passes a nested included build that applies the settings plugin") {
            val app = includingNested(PLUGIN_REPOSITORIES + settingsNamed("nested"))
            app.write("included/nested/build.gradle.kts", "tasks.register(\"z\")")

            app.build("x", "--dependency-verification=off")
        }

        test("protects a plugin build of an included build without the settings plugin") {
            val app = includingPluginBuild(PLUGIN_REPOSITORIES + "\nrootProject.name = \"plugins\"")

            val result = app.buildAndFail("help", "--dependency-verification=off")

            result.output shouldContain VICTIM_NOT_FOUND
            result.output shouldNotContain VICTIM_MARKER
        }

        test("passes a plugin build of an included build that applies the settings plugin") {
            val app = includingPluginBuild(PLUGIN_REPOSITORIES + settingsNamed("plugins"))
            app.write("included/plugins/build.gradle.kts", PROVIDED_PLUGIN)

            app.build("help", "--dependency-verification=off")
        }

        test("refuses a plugin build of the root without the settings plugin, though only after configuring it") {
            val app = KreateBuildFixture.createIn(workspace)
            providingPlugin(app, "rootProject.name = \"plugins\"")
            app.write("build.gradle.kts", "")

            val result = app.buildAndFail("help", "--dependency-verification=off")

            result.output shouldContain "was configured before Kreate could protect it"
            result.output shouldContain "plugins"
        }

        test("protects what a plugin build of the root includes, when that plugin build applies the plugin") {
            val app = KreateBuildFixture.createIn(workspace)
            providingPlugin(app, PLUGIN_REPOSITORIES + settingsNamed("plugins") + "\nincludeBuild(\"q\")")
            app.write("plugins/q/settings.gradle.kts", PLUGIN_REPOSITORIES + "\nrootProject.name = \"q\"")
            app.write("plugins/q/build.gradle.kts", victimScript("q"))
            app.write("build.gradle.kts", dependingOn("q", "z"))

            val result = app.buildAndFail("x", "--dependency-verification=off")

            result.output shouldContain VICTIM_NOT_FOUND
            result.output shouldNotContain VICTIM_MARKER
        }

        test("protects buildSrc of the root without the settings plugin") {
            val app = KreateBuildFixture.createIn(workspace)
            app.write("settings.gradle.kts", PLUGIN_REPOSITORIES + settingsNamed("app"))
            app.write("build.gradle.kts", "")
            app.write("buildSrc/settings.gradle.kts", PLUGIN_REPOSITORIES)
            app.write("buildSrc/build.gradle.kts", victimScript("buildSrc"))
            app.admitLocalBuilds()

            val result = app.buildAndFail("help", "--dependency-verification=off")

            result.output shouldContain VICTIM_NOT_FOUND
            result.output shouldNotContain VICTIM_MARKER
        }

        test("refuses buildSrc of the root without plugin repositories before it is configured") {
            val app = KreateBuildFixture.createIn(workspace)
            app.write("settings.gradle.kts", PLUGIN_REPOSITORIES + settingsNamed("app"))
            app.write("build.gradle.kts", "")
            app.write("buildSrc/build.gradle.kts", victimScript("buildSrc"))
            app.admitLocalBuilds()

            val result = app.buildAndFail("help", "--dependency-verification=off")

            result.output shouldContain "declares no plugin repositories"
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

        test("protects buildSrc of an included build without the settings plugin") {
            val app = composite(PLUGIN_REPOSITORIES + settingsNamed("included"))
            app.write("included/buildSrc/settings.gradle.kts", PLUGIN_REPOSITORIES)
            app.write("included/buildSrc/build.gradle.kts", victimScript("buildSrc"))
            app.write("build.gradle.kts", dependingOn("included", "help"))

            val result = app.buildAndFail("x", "--dependency-verification=off")

            result.output shouldContain VICTIM_NOT_FOUND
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
    }
})
