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

package com.davils.kreate.local.task

import com.davils.kreate.capturedLogOf
import com.davils.kreate.freshDirectory
import com.davils.kreate.local.setup.SwitchOffSource
import com.davils.kreate.settings.local.LocalLibrary
import com.davils.kreate.settings.local.LocalModule
import com.davils.kreate.settings.local.STATE_EXTENSION
import com.davils.kreate.settings.local.TRUST_RULE_XML
import com.davils.kreate.settings.local.moduleDirectory
import com.davils.kreate.settings.local.writeLocalLibrary
import io.kotest.core.spec.style.FunSpec
import io.kotest.engine.spec.tempdir
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import org.gradle.testfixtures.ProjectBuilder
import java.io.File
import java.time.Duration
import java.time.Instant

private const val VERSION = "1.0.0-local-SNAPSHOT"

class LocalStatusTest : FunSpec({
    val workspace = tempdir()

    fun library(name: String, publishedAt: String?, modules: List<LocalModule>): LocalLibrary = LocalLibrary(
        library = name,
        group = "com.acme",
        repository = File("/work/$name"),
        version = VERSION,
        publishedAt = publishedAt,
        kreateVersion = "4.0.0",
        modules = modules
    )

    fun modulesOf(name: String): List<LocalModule> = listOf(LocalModule("com.acme", name))

    fun ago(duration: Duration): String {
        val now = Instant.now()
        return now.minus(duration).toString()
    }

    fun install(repository: File, library: LocalLibrary) {
        library.modules.forEach { module ->
            val directory = moduleDirectory(repository, module, library.version)
            directory.mkdirs()
        }
    }

    fun taskOf(state: File, repository: File, inactiveReason: String?): LocalStatus {
        val builder = ProjectBuilder.builder()
        builder.withProjectDir(workspace.freshDirectory("project"))
        val project = builder.build()
        val task = project.tasks.register("status", LocalStatus::class.java).get()
        task.stateDirectory.set(state)
        task.mavenLocal.set(repository)
        task.inactiveReason.set(inactiveReason)
        task.kreateVersion.set("5.7.0")
        task.rootSettingsName.set("settings.gradle.kts")
        task.signingKeyFingerprint.set("36F578E8AD2D4391E0FA6C18154C625FAD370063")
        return task
    }

    fun statusOf(state: File, repository: File, inactiveReason: String?): String {
        val task = taskOf(state, repository, inactiveReason)
        return capturedLogOf { task.report() }
    }

    fun write(file: File, content: String): File {
        file.parentFile.mkdirs()
        file.writeText(content)
        return file
    }

    context("LocalStatus") {
        test("explains how to publish when nothing is published locally") {
            val state = workspace.freshDirectory("state")
            val repository = workspace.freshDirectory("m2")

            val status = statusOf(state, repository, null)

            status shouldContain "Nothing is published locally."
            status shouldContain "./gradlew kreateLocalPublish"
        }

        test("lists a fully installed library and reports local mode as on") {
            val state = workspace.freshDirectory("state")
            val repository = workspace.freshDirectory("m2")
            val core = library("core", ago(Duration.ofSeconds(5)), listOf(LocalModule("com.acme", "core")))
            writeLocalLibrary(state, core)
            install(repository, core)

            val status = statusOf(state, repository, null)

            status shouldContain "1 library is published locally:"
            status shouldContain "just now"
            status shouldContain "1 module(s), published by Kreate 4.0.0"
            status shouldContain "Local mode is ON."
        }

        test("marks a library older than the version the build declares") {
            val state = workspace.freshDirectory("state")
            val repository = workspace.freshDirectory("m2")
            val core = library("core", ago(Duration.ofSeconds(5)), modulesOf("core"))
            writeLocalLibrary(state, core)
            install(repository, core)
            val task = taskOf(state, repository, null)
            task.declaredVersions.put("com.acme:core", "2.0.0")

            val status = capturedLogOf { task.report() }

            status shouldContain "OLDER than 2.0.0"
            status shouldContain "local mode keeps the release"
        }

        test("does not mark a library of the declared version") {
            val state = workspace.freshDirectory("state")
            val repository = workspace.freshDirectory("m2")
            val core = library("core", ago(Duration.ofSeconds(5)), modulesOf("core"))
            writeLocalLibrary(state, core)
            install(repository, core)
            val task = taskOf(state, repository, null)
            task.declaredVersions.put("com.acme:core", "1.0.0")

            val status = capturedLogOf { task.report() }

            status shouldNotContain "OLDER"
        }

        test("reports the age of every library in the largest fitting unit") {
            val state = workspace.freshDirectory("state")
            val repository = workspace.freshDirectory("m2")
            writeLocalLibrary(state, library("minutes", ago(Duration.ofMinutes(5)), modulesOf("minutes")))
            writeLocalLibrary(state, library("hours", ago(Duration.ofHours(3)), modulesOf("hours")))
            writeLocalLibrary(state, library("days", ago(Duration.ofDays(2)), modulesOf("days")))
            writeLocalLibrary(state, library("garbled", "yesterday", modulesOf("garbled")))

            val status = statusOf(state, repository, null)

            status shouldContain "4 libraries are published locally:"
            status shouldContain "5 min ago"
            status shouldContain "3 h ago"
            status shouldContain "2 d ago"
            status shouldContain "unknown"
        }

        test("warns about missing artifacts, shared coordinates and an inactive local mode") {
            val state = workspace.freshDirectory("state")
            val repository = workspace.freshDirectory("m2")
            val shared = LocalModule("com.acme", "shared")
            writeLocalLibrary(state, library("first", ago(Duration.ofSeconds(1)), listOf(shared)))
            writeLocalLibrary(state, library("second", ago(Duration.ofSeconds(1)), listOf(shared)))

            val status = statusOf(state, repository, "the build runs in CI")

            status shouldContain "recorded coordinate(s) are not installed: com.acme:shared:$VERSION"
            status shouldContain "claimed by more than one library"
            status shouldContain "Local mode is OFF for this build, because the build runs in CI."
        }

        test("names records of an older Kreate and how to republish them") {
            val state = workspace.freshDirectory("state")
            val repository = workspace.freshDirectory("m2")
            write(
                File(state, "com.acme.old$STATE_EXTENSION"),
                "library=old\ngroup=com.acme\nrepository=/work/old\nversion=1.0.0-SNAPSHOT\nmodules=com.acme:old\n"
            )

            val status = statusOf(state, repository, null)

            status shouldContain "1 record(s) were written by a Kreate older than 5.7.0 and are not resolved:"
            status shouldContain "republish: cd ${File("/work/old").path} && ./gradlew kreateLocalPublish"
            status shouldContain "Nothing is published locally."
        }
    }

    context("the setup diagnosis") {

        test("names every gap of a build that is not set up, each with its fix") {
            val directory = workspace.freshDirectory("unprepared")
            val task = taskOf(workspace.freshDirectory("state"), workspace.freshDirectory("m2"), null)
            val buildLogic = File(directory, "build-logic/settings.gradle.kts")
            task.buildLogicSettings.set(write(buildLogic, "rootProject.name = \"x\""))
            task.verificationMetadata.set(
                write(File(directory, "gradle/verification-metadata.xml"), "<verification-metadata/>")
            )
            task.localSwitchedOff.set(SwitchOffSource.PROJECT_PROPERTIES)

            val status = capturedLogOf { task.report() }

            status shouldContain "  GAP  The settings plugin is applied in settings.gradle.kts"
            status shouldContain "id(\"com.davils.kreate.settings\") version \"5.7.0\""
            status shouldContain "  GAP  The settings plugin is applied in build-logic/settings.gradle.kts"
            status shouldContain "val kreateLocal = kreateSettings.localRepository(this)"
            status shouldContain "  GAP  gradle/verification-metadata.xml admits local builds and nothing broader"
            status shouldContain "Remove kreate.local=false from gradle.properties."
            status shouldContain "6 gap(s) in the setup. Each one names its fix."
        }

        test("confirms a build that is set up") {
            val directory = workspace.freshDirectory("prepared")
            val task = taskOf(workspace.freshDirectory("state"), workspace.freshDirectory("m2"), null)
            task.repositoryRoute.set("SETTINGS")
            task.buildLogicSettings.set(
                write(
                    File(directory, "build-logic/settings.gradle.kts"),
                    "plugins { id(\"com.davils.kreate.settings\") }\n" +
                        "exclusiveContent { forRepositories(kreateSettings.localRepository(this)) }"
                )
            )
            task.verificationMetadata.set(
                write(
                    File(directory, "gradle/verification-metadata.xml"),
                    "<verification-metadata><configuration><verify-signatures>true</verify-signatures>" +
                        "<trusted-artifacts>$TRUST_RULE_XML</trusted-artifacts></configuration></verification-metadata>"
                )
            )

            val status = capturedLogOf { task.report() }

            status shouldContain "  ok   The local repository is declared in the exclusiveContent block of settings"
            status shouldContain "The build is set up for local development."
        }

        test("reads a Groovy build-logic settings script and names it") {
            val directory = workspace.freshDirectory("groovy")
            val task = taskOf(workspace.freshDirectory("state"), workspace.freshDirectory("m2"), null)
            task.rootSettingsName.set("settings.gradle")
            task.buildLogicSettings.set(File(directory, "build-logic/settings.gradle.kts"))
            task.buildLogicGroovySettings.set(
                write(File(directory, "build-logic/settings.gradle"), "plugins { id 'com.davils.kreate.settings' }")
            )

            val status = capturedLogOf { task.report() }

            status shouldContain "  GAP  The settings plugin is applied in settings.gradle\n"
            status shouldContain "  ok   The settings plugin is applied in build-logic/settings.gradle\n"
            status shouldContain
                "  GAP  The local repository is declared in the exclusiveContent block of build-logic/settings.gradle\n"
        }

        test("reports a missing trust rule even while local mode is off, with the gaps of the policy") {
            val directory = workspace.freshDirectory("policy")
            val task = taskOf(workspace.freshDirectory("state"), workspace.freshDirectory("m2"), "it is off")
            task.repositoryRoute.set("SETTINGS")
            task.committedVerificationMode.set("lenient")
            task.verificationMetadata.set(
                write(File(directory, "gradle/verification-metadata.xml"), "<verification-metadata/>")
            )

            val status = capturedLogOf { task.report() }

            status shouldContain "Local mode is on, but the trust rule for local builds is missing."
            status shouldContain "gradle.properties sets org.gradle.dependency.verification=lenient."
        }
    }
})
