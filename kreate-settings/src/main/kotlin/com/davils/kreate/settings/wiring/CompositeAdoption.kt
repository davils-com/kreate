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

private const val ADOPTING_BUILDS_PROPERTY: String = "kreate.settings.builds"

private const val BUILD_SRC: String = "buildSrc"

private const val LIST_SEPARATOR: String = "\n    "

internal fun Settings.recordSettingsPlugin() {
    val extras = gradle.rootBuild().extensions.extraProperties
    val builds = synchronized(extras) {
        if (!extras.has(ADOPTING_BUILDS_PROPERTY)) extras.set(ADOPTING_BUILDS_PROPERTY, Properties())
        extras.get(ADOPTING_BUILDS_PROPERTY)
    }
    val record = builds as? Properties ?: return
    record[rootDir.canonicalPath] = SETTINGS_PLUGIN_ID
}

internal fun Settings.admitsLocalBuilds(): Boolean {
    val metadata = File(settingsDir, VERIFICATION_METADATA_PATH)
    return localTrustRuleStateOf(metadata) == LocalTrustRuleState.PRESENT
}

internal fun Settings.requirePluginRepositories() {
    val declaresRepositories = pluginManagement.repositories.isNotEmpty()
    if (declaresRepositories || !admitsLocalBuilds()) return

    throw GradleException(
        """
            |$settingsDir admits local builds, but its settings script declares no plugin repositories.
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

internal fun Settings.requirePluginInEveryBuild() {
    val isRootBuild = gradle.parent == null
    if (!isRootBuild || !admitsLocalBuilds()) return

    val buildSrc = File(settingsDir, BUILD_SRC)
    val buildSrcDirectories = listOfNotNull(buildSrc.takeIf { directory -> directory.isDirectory })
    gradle.projectsEvaluated {
        val included = includedBuilds.map { build -> build.projectDir }
        val missing = (included + buildSrcDirectories).filterNot { directory -> appliesSettingsPlugin(directory) }
        if (missing.isNotEmpty()) throw missingPluginFailure(missing)
    }
}

private fun Gradle.appliesSettingsPlugin(directory: File): Boolean {
    val extras = rootBuild().extensions.extraProperties
    val builds = extras.properties[ADOPTING_BUILDS_PROPERTY] as? Properties ?: return false
    return builds.containsKey(directory.canonicalPath)
}

private fun missingPluginFailure(builds: List<File>): GradleException {
    val listed = builds.map { build -> escapedForMessage(build.path) }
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
