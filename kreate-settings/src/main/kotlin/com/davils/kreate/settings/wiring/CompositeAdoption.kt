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
package com.davils.kreate.settings.wiring

import com.davils.kreate.settings.local.LocalTrustRuleState
import com.davils.kreate.settings.local.SETTINGS_PLUGIN_ID
import com.davils.kreate.settings.local.VERIFICATION_METADATA_PATH
import com.davils.kreate.settings.local.escapedForMessage
import com.davils.kreate.settings.local.localTrustRuleStateOf
import org.gradle.api.GradleException
import org.gradle.api.initialization.Settings
import org.gradle.api.invocation.Gradle
import java.io.File
import java.util.Properties

private const val COMPOSITE_PROPERTY: String = "kreate.settings.builds"

private const val PLUGIN_KEY: String = "plugin:"

private const val REPOSITORIES_KEY: String = "repositories:"

private const val INCLUDES_KEY: String = "includes:"

private const val BUILD_SRC_KEY: String = "buildSrc:"

private const val GOVERNED_KEY: String = "governed"

private const val PATH_SEPARATOR: String = "\n"

private const val BUILD_SRC: String = "buildSrc"

private const val LIST_SEPARATOR: String = "\n    "

private val UNGOVERNED_STATES: Set<LocalTrustRuleState> =
    setOf(LocalTrustRuleState.NO_METADATA, LocalTrustRuleState.MISSING)

internal fun Settings.recordSettingsPlugin() {
    val record = gradle.compositeRecord() ?: return
    val directory = rootDir.canonicalPath
    record[PLUGIN_KEY + directory] = SETTINGS_PLUGIN_ID

    val buildSrc = File(settingsDir, BUILD_SRC)
    if (buildSrc.isDirectory) record[BUILD_SRC_KEY + directory] = buildSrc.canonicalPath

    val isRootBuild = gradle.parent == null
    if (isRootBuild && governsLocalBuilds()) record[GOVERNED_KEY] = directory
}

internal fun Settings.governsLocalBuilds(): Boolean {
    val metadata = File(settingsDir, VERIFICATION_METADATA_PATH)
    return localTrustRuleStateOf(metadata) !in UNGOVERNED_STATES
}

internal fun Settings.requirePluginRepositories() {
    val declaresRepositories = pluginManagement.repositories.isNotEmpty()
    val record = gradle.compositeRecord()
    record?.set(REPOSITORIES_KEY + rootDir.canonicalPath, declaresRepositories.toString())

    val isGoverned = governsLocalBuilds() || record?.containsKey(GOVERNED_KEY) == true
    if (declaresRepositories || !isGoverned) return
    throw missingRepositoriesFailure(listOf(settingsDir.path))
}

internal fun Settings.requirePluginInEveryBuild() {
    val directory = rootDir.canonicalPath
    val governsItself = governsLocalBuilds()
    gradle.projectsLoaded { recordIncludedBuilds(directory, governsItself) }

    val isRootBuild = gradle.parent == null
    if (!isRootBuild) return
    gradle.projectsEvaluated { requireWholeComposite() }
}

private fun Gradle.recordIncludedBuilds(directory: String, governsItself: Boolean) {
    val record = compositeRecord() ?: return
    val included = includedBuilds.map { build -> build.projectDir.canonicalPath }
    record[INCLUDES_KEY + directory] = included.joinToString(PATH_SEPARATOR)

    val isGoverned = governsItself || record.containsKey(GOVERNED_KEY)
    if (isGoverned) requireAdopted(record, listOf(directory))
}

private fun Gradle.requireWholeComposite() {
    val record = compositeRecord() ?: return
    if (!record.containsKey(GOVERNED_KEY)) return

    val builds = record.stringPropertyNames().filter { key -> key.startsWith(PLUGIN_KEY) }
    requireAdopted(record, builds.map { key -> key.removePrefix(PLUGIN_KEY) })
}

private fun requireAdopted(record: Properties, builds: List<String>) {
    val children = builds.flatMap { build -> childrenOf(record, build) }.distinct()
    val withoutPlugin = children.filterNot { child -> record.containsKey(PLUGIN_KEY + child) }
    if (withoutPlugin.isNotEmpty()) throw missingPluginFailure(withoutPlugin)

    val candidates = (builds + children).distinct()
    val withoutRepositories = candidates.filter { build -> record[REPOSITORIES_KEY + build] == false.toString() }
    if (withoutRepositories.isNotEmpty()) throw missingRepositoriesFailure(withoutRepositories)
}

private fun childrenOf(record: Properties, build: String): List<String> {
    val included = record.getProperty(INCLUDES_KEY + build).orEmpty()
    val includedBuilds = included.split(PATH_SEPARATOR).filter { path -> path.isNotEmpty() }
    return includedBuilds + listOfNotNull(record.getProperty(BUILD_SRC_KEY + build))
}

private fun Gradle.compositeRecord(): Properties? {
    val extras = rootBuild().extensions.extraProperties
    val record = synchronized(extras) {
        if (!extras.has(COMPOSITE_PROPERTY)) extras.set(COMPOSITE_PROPERTY, Properties())
        extras.get(COMPOSITE_PROPERTY)
    }
    return record as? Properties
}

private fun missingRepositoriesFailure(builds: List<String>): GradleException {
    val listed = builds.map(::escapedForMessage)
    return GradleException(
        """
            |These builds are governed by verification metadata that admits local builds, but their
            |settings scripts declare no plugin repositories:
            |
            |    ${listed.joinToString(LIST_SEPARATOR)}
            |
            |Gradle then resolves plugins from the Gradle Plugin Portal it adds implicitly, which Kreate
            |cannot stop from serving a version ending in -local-SNAPSHOT. Declare the repositories
            |explicitly, so that each of them excludes local versions:
            |
            |    pluginManagement {
            |        repositories {
            |            gradlePluginPortal()
            |        }
            |    }
        """.trimMargin()
    )
}

private fun missingPluginFailure(builds: List<String>): GradleException {
    val listed = builds.map(::escapedForMessage)
    return GradleException(
        """
            |This build admits local builds, but these builds of the composite do not apply the Kreate
            |settings plugin:
            |
            |    ${listed.joinToString(LIST_SEPARATOR)}
            |
            |Without it, their repositories can serve a version ending in -local-SNAPSHOT and nothing
            |refuses one in CI. Add to the settings script of each of them, creating it if it is missing:
            |
            |    plugins {
            |        id("$SETTINGS_PLUGIN_ID")
            |    }
        """.trimMargin()
    )
}

internal fun Gradle.rootBuild(): Gradle = generateSequence(this) { build -> build.parent }.last()
