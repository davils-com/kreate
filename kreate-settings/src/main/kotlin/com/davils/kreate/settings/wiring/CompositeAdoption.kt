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
import org.gradle.api.Action
import org.gradle.api.GradleException
import org.gradle.api.initialization.Settings
import org.gradle.api.invocation.Gradle
import java.io.File

private val UNGOVERNED_STATES: Set<LocalTrustRuleState> =
    setOf(LocalTrustRuleState.NO_METADATA, LocalTrustRuleState.MISSING)

internal fun Settings.governsLocalBuilds(): Boolean {
    val metadata = File(settingsDir, VERIFICATION_METADATA_PATH)
    return localTrustRuleStateOf(metadata) !in UNGOVERNED_STATES
}

internal fun Settings.requirePluginRepositories() {
    val declaresRepositories = pluginManagement.repositories.isNotEmpty()
    if (declaresRepositories || !governsLocalBuilds()) return
    throw missingRepositoriesFailure(settingsDir)
}

internal fun Settings.governComposite(watchOf: (Gradle) -> BuildTreeWatch? = BuildTreeWatch::forBuild) {
    val isRootBuild = gradle.parent == null
    if (!isRootBuild || !governsLocalBuilds()) return

    val watch = watchOf(gradle) ?: throw unwatchableCompositeFailure(settingsDir)
    watch.eachBuild(Action<Settings> { requireAdopted() })
}

internal fun Settings.requireAdopted() {
    if (!pluginManager.hasPlugin(SETTINGS_PLUGIN_ID)) throw missingPluginFailure(settingsDir)
    if (pluginManagement.repositories.isEmpty()) throw missingRepositoriesFailure(settingsDir)
}

private fun missingRepositoriesFailure(build: File): GradleException = GradleException(
    """
        |${escapedForMessage(build.path)} belongs to a build whose verification metadata admits local
        |builds, but its settings script declares no plugin repositories.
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

private fun missingPluginFailure(build: File): GradleException = GradleException(
    """
        |This build admits local builds, but the build in ${escapedForMessage(build.path)}, which
        |belongs to its composite, does not apply the Kreate settings plugin.
        |
        |Without it, its repositories can serve a version ending in -local-SNAPSHOT and nothing
        |refuses one in CI. Add to its settings script, creating it if it is missing:
        |
        |    plugins {
        |        id("$SETTINGS_PLUGIN_ID")
        |    }
    """.trimMargin()
)

private fun unwatchableCompositeFailure(build: File): GradleException = GradleException(
    """
        |${escapedForMessage(build.path)} admits local builds, but Kreate cannot reach the build
        |registry of this Gradle version, so it cannot refuse an included build, a plugin build or a
        |buildSrc that lacks the Kreate settings plugin before it is configured.
        |
        |Use a Gradle version this Kreate release supports, or remove the trust rule for local builds
        |from gradle/verification-metadata.xml.
    """.trimMargin()
)

internal fun Gradle.rootBuild(): Gradle = generateSequence(this) { build -> build.parent }.last()
