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
import java.io.File
import java.util.Properties
import kotlin.io.path.createTempDirectory

private const val GRADLE_HOME_PROPERTY: String = "kreate.test.gradleHome"

private const val PLUGIN_METADATA: String = "plugin-under-test-metadata.properties"

private const val IMPLEMENTATION_CLASSPATH: String = "implementation-classpath"

private const val GROUP: String = "com.davils.fixture"

class LocalWorkspaceVerificationFunctionalTest : FunSpec({

    val workspace = kreateWorkspace()

    fun pluginClasspath(): List<String> {
        val loader = Thread.currentThread().contextClassLoader
        val properties = Properties()
        loader.getResourceAsStream(PLUGIN_METADATA).use { stream -> properties.load(stream) }
        val classpath = properties.getProperty(IMPLEMENTATION_CLASSPATH).orEmpty()
        return classpath.split(File.pathSeparatorChar)
    }

    fun testKitUserHome(): File {
        val temporary = System.getProperty("java.io.tmpdir")
        return File(temporary, ".gradle-test-kit-${System.getProperty("user.name")}")
    }

    fun write(file: File, content: String) {
        file.parentFile.mkdirs()
        file.writeText(content + "\n")
    }

    fun wrapper(directory: File) {
        val gradleHome = System.getProperty(GRADLE_HOME_PROPERTY).orEmpty()
        val javaHome = System.getProperty("java.home")
        val gradle = "$gradleHome/bin/gradle --no-daemon --gradle-user-home ${testKitUserHome()}"
        val script = File(directory, "gradlew")
        write(script, "#!/bin/sh\nJAVA_HOME=\"$javaHome\" exec $gradle \"${'$'}@\"")
        script.setExecutable(true)
    }

    fun settingsOf(name: String, classpath: File, releases: File): String =
        """
            pluginManagement {
                repositories {
                    gradlePluginPortal()
                }
            }

            buildscript {
                dependencies {
                    classpath(files(java.io.File("${classpath.invariantSeparatorsPath}").readLines()))
                }
            }

            apply(plugin = "com.davils.kreate.settings")

            dependencyResolutionManagement {
                repositoriesMode = RepositoriesMode.FAIL_ON_PROJECT_REPOS

                repositories {
                    val kreate = extensions.getByType(com.davils.kreate.settings.KreateSettingsExtension::class.java)
                    val davilsReleases = maven("${releases.toURI()}") { name = "DavilsReleases" }
                    val kreateLocal = kreate.localRepository(this)
                    mavenCentral()

                    exclusiveContent {
                        forRepositories(*listOfNotNull(davilsReleases, kreateLocal).toTypedArray())
                        filter { includeGroupAndSubgroups("com.davils") }
                    }
                }
            }

            rootProject.name = "$name"
        """.trimIndent()

    fun buildOf(name: String, dependsOn: String?): String {
        val dependency = dependsOn?.let { upstream -> "implementation(\"$GROUP:$upstream:1.0.0\")" }.orEmpty()
        return """
            plugins {
                id("org.jetbrains.kotlin.jvm")
                id("com.davils.kreate")
            }

            group = "$GROUP"

            dependencies {
                $dependency
            }

            kreate {
                project {
                    name = "$name"
                    version { property = "$name.version" }
                    publish {
                        enabled = true
                        repositories { gitlab { enabled = true } }
                    }
                }
                platform {
                    javaVersion = JavaVersion.VERSION_${KreateBuildFixture.javaVersion}
                    explicitApi = false
                    allWarningsAsErrors = false
                }
            }
        """.trimIndent()
    }

    fun propertiesOf(root: File, name: String): String =
        """
            $name.version=1.0.0
            org.gradle.dependency.verification=strict
            kreate.local.state.dir=${File(root, "state").invariantSeparatorsPath}
            systemProp.maven.repo.local=${File(root, "maven-local").invariantSeparatorsPath}
        """.trimIndent()

    val toolchainTrust = """<trust group="^(?!com[.]davils).*${'$'}" regex="true" reason="The toolchain."/>"""

    val localTrust = KreateBuildFixture.LOCAL_TRUST_RULE

    val verificationMetadata = """
        <?xml version="1.0" encoding="UTF-8"?>
        <verification-metadata xmlns="https://schema.gradle.org/dependency-verification">
           <configuration>
              <verify-metadata>true</verify-metadata>
              <verify-signatures>true</verify-signatures>
              <key-servers enabled="false"/>
              <trusted-artifacts>
                 $toolchainTrust
                 $localTrust
              </trusted-artifacts>
           </configuration>
           <components/>
        </verification-metadata>
    """.trimIndent()

    fun library(root: File, name: String, classpath: File, dependsOn: String?, source: String) {
        val directory = File(root, name)
        write(File(directory, "settings.gradle.kts"), settingsOf(name, classpath, File(root, "releases")))
        write(File(directory, "build.gradle.kts"), buildOf(name, dependsOn))
        write(File(directory, "gradle.properties"), propertiesOf(root, name))
        write(File(directory, "gradle/verification-metadata.xml"), verificationMetadata)
        write(File(directory, "src/main/kotlin/fixture/$name/Source.kt"), "package fixture.$name\n\n$source")
        wrapper(directory)
    }

    fun orchestrator(root: File): KreateBuildFixture {
        val fixture = KreateBuildFixture(File(root, "tooling").apply { mkdirs() })
        fixture.sharedLocations(File(root, "state"), File(root, "maven-local"))
        fixture.writeSettings("tooling")
        fixture.writeBuild(
            kreateBlock = """
                project {
                    name = "tooling"
                    version { property = "tooling.version" }
                }
                ${KreateBuildFixture.platformBlock}
                local {
                    workspace {
                        root = file("..")

                        library("alpha")
                        library("beta")  { dependsOn("alpha") }
                        library("gamma") { dependsOn("beta") }
                    }
                }
            """.trimIndent()
        )
        fixture.write("gradle.properties", "tooling.version=1.0.0")
        fixture.writeKotlin("Tooling.kt", "class Tooling")
        return fixture
    }

    context("kreateLocalPublishAll").config(enabledOrReasonIf = requiresPosixShell, tags = setOf(Slow)) {
        test("publishes three repositories in order while each verifies signatures strictly") {
            val root = createTempDirectory(workspace.toPath(), "chain").toFile()
            val classpath = File(root, "plugin-classpath.txt")
            classpath.writeText(pluginClasspath().joinToString("\n"))
            library(root, "alpha", classpath, null, "class Alpha { fun name(): String = \"alpha\" }")
            library(root, "beta", classpath, "alpha", "class Beta { fun name() = fixture.alpha.Alpha().name() }")
            library(root, "gamma", classpath, "beta", "class Gamma { fun name() = fixture.beta.Beta().name() }")

            orchestrator(root).build("kreateLocalPublishAll")

            listOf("alpha", "beta", "gamma").forEach { name ->
                val installed = File(root, "maven-local/com/davils/fixture/$name/1.0.0-local-SNAPSHOT")
                File(installed, "$name-1.0.0-local-SNAPSHOT.jar").isFile shouldBe true
            }
        }
    }
})
