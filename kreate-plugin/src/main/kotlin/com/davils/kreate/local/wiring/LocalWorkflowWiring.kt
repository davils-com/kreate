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

package com.davils.kreate.local.wiring

import com.davils.kreate.KREATE_VERSION
import com.davils.kreate.KreateExtension
import com.davils.kreate.local.LocalWorkflowTaskNames
import com.davils.kreate.local.LocalWorkspaceExtension
import com.davils.kreate.local.setup.SwitchOffSource
import com.davils.kreate.local.task.LocalClean
import com.davils.kreate.local.task.LocalPublish
import com.davils.kreate.local.task.LocalPublishAll
import com.davils.kreate.local.task.LocalStatus
import com.davils.kreate.local.task.LocalTrustCheck
import com.davils.kreate.local.workspace.WorkspaceLibrary
import com.davils.kreate.local.workspace.topologicalOrder
import com.davils.kreate.settings.local.LOCAL_MODE_ACTIVE_PROPERTY
import com.davils.kreate.settings.local.LOCAL_PROPERTY
import com.davils.kreate.settings.local.LOCAL_REPOSITORY_ROUTE_PROPERTY
import com.davils.kreate.settings.local.LOCAL_VARIABLE
import com.davils.kreate.settings.local.LOCAL_VERSION_SUFFIX
import com.davils.kreate.settings.local.LocalMode
import com.davils.kreate.settings.local.LocalModeInputs
import com.davils.kreate.settings.local.SNAPSHOT_SUFFIX
import com.davils.kreate.settings.local.VERIFICATION_METADATA_PATH
import com.davils.kreate.settings.local.ciVariablesWith
import com.davils.kreate.settings.local.gatherLocalModeInputs
import com.davils.kreate.settings.local.isContinuousIntegrationValue
import com.davils.kreate.settings.local.mavenLocalOf
import com.davils.kreate.settings.local.resolveLocalMode
import com.davils.kreate.settings.local.stateDirectoryOf
import org.gradle.api.GradleException
import org.gradle.api.Project
import org.gradle.api.artifacts.MinimalExternalModuleDependency
import org.gradle.api.artifacts.VersionCatalog
import org.gradle.api.artifacts.VersionCatalogsExtension
import org.gradle.api.invocation.Gradle
import org.gradle.api.provider.Provider
import org.gradle.api.publish.PublishingExtension
import org.gradle.api.publish.maven.MavenPublication
import org.gradle.kotlin.dsl.register
import org.gradle.kotlin.dsl.withType
import org.gradle.language.base.plugins.LifecycleBasePlugin
import java.io.File
import java.io.StringReader
import java.util.Properties

private const val PUBLISH_TO_MAVEN_LOCAL_TASK: String = "publishToMavenLocal"

private const val CLEAN_ALL_PROPERTY: String = "kreate.local.clean.all"

private const val ENABLED_VALUE: String = "true"

private const val DISABLED_VALUE: String = "false"

private const val BUILD_LOGIC_SETTINGS: String = "build-logic/settings.gradle.kts"

private const val BUILD_LOGIC_GROOVY_SETTINGS: String = "build-logic/settings.gradle"

private const val ROOT_SETTINGS: String = "settings.gradle.kts"

private const val ROOT_GROOVY_SETTINGS: String = "settings.gradle"

private const val PROJECT_PROPERTIES: String = "gradle.properties"

private const val TRUST_CHECK_RESULT: String = "kreate/local/trust-check.txt"

private const val VERIFICATION_MODE_PROPERTY: String = "org.gradle.dependency.verification"

internal fun Project.initializeLocalWorkflow(extension: KreateExtension) {
    val local = extension.local
    val ciVariables = ciVariablesWith(local.ciEnvironmentVariables.get())
    val inCi = ciVariables.any { variable -> isEnvironmentVariableSet(variable) }

    registerLocalTrustCheck(extension, inCi)
    if (!local.enabled.get()) return

    val state = stateDirectoryOf(providers, gradle.gradleUserHomeDir)
    val repository = mavenLocalOf(providers)

    registerLocalPublish(state, repository, inCi)
    registerLocalStatus(extension, state, repository)
    registerLocalClean(state, repository, inCi)
    registerLocalPublishAll(extension)
}

private fun Project.registerLocalTrustCheck(extension: KreateExtension, inCi: Boolean) {
    val metadata = layout.settingsDirectory.file(VERIFICATION_METADATA_PATH)
    val committedMode = committedVerificationModeOf()
    val extras = extensions.extraProperties
    val settingsApplied = extras.has(LOCAL_REPOSITORY_ROUTE_PROPERTY)
    val active = extras.has(LOCAL_MODE_ACTIVE_PROPERTY) && extras.get(LOCAL_MODE_ACTIVE_PROPERTY) == ENABLED_VALUE
    val startParameter = gradle.rootBuild().startParameter

    val trustCheck = tasks.register<LocalTrustCheck>(LocalWorkflowTaskNames.TRUST_CHECK) {
        verificationMetadata.from(metadata)
        settingsPluginApplied.set(settingsApplied)
        localModeActive.set(active)
        signingKeyFingerprint.set(extension.local.signingKeyFingerprint)
        committedVerificationMode.set(committedMode)
        continuousIntegration.set(inCi)
        effectiveVerificationMode.set(startParameter.dependencyVerificationMode.name)
        result.set(layout.buildDirectory.file(TRUST_CHECK_RESULT))
    }
    tasks.matching { task -> task.name == LifecycleBasePlugin.CHECK_TASK_NAME }.configureEach {
        dependsOn(trustCheck)
    }
}

private fun Project.rootSettingsName(): String {
    val settingsDirectory = layout.settingsDirectory.asFile
    val hasKotlinSettings = File(settingsDirectory, ROOT_SETTINGS).isFile
    val isGroovy = !hasKotlinSettings && File(settingsDirectory, ROOT_GROOVY_SETTINGS).isFile
    if (isGroovy) return ROOT_GROOVY_SETTINGS
    return ROOT_SETTINGS
}

private fun Project.committedVerificationModeOf(): Provider<String> {
    val properties = providers.fileContents(layout.settingsDirectory.file(PROJECT_PROPERTIES))
    return properties.asText.map { text -> verificationModeOf(text) }
}

private fun verificationModeOf(properties: String): String? {
    val committed = Properties().apply { load(StringReader(properties)) }
    return committed.getProperty(VERIFICATION_MODE_PROPERTY)
}

private fun Gradle.rootBuild(): Gradle = generateSequence(this) { build -> build.parent }.last()

private fun Project.isEnvironmentVariableSet(variable: String): Boolean {
    val value = providers.environmentVariable(variable).orNull
    return isContinuousIntegrationValue(value)
}

private fun Project.registerLocalPublishAll(extension: KreateExtension) {
    val workspace = extension.local.workspace
    if (workspace.libraries.isEmpty()) return

    val declared = declaredWorkspaceLibraries(workspace)
    val validatedAtConfiguration = topologicalOrder(declared)

    tasks.register<LocalPublishAll>(LocalWorkflowTaskNames.PUBLISH_ALL) {
        libraries.set(validatedAtConfiguration)
    }
}

private fun Project.declaredWorkspaceLibraries(workspace: LocalWorkspaceExtension): List<WorkspaceLibrary> {
    val root = workspace.root.orNull?.asFile ?: layout.projectDirectory.asFile.parentFile

    return workspace.libraries.map { library ->
        WorkspaceLibrary(
            name = library.name,
            path = File(root, library.path.get()).absolutePath,
            dependencies = library.dependencies.get(),
            tasks = library.tasks.get()
        )
    }
}

private fun Project.registerLocalPublish(
    state: File,
    repository: File,
    inCi: Boolean
) {
    val publishTasksOnceAllProjectsAreEvaluated = provider {
        allprojects.mapNotNull { candidate -> candidate.tasks.findByName(PUBLISH_TO_MAVEN_LOCAL_TASK) }
    }
    val coordinatesOnceAllProjectsAreEvaluated = provider { coordinatesOfAllProjects() }
    val resolvedVersion = provider { version.toString() }

    val projectName = name
    val projectDirectory = layout.projectDirectory

    tasks.register<LocalPublish>(LocalWorkflowTaskNames.PUBLISH) {
        dependsOn(publishTasksOnceAllProjectsAreEvaluated)

        library.set(projectName)
        publishedVersion.set(resolvedVersion)
        coordinates.set(coordinatesOnceAllProjectsAreEvaluated)
        kreateVersion.set(KREATE_VERSION)
        continuousIntegration.set(inCi)
        stateDirectory.set(state)
        mavenLocal.set(repository)
        repositoryDirectory.set(projectDirectory)
    }
}

private fun releasedKreateVersion(): String {
    val withoutLocalSuffix = KREATE_VERSION.removeSuffix(LOCAL_VERSION_SUFFIX)
    return withoutLocalSuffix.removeSuffix(SNAPSHOT_SUFFIX)
}

private fun Project.coordinatesOfAllProjects(): List<String> {
    val coordinates = allprojects.flatMap { candidate -> candidate.mavenCoordinates() }
    return coordinates.distinct().sorted()
}

private fun Project.registerLocalStatus(
    extension: KreateExtension,
    state: File,
    repository: File
) {
    val reasonResolvedEvenWhenActivationFails = provider { inactiveReasonOf(extension) }
    val route = provider { repositoryRouteOrNull() }
    val switchedOff = localSwitchOffSource()
    val settingsDirectory = layout.settingsDirectory
    val committedMode = committedVerificationModeOf()
    val settingsName = rootSettingsName()
    val declared = provider { declaredCatalogVersions() }

    tasks.register<LocalStatus>(LocalWorkflowTaskNames.STATUS) {
        stateDirectory.set(state)
        mavenLocal.set(repository)
        inactiveReason.set(reasonResolvedEvenWhenActivationFails)
        kreateVersion.set(releasedKreateVersion())
        repositoryRoute.set(route)
        rootSettingsName.set(settingsName)
        buildLogicSettings.set(settingsDirectory.file(BUILD_LOGIC_SETTINGS))
        buildLogicGroovySettings.set(settingsDirectory.file(BUILD_LOGIC_GROOVY_SETTINGS))
        signingKeyFingerprint.set(extension.local.signingKeyFingerprint)
        committedVerificationMode.set(committedMode)
        verificationMetadata.set(settingsDirectory.file(VERIFICATION_METADATA_PATH))
        localSwitchedOff.set(switchedOff)
        declaredVersions.set(declared)
    }
}

private fun Project.declaredCatalogVersions(): Map<String, String> {
    val catalogs = extensions.findByType(VersionCatalogsExtension::class.java) ?: return emptyMap()
    val libraries = catalogs.flatMap { catalog -> librariesOf(catalog) }
    val declared = libraries.associate { library -> library.module.toString() to requiredVersionOf(library) }
    return declared.filterValues { version -> version.isNotEmpty() }
}

private fun librariesOf(catalog: VersionCatalog): List<MinimalExternalModuleDependency> {
    val found = catalog.libraryAliases.map { alias -> catalog.findLibrary(alias) }
    return found.mapNotNull { library -> library.orElse(null)?.orNull }
}

private fun requiredVersionOf(library: MinimalExternalModuleDependency): String =
    library.versionConstraint.requiredVersion

private fun Project.repositoryRouteOrNull(): String? {
    val extras = extensions.extraProperties
    if (!extras.has(LOCAL_REPOSITORY_ROUTE_PROPERTY)) return null
    return extras.get(LOCAL_REPOSITORY_ROUTE_PROPERTY)?.toString()
}

private fun Project.localSwitchOffSource(): SwitchOffSource? {
    val requested = providers.gradleProperty(LOCAL_PROPERTY).orElse(providers.environmentVariable(LOCAL_VARIABLE))
    val value = requested.orNull ?: return null
    val isSwitchedOff = value.trim().equals(DISABLED_VALUE, ignoreCase = true)
    if (!isSwitchedOff) return null

    val propertiesFile = layout.settingsDirectory.file(PROJECT_PROPERTIES)
    val committed = providers.fileContents(propertiesFile).asText.getOrElse("")
    return switchOffSourceOf(committed)
}

private fun switchOffSourceOf(properties: String): SwitchOffSource {
    val committed = Properties().apply { load(StringReader(properties)) }
    val committedValue = committed.getProperty(LOCAL_PROPERTY)?.trim()
    val isCommitted = committedValue.equals(DISABLED_VALUE, ignoreCase = true)
    if (isCommitted) return SwitchOffSource.PROJECT_PROPERTIES
    return SwitchOffSource.ELSEWHERE
}

private fun Project.inactiveReasonOf(extension: KreateExtension): String? {
    val mode = try {
        resolveLocalMode(localModeInputsOf(extension))
    } catch (failure: GradleException) {
        logger.info("Local mode cannot be activated for this build.", failure)
        return firstParagraphOf(failure.message.orEmpty())
    }

    return (mode as? LocalMode.Inactive)?.reason
}

private fun Project.localModeInputsOf(extension: KreateExtension): LocalModeInputs {
    val ciVariables = extension.local.ciEnvironmentVariables.get()
    return gatherLocalModeInputs(providers, gradle.gradleUserHomeDir, ciVariables)
}

private fun Project.registerLocalClean(
    state: File,
    repository: File,
    inCi: Boolean
) {
    val requestedSweep = providers.gradleProperty(CLEAN_ALL_PROPERTY)
    val sweep = requestedSweep.map { value -> value.equals(ENABLED_VALUE, ignoreCase = true) }.orElse(false)

    tasks.register<LocalClean>(LocalWorkflowTaskNames.CLEAN) {
        stateDirectory.set(state)
        mavenLocal.set(repository)
        continuousIntegration.set(inCi)
        sweepAll.set(sweep)
    }
}

private fun Project.mavenCoordinates(): List<String> {
    val publishing = extensions.findByType(PublishingExtension::class.java) ?: return emptyList()
    val publications = publishing.publications.withType<MavenPublication>()
    return publications.map { publication -> "${publication.groupId}:${publication.artifactId}" }
}
