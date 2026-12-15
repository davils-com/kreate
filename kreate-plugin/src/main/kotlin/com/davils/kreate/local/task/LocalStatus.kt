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

import com.davils.kreate.local.LocalWorkflowTaskNames
import com.davils.kreate.local.setup.SetupCheck
import com.davils.kreate.local.setup.SetupFacts
import com.davils.kreate.local.setup.SwitchOffSource
import com.davils.kreate.local.setup.diagnoseSetup
import com.davils.kreate.local.verification.TrustCheckContext
import com.davils.kreate.local.verification.TrustProblem
import com.davils.kreate.local.verification.auditVerificationMetadata
import com.davils.kreate.settings.local.LOCAL_VERSION_SUFFIX
import com.davils.kreate.settings.local.LocalLibrary
import com.davils.kreate.settings.local.LocalWorkspace
import com.davils.kreate.settings.local.escapedForMessage
import com.davils.kreate.settings.local.isOlderThanDeclared
import com.davils.kreate.settings.local.missingArtifacts
import com.davils.kreate.settings.local.publishedAtInstant
import com.davils.kreate.settings.local.readLocalWorkspace
import com.davils.kreate.task.KreateTask
import com.davils.kreate.task.KreateTaskGroup
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.provider.MapProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.Internal
import org.gradle.api.tasks.TaskAction
import org.gradle.work.DisableCachingByDefault
import java.io.File
import java.time.Duration
import java.time.Instant

@DisableCachingByDefault(because = "Reports machine state that changes outside this build.")
internal abstract class LocalStatus : KreateTask(
    "Reports which libraries are resolved from the local Maven repository, or why none are.",
    KreateTaskGroup.LOCAL
) {
    @get:Internal
    abstract val stateDirectory: DirectoryProperty

    @get:Internal
    abstract val mavenLocal: DirectoryProperty

    @get:Internal
    abstract val inactiveReason: Property<String>

    @get:Internal
    abstract val kreateVersion: Property<String>

    @get:Internal
    abstract val repositoryRoute: Property<String>

    @get:Internal
    abstract val rootSettingsName: Property<String>

    @get:Internal
    abstract val buildLogicSettings: RegularFileProperty

    @get:Internal
    abstract val buildLogicGroovySettings: RegularFileProperty

    @get:Internal
    abstract val signingKeyFingerprint: Property<String>

    @get:Internal
    abstract val committedVerificationMode: Property<String>

    @get:Internal
    abstract val verificationMetadata: RegularFileProperty

    @get:Internal
    abstract val localSwitchedOff: Property<SwitchOffSource>

    @get:Internal
    abstract val declaredVersions: MapProperty<String, String>

    @TaskAction
    fun report() {
        val state = stateDirectory.get().asFile
        val repository = mavenLocal.get().asFile
        val workspace = readLocalWorkspace(state)

        logger.lifecycle("Local Maven repository: $repository")
        logger.lifecycle("State directory:        $state")
        logger.lifecycle("")

        reportStale(workspace.stale)
        reportPublished(workspace, repository)
        reportSetup()
    }

    private fun reportStale(stale: List<LocalLibrary>) {
        if (stale.isEmpty()) return

        logger.warn("${stale.size} record(s) were written by a Kreate older than 5.7.0 and are not resolved:")
        stale.forEach { library ->
            val repository = escapedForMessage(library.repository.toString())
            logger.warn(
                "  ! ${columnsOf(library)} republish: cd $repository && ./gradlew ${LocalWorkflowTaskNames.PUBLISH}"
            )
        }
        logger.warn(
            "    A local build now carries the version suffix $LOCAL_VERSION_SUFFIX, which no remote repository " +
                "may serve. ./gradlew ${LocalWorkflowTaskNames.CLEAN} removes the old records."
        )
        logger.lifecycle("")
    }

    private fun reportPublished(workspace: LocalWorkspace, repository: File) {
        if (workspace.isEmpty) {
            logger.lifecycle("Nothing is published locally.")
            logger.lifecycle("")
            logger.lifecycle("Publish a library with:  cd <library> && ./gradlew ${LocalWorkflowTaskNames.PUBLISH}")
            logger.lifecycle("")
            return
        }

        logger.lifecycle("${workspace.libraries.size} librar${plural(workspace.libraries.size)} published locally:")
        workspace.libraries.forEach { library -> reportLibrary(library, repository) }

        val duplicates = workspace.duplicateCoordinates
        if (duplicates.isNotEmpty()) {
            logger.warn("")
            logger.warn(
                "These coordinates are claimed by more than one library, and the later record " +
                    "wins: ${duplicates.joinToString(transform = ::escapedForMessage)}."
            )
        }

        logger.lifecycle("")
        reportMode()
        logger.lifecycle("")
    }

    private fun reportSetup() {
        val checks = diagnoseSetup(setupFacts())
        logger.lifecycle("Setup of this build:")
        checks.forEach(::reportCheck)

        val gaps = checks.count { check -> !check.isSatisfied }
        if (gaps == 0) {
            logger.lifecycle("The build is set up for local development.")
            return
        }
        logger.warn("$gaps gap(s) in the setup. Each one names its fix.")
    }

    private fun reportCheck(check: SetupCheck) {
        val fix = check.fix
        if (fix == null) {
            logger.lifecycle("  ok   ${check.subject}")
            return
        }

        logger.warn("  GAP  ${check.subject}")
        fix.lines().forEach { line -> logger.warn("       $line") }
    }

    private fun setupFacts(): SetupFacts {
        val buildLogic = existingOrNull(buildLogicSettings) ?: existingOrNull(buildLogicGroovySettings)
        return SetupFacts(
            kreateVersion = kreateVersion.get(),
            route = repositoryRoute.orNull,
            rootSettingsName = rootSettingsName.get(),
            buildLogicSettingsName = buildLogic?.let { file -> "$BUILD_LOGIC_DIRECTORY/${file.name}" },
            buildLogicSettings = buildLogic?.readText(),
            trustProblems = trustProblemsOrNull(existingOrNull(verificationMetadata)),
            localSwitchedOff = localSwitchedOff.orNull
        )
    }

    private fun existingOrNull(property: RegularFileProperty): File? {
        val file = property.asFile.orNull
        return file?.takeIf { candidate -> candidate.isFile }
    }

    private fun trustProblemsOrNull(file: File?): List<TrustProblem>? {
        val readable = file ?: return null
        val context = TrustCheckContext(
            settingsPluginApplied = repositoryRoute.isPresent,
            localModeActive = true,
            davilsKeyFingerprint = signingKeyFingerprint.get(),
            committedVerificationMode = committedVerificationMode.orNull,
            continuousIntegration = false,
            effectiveVerificationMode = STRICT_MODE
        )
        return auditVerificationMetadata(readable.readBytes(), context)
    }

    private fun columnsOf(library: LocalLibrary): String {
        val name = escapedForMessage(library.library).padEnd(NAME_WIDTH)
        val version = escapedForMessage(library.version).padEnd(VERSION_WIDTH)
        return "$name $version"
    }

    private fun reportMode() {
        val reason = inactiveReason.orNull
        if (reason != null) {
            logger.lifecycle("Local mode is OFF for this build, because $reason.")
            return
        }
        logger.lifecycle("Local mode is ON. These versions are substituted in place of the released ones.")
    }

    private fun reportLibrary(library: LocalLibrary, repository: File) {
        val missing = missingArtifacts(repository, library)
        val marker = markerFor(missing)

        val location = escapedForMessage(library.repository.toString())
        val age = age(library.publishedAtInstant()).padEnd(AGE_WIDTH)
        val publisher = escapedForMessage(library.kreateVersion)
        logger.lifecycle("  $marker ${columnsOf(library)} $age $location")
        logger.lifecycle("      ${library.modules.size} module(s), published by Kreate $publisher")

        reportOlderThanDeclared(library)
        if (missing.isNotEmpty()) {
            logger.warn(
                "      ! ${missing.size} recorded coordinate(s) are not installed: " +
                    "${missing.joinToString(transform = ::escapedForMessage)}. Re-publish with " +
                    "cd $location && ./gradlew ${LocalWorkflowTaskNames.PUBLISH}"
            )
        }
    }

    private fun reportOlderThanDeclared(library: LocalLibrary) {
        val declared = declaredVersions.getOrElse(emptyMap())
        val versions = library.modules.mapNotNull { module -> declared[module.coordinate] }
        val newer = versions.filter { version -> isOlderThanDeclared(library.version, version) }
        val declaredVersion = newer.firstOrNull() ?: return

        logger.warn(
            "      ! OLDER than ${escapedForMessage(declaredVersion)}, which this build declares: local mode keeps " +
                "the release. Publish a checkout of that version or later with ./gradlew " +
                LocalWorkflowTaskNames.PUBLISH
        )
    }

    private fun markerFor(missing: List<String>): String {
        if (missing.isEmpty()) return COMPLETE_MARKER
        return INCOMPLETE_MARKER
    }

    private fun age(instant: Instant?): String {
        if (instant == null) return "unknown"

        val elapsed = Duration.between(instant, Instant.now())
        val isUnderAMinute = elapsed.isNegative || elapsed.toMinutes() < 1
        if (isUnderAMinute) return "just now"
        if (elapsed.toHours() < 1) return "${elapsed.toMinutes()} min ago"
        if (elapsed.toDays() < 1) return "${elapsed.toHours()} h ago"
        return "${elapsed.toDays()} d ago"
    }

    private fun plural(count: Int): String {
        if (count == 1) return "y is"
        return "ies are"
    }

    private companion object {
        private const val COMPLETE_MARKER: String = " "

        private const val INCOMPLETE_MARKER: String = "!"

        private const val NAME_WIDTH: Int = 16

        private const val VERSION_WIDTH: Int = 20

        private const val AGE_WIDTH: Int = 12

        private const val BUILD_LOGIC_DIRECTORY: String = "build-logic"

        private const val STRICT_MODE: String = "STRICT"
    }
}
