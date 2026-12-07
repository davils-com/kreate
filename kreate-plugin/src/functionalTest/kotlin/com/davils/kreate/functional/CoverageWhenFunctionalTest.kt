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
import org.gradle.testkit.runner.TaskOutcome

private const val KOVER_PLUGIN: String = """id("org.jetbrains.kotlinx.kover")"""

private const val SHAPES: String = """
    package com.example

    sealed interface Shape

    class Circle(val radius: Int) : Shape

    class Square(val side: Int) : Shape

    class Line(val length: Int) : Shape

    fun measure(shape: Shape): Int = when (shape) {
        is Circle -> shape.radius * 3
        is Square -> shape.side * 4
        is Line -> shape.length
    }
"""

private const val SHAPES_TEST: String = """
    package com.example

    import kotlin.test.Test
    import kotlin.test.assertEquals

    class ShapesTest {
        @Test
        fun measuresEveryShape() {
            assertEquals(3, measure(Circle(1)))
            assertEquals(8, measure(Square(2)))
            assertEquals(5, measure(Line(5)))
        }
    }
"""

class CoverageWhenFunctionalTest : FunSpec({
    val workspace = kreateWorkspace()

    context("Coverage of an exhaustive when on Kotlin 2.5") {
        test("counts every branch of a when over a sealed type as covered in progressive mode at API version 2.4") {
            val fixture = KreateBuildFixture.createIn(workspace)
            fixture.writeSettings()
            fixture.writeKotlin("com/example/Shapes.kt", SHAPES)
            fixture.write("src/test/kotlin/com/example/ShapesTest.kt", SHAPES_TEST)
            fixture.writeBuild(
                kreateBlock = """
                    platform {
                        javaVersion = JavaVersion.VERSION_${KreateBuildFixture.javaVersion}
                        explicitApi = false
                        allWarningsAsErrors = true

                        compiler {
                            progressiveMode = true
                            languageVersion = org.jetbrains.kotlin.gradle.dsl.KotlinVersion.KOTLIN_2_5
                            apiVersion = org.jetbrains.kotlin.gradle.dsl.KotlinVersion.KOTLIN_2_4
                        }
                    }

                    project {
                        name = "Sample"
                        description = "Fixture"

                        coverage {
                            enabled = true

                            verify {
                                minLineCoverage = 100
                                minBranchCoverage = 100
                                minInstructionCoverage = 100
                            }
                        }
                    }
                """.trimIndent(),
                extraPlugins = listOf(KOVER_PLUGIN),
                extra = """
                    dependencies {
                        testImplementation(kotlin("test"))
                    }

                    tasks.test {
                        useJUnitPlatform()
                    }
                """.trimIndent()
            )

            val result = fixture.build("koverVerify")

            result.task(":koverVerify")?.outcome shouldBe TaskOutcome.SUCCESS
        }
    }
})
