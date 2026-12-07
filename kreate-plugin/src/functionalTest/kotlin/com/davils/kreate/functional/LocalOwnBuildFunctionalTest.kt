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
import org.gradle.testkit.runner.TaskOutcome

private const val LOCAL: String = "1.1.0-local-SNAPSHOT"

private const val CORE_SOURCE: String = "shelf-core/src/main/kotlin/com/example/shelf/Core.kt"

private const val TESTING_SOURCE: String = "shelf-testing/src/main/kotlin/com/example/shelf/Testing.kt"

class LocalOwnBuildFunctionalTest : FunSpec({

    val workspace = kreateWorkspace()

    fun projectScript(name: String, extra: String = ""): String =
        """
        plugins {
            id("org.jetbrains.kotlin.jvm")
            id("com.davils.kreate")
        }

        group = "com.example"

        repositories {
            mavenCentral()
        }

        kreate {
            project {
                name = "$name"
                version { property = "library.version" }
                publish {
                    enabled = true
                    repositories { gitlab { enabled = true } }
                }
            }
            ${KreateBuildFixture.platformBlock}
        }

        $extra
        """.trimIndent()

    fun library(): KreateBuildFixture {
        val fixture = KreateBuildFixture.createIn(workspace)
        fixture.write(
            "settings.gradle.kts",
            """
            plugins {
                id("com.davils.kreate.settings")
            }

            rootProject.name = "shelf"

            include("shelf-core", "shelf-testing")
            """.trimIndent()
        )
        fixture.write("gradle.properties", "library.version=1.1.0")
        fixture.write("build.gradle.kts", projectScript("shelf"))
        fixture.write("src/main/kotlin/com/example/shelf/Shelf.kt", "package com.example.shelf\n\nclass Shelf")
        fixture.write("shelf-core/build.gradle.kts", projectScript("shelf-core"))
        val testing = """
            dependencies {
                implementation(project(":shelf-core"))
            }

            kreate {
                assurance {
                    enabled = true
                    dependencyPolicy { enabled = true }
                }
            }
        """.trimIndent()
        fixture.write("shelf-testing/build.gradle.kts", projectScript("shelf-testing", testing))
        fixture.write(CORE_SOURCE, "package com.example.shelf\n\nclass Core { fun value(): Int = 1 }")
        fixture.write(TESTING_SOURCE, "package com.example.shelf\n\nfun probe(): Int = Core().value()")
        return fixture
    }

    fun KreateBuildFixture.changeCore() {
        write(CORE_SOURCE, "package com.example.shelf\n\nclass Core { fun value(): Int = 1\n fun added(): Int = 2 }")
        write(TESTING_SOURCE, "package com.example.shelf\n\nfun probe(): Int = Core().added()")
    }

    fun publishedAndChanged(): KreateBuildFixture {
        val shelf = library()
        shelf.build("kreateLocalPublish")
        shelf.changeCore()
        return shelf
    }

    context("a library with a local build of its own") {

        test("resolves a project of its own as the project, never as its stale local build") {
            val shelf = publishedAndChanged()

            val result = shelf.build(":shelf-testing:dependencies", "--configuration", "runtimeClasspath")

            result.output shouldContain "Kreate local mode is ON"
            result.output shouldContain "project :shelf-core"
            result.output shouldNotContain "com.example:shelf-core:$LOCAL"
        }

        test("tells its own projects apart under isolated projects as well") {
            val shelf = publishedAndChanged()

            val result = shelf.build(
                ":shelf-testing:dependencies",
                "--configuration",
                "runtimeClasspath",
                "-Dorg.gradle.unsafe.isolated-projects=true"
            )

            result.output shouldContain "project :shelf-core"
            result.output shouldNotContain "com.example:shelf-core:$LOCAL"
        }

        test("checks against the project and reports no local build of its own") {
            val shelf = publishedAndChanged()

            val result = shelf.build("check")

            result.task(":shelf-testing:compileKotlin")?.outcome shouldBe TaskOutcome.SUCCESS
            result.output shouldNotContain "LOCAL_BUILD"
        }

        test("publishes locally again what it builds against the project") {
            val shelf = publishedAndChanged()

            val result = shelf.build("kreateLocalPublish")

            result.task(":shelf-testing:compileKotlin")?.outcome shouldBe TaskOutcome.SUCCESS
        }
    }

    context("a consumer of that library") {

        test("still resolves the local build, as published last") {
            val shelf = publishedAndChanged()
            shelf.build("kreateLocalPublish")
            val app = KreateBuildFixture.createIn(workspace)
            app.resolvingFrom(shelf)
            app.write(
                "settings.gradle.kts",
                """
                plugins {
                    id("com.davils.kreate.settings")
                }

                rootProject.name = "consumer"
                """.trimIndent()
            )
            app.write(
                "build.gradle.kts",
                """
                plugins {
                    id("org.jetbrains.kotlin.jvm")
                }

                repositories {
                    mavenCentral()
                }

                dependencies {
                    implementation("com.example:shelf-core:1.1.0")
                    implementation("com.example:shelf-testing:1.1.0")
                }
                """.trimIndent()
            )
            app.write("src/main/kotlin/App.kt", "fun app(): Int = com.example.shelf.Core().added()")

            val result = app.build("compileKotlin", "dependencies", "--configuration", "runtimeClasspath")

            result.output shouldContain "com.example:shelf-core:1.1.0 -> $LOCAL"
            result.output shouldContain "com.example:shelf-testing:1.1.0 -> $LOCAL"
            result.task(":compileKotlin")?.outcome shouldBe TaskOutcome.SUCCESS
        }

        test("resolves the library as the included build when the consumer includes it") {
            val shelf = publishedAndChanged()
            val app = KreateBuildFixture.createIn(workspace)
            app.resolvingFrom(shelf)
            app.write(
                "settings.gradle.kts",
                """
                plugins {
                    id("com.davils.kreate.settings")
                }

                rootProject.name = "consumer"

                includeBuild("${shelf.rootDirectory.invariantSeparatorsPath}")
                """.trimIndent()
            )
            app.write(
                "build.gradle.kts",
                """
                plugins {
                    id("org.jetbrains.kotlin.jvm")
                }

                repositories {
                    mavenCentral()
                }

                dependencies {
                    implementation("com.example:shelf-core:1.1.0")
                }
                """.trimIndent()
            )
            app.write("src/main/kotlin/App.kt", "fun app(): Int = com.example.shelf.Core().added()")

            val result = app.build("compileKotlin", "dependencies", "--configuration", "runtimeClasspath")

            val project = "project ':${shelf.rootDirectory.name}:shelf-core'"
            result.output shouldContain "com.example:shelf-core:1.1.0 -> $project"
            result.output shouldNotContain "com.example:shelf-core:1.1.0 -> $LOCAL"
            result.task(":compileKotlin")?.outcome shouldBe TaskOutcome.SUCCESS
        }
    }
})
