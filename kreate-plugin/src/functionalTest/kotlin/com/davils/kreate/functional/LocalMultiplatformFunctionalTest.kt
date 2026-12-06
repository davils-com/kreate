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

private const val LIBRARY: String = "com.davils.fixture:shared"

class LocalMultiplatformFunctionalTest : FunSpec({

    val workspace = kreateWorkspace()

    fun producer(): KreateBuildFixture {
        val fixture = KreateBuildFixture.createIn(workspace)
        fixture.writeSettings("shared")
        fixture.writeMultiplatformBuild(
            kreateBlock = """
                project {
                    name = "shared"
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
        fixture.writeKotlin("commonMain", "com/davils/fixture/Shared.kt", "package com.davils.fixture\n\nclass Shared")
        fixture.build("kreateLocalPublish")
        return fixture
    }

    fun consumer(producer: KreateBuildFixture): KreateBuildFixture {
        val fixture = KreateBuildFixture.createIn(workspace)
        fixture.resolvingFrom(producer)
        fixture.write(
            "settings.gradle.kts",
            """
            plugins {
                id("com.davils.kreate.settings")
            }

            rootProject.name = "consumer"
            """.trimIndent()
        )
        fixture.write(
            "build.gradle.kts",
            """
            @file:OptIn(org.jetbrains.kotlin.gradle.ExperimentalWasmDsl::class)

            plugins {
                id("org.jetbrains.kotlin.multiplatform")
            }

            repositories {
                mavenCentral()
            }

            kotlin {
                jvm()
                wasmJs { nodejs() }

                sourceSets {
                    commonMain.dependencies {
                        implementation("$LIBRARY:1.1.0")
                    }
                }
            }
            """.trimIndent()
        )
        fixture.writeKotlin(
            "commonMain",
            "com/example/Consumer.kt",
            "package com.example\n\nclass Consumer(val shared: com.davils.fixture.Shared)"
        )
        return fixture
    }

    context("a multiplatform library published locally") {

        test("compiles the common code of a multiplatform consumer against its metadata variant") {
            val app = consumer(producer())

            val result = app.build("compileCommonMainKotlinMetadata", "compileKotlinJvm")

            result.output shouldContain "Kreate local mode is ON"
            result.output shouldNotContain "did not install into the local repository"
            result.task(":compileCommonMainKotlinMetadata")?.outcome shouldBe TaskOutcome.SUCCESS
            result.task(":compileKotlinJvm")?.outcome shouldBe TaskOutcome.SUCCESS
        }
    }
})
