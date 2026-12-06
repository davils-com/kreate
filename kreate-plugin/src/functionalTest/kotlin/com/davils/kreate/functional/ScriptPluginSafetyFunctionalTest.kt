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

private const val ROOT_SETTINGS_REFUSAL: String = "does not apply the Kreate settings"

private const val EVIL_PLUGIN: String = "evil.gradle.kts"

private const val APPLY_EVIL_PLUGIN: String = "apply(from = \"$EVIL_PLUGIN\")"

private const val DEPENDS_ON_INCLUDED: String =
    """tasks.register("x") { dependsOn(gradle.includedBuild("included").task(":z")) }"""

private const val ROOT_INCLUDING_X: String = """
includeBuild("x")
rootProject.name = "app"
"""

private const val ROOT_INCLUDING_Y_AND_X: String = """
includeBuild("y")
includeBuild("x")
rootProject.name = "app"
"""

class ScriptPluginSafetyFunctionalTest : FunSpec({

    val workspace = kreateWorkspace()

    val victimRepository: File by lazy { writeVictimRepository(File(workspace, "victim-repository")) }

    fun rootBuild(settings: String = PLUGIN_REPOSITORIES + settingsNamed("app")): KreateBuildFixture {
        val app = KreateBuildFixture.createIn(workspace)
        app.write("settings.gradle.kts", settings)
        app.write("build.gradle.kts", "")
        app.admitLocalBuilds()
        return app
    }

    fun includedBuild(app: KreateBuildFixture, name: String, settings: String) {
        app.write("$name/settings.gradle.kts", PLUGIN_REPOSITORIES + settings + "\nrootProject.name = \"$name\"")
        app.write("$name/build.gradle.kts", "tasks.register(\"z\")")
    }

    fun KreateBuildFixture.refusesTheVictim(vararg tasks: String, missing: String = VICTIM_NOT_FOUND) {
        val result = buildAndFail(*tasks, "--dependency-verification=off")

        result.output shouldContain missing
        result.output shouldNotContain VICTIM_MARKER
    }

    context("a script plugin with a build script of its own") {

        test("cannot load a local version from a remote in a project of the root build") {
            val app = rootBuild()
            app.write("build.gradle.kts", APPLY_EVIL_PLUGIN)
            app.write(EVIL_PLUGIN, victimScriptPlugin(victimRepository, "root-project"))

            app.refusesTheVictim("help")
        }

        test("cannot load one picked by a dynamic version") {
            val app = rootBuild()
            app.write("build.gradle.kts", APPLY_EVIL_PLUGIN)
            app.write(EVIL_PLUGIN, victimScriptPlugin(victimRepository, "dynamic", "1.+"))

            app.refusesTheVictim("help", missing = "Could not find any matches for com.davils:victim:1.+")
        }

        test("cannot load one in the settings script of the root build") {
            val app = rootBuild(PLUGIN_REPOSITORIES + settingsNamed("app") + "\n$APPLY_EVIL_PLUGIN")
            app.write(EVIL_PLUGIN, victimScriptPlugin(victimRepository, "root-settings"))

            app.refusesTheVictim("help")
        }

        test("cannot load one in a project of an included build without the settings plugin") {
            val app = rootBuild(PLUGIN_REPOSITORIES + settingsNamed("app") + "\nincludeBuild(\"included\")")
            includedBuild(app, "included", "")
            app.write("included/build.gradle.kts", "$APPLY_EVIL_PLUGIN\ntasks.register(\"z\")")
            app.write("included/$EVIL_PLUGIN", victimScriptPlugin(victimRepository, "included-project"))
            app.write("build.gradle.kts", DEPENDS_ON_INCLUDED)

            app.refusesTheVictim("x")
        }

        test("cannot load one in the settings script of an included build without the settings plugin") {
            val app = rootBuild(PLUGIN_REPOSITORIES + settingsNamed("app") + "\nincludeBuild(\"included\")")
            includedBuild(app, "included", "\n$APPLY_EVIL_PLUGIN")
            app.write("included/$EVIL_PLUGIN", victimScriptPlugin(victimRepository, "included-settings"))

            app.refusesTheVictim("help")
        }

        test("loads one where nothing admits local builds, so the test above proves the refusal") {
            val app = rootBuild()
            app.file("gradle/verification-metadata.xml").delete()
            app.write("settings.gradle.kts", PLUGIN_REPOSITORIES + "\nrootProject.name = \"app\"")
            app.write("build.gradle.kts", APPLY_EVIL_PLUGIN)
            app.write(EVIL_PLUGIN, victimScriptPlugin(victimRepository, "unprotected"))

            val result = app.build("help", "--dependency-verification=off")

            result.output shouldContain "$VICTIM_MARKER-unprotected true"
        }
    }

    context("a repository that claims to be the local one") {

        listOf("true", "false").forEach { value ->
            test("is not exempt for a mark of $value set by the build") {
                val app = rootBuild()
                app.write(
                    "build.gradle.kts",
                    """
                    repositories {
                        maven {
                            url = uri("${victimRepository.toURI()}")
                            (this as ExtensionAware).extensions.extraProperties["com.davils.kreate.localRepository"] = $value
                        }
                    }
                    val probe = configurations.create("probe")
                    dependencies { probe("com.davils:victim:$VICTIM_VERSION") }
                    tasks.register("resolve") {
                        val files = probe.incoming.files
                        doLast { println("$VICTIM_MARKER " + files.files.map { it.name }) }
                    }
                    """.trimIndent()
                )

                val result = app.buildAndFail("resolve", "--dependency-verification=off")

                result.output shouldContain VICTIM_NOT_FOUND
                result.output shouldNotContain VICTIM_MARKER
            }
        }
    }

    context("a root build that carries the rule without the settings plugin") {

        test("fails as soon as an included build applies the settings plugin") {
            val app = rootBuild(PLUGIN_REPOSITORIES + ROOT_INCLUDING_X)
            includedBuild(app, "x", "\n" + settingsNamed("x").substringBefore("\n"))
            app.write("build.gradle.kts", victimScriptPlugin(victimRepository, "root"))

            val result = app.buildAndFail("help", "--dependency-verification=off")

            result.output shouldContain ROOT_SETTINGS_REFUSAL
            result.output shouldContain app.rootDirectory.name
            result.output shouldNotContain VICTIM_MARKER
        }

        test("fails for the root build first when an unprotected build was included before") {
            val app = rootBuild(
                PLUGIN_REPOSITORIES + ROOT_INCLUDING_Y_AND_X
            )
            includedBuild(app, "y", "")
            includedBuild(app, "x", "\n" + settingsNamed("x").substringBefore("\n"))

            val result = app.buildAndFail("help", "--dependency-verification=off")

            result.output shouldContain ROOT_SETTINGS_REFUSAL
            result.output shouldNotContain "was configured before Kreate could protect it"
        }
    }

    context("a timestamped local version") {

        fun timestamped(app: KreateBuildFixture, version: String) {
            val directory = File(victimRepository, "com/davils/victim/$VICTIM_VERSION")
            listOf("jar", "pom").forEach { extension ->
                val published = File(directory, "victim-$VICTIM_VERSION.$extension")
                published.copyTo(File(directory, "victim-$version.$extension"), overwrite = true)
            }
            app.write("build.gradle.kts", APPLY_EVIL_PLUGIN)
            app.write(EVIL_PLUGIN, victimScriptPlugin(victimRepository, "timestamped", version))
        }

        test("is not asked of a remote, even with dependency verification switched off") {
            val app = rootBuild()
            timestamped(app, "1.1.0-local-20261206.123456-1")

            val result = app.buildAndFail("help", "--dependency-verification=off")

            result.output shouldContain "Could not find com.davils:victim:1.1.0-local-20261206.123456-1"
            result.output shouldNotContain VICTIM_MARKER
        }

        test("is not admitted by the trust rule, so dependency verification refuses it as well") {
            val app = rootBuild()
            app.write("settings.gradle.kts", PLUGIN_REPOSITORIES + "\nrootProject.name = \"app\"")
            timestamped(app, "1.1.0-local-20261206.123456-2")

            val result = app.buildAndFail("help")

            result.output shouldContain "Dependency verification failed"
            result.output shouldNotContain VICTIM_MARKER
        }
    }
})
