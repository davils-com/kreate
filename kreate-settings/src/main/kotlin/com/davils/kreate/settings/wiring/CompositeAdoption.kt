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

import com.davils.kreate.settings.KreateSettingsPlugin
import com.davils.kreate.settings.local.LocalTrustRuleState
import com.davils.kreate.settings.local.SETTINGS_PLUGIN_ID
import com.davils.kreate.settings.local.VERIFICATION_METADATA_PATH
import com.davils.kreate.settings.local.escapedForMessage
import com.davils.kreate.settings.local.isLocalVersion
import com.davils.kreate.settings.local.localTrustRuleStateOf
import org.gradle.api.GradleException
import org.gradle.api.initialization.Settings
import org.gradle.api.internal.GradleInternal
import org.gradle.api.invocation.Gradle
import org.gradle.internal.build.RootBuildState
import java.io.File
import java.io.IOException
import java.net.URISyntaxException
import java.nio.file.Files

private const val LIST_SEPARATOR: String = "\n    "

private const val VERSION_SEPARATOR: Char = '.'

private val PROTECTING_VERSION: List<Int> = listOf(5, 7, 0)

private val LEADING_DIGITS: Regex = Regex("^[0-9]+")

private val LOCAL_SEGMENT: Regex = Regex(".*-local-(SNAPSHOT|[0-9]{8}[.][0-9]{6}-[0-9]+).*")

private const val PATH_SEPARATOR: Char = '/'

private const val NO_MISMATCH: Long = -1L

private val UNGOVERNED_STATES: Set<LocalTrustRuleState> =
    setOf(LocalTrustRuleState.NO_METADATA, LocalTrustRuleState.MISSING)

internal fun governsLocalBuilds(directory: File): Boolean {
    val metadata = File(directory, VERIFICATION_METADATA_PATH)
    return localTrustRuleStateOf(metadata) !in UNGOVERNED_STATES
}

internal fun Settings.governsLocalBuilds(): Boolean = governsLocalBuilds(settingsDir)

internal fun Settings.requirePluginRepositories() {
    val declaresRepositories = pluginManagement.repositories.isNotEmpty()
    if (declaresRepositories || !governsLocalBuilds()) return
    throw missingRepositoriesFailure(settingsDir)
}

internal fun Settings.governComposite(
    rules: CompositeRules,
    watchOf: (Gradle) -> BuildTreeWatch? = BuildTreeWatch::forBuild
) {
    val isRoot = gradle.isBuildTreeRoot()
    val watch = watchOf(gradle)
    val rootDirectory = settingsDir.takeIf { isRoot } ?: watch?.rootDirectory ?: return
    if (!governsLocalBuilds(rootDirectory)) return

    val active = watch ?: throw unwatchableCompositeFailure(rootDirectory)
    active.start(rules)
}

internal fun Gradle.isBuildTreeRoot(): Boolean {
    val owner = (this as? GradleInternal)?.owner ?: return parent == null
    return owner is RootBuildState
}

internal fun Settings.appliesProtectingPlugin(): Boolean {
    val plugin = plugins.findPlugin(SETTINGS_PLUGIN_ID) ?: return false
    return isProtectingPluginClass(plugin.javaClass) { localJarsOf(this) }
}

internal fun isProtectingPluginClass(type: Class<*>, localJars: () -> List<File>): Boolean {
    if (type == KreateSettingsPlugin::class.java) return true
    if (type.name != KreateSettingsPlugin::class.java.name) return false

    val version = type.`package`?.implementationVersion ?: return false
    if (!isProtectingVersion(version)) return false

    val location = codeSourceOf(type) ?: return false
    val segments = location.invariantSeparatorsPath.split(PATH_SEPARATOR)
    val isLocal = isLocalVersion(version) || segments.any { segment -> LOCAL_SEGMENT.matches(segment) }
    val isTraced = !isLocal || localJars().any { jar -> hasSameContent(jar, location) }
    if (!isTraced) throw untraceableLocalCopyFailure(location.name)
    return true
}

private fun localJarsOf(settings: Settings): List<File> {
    val classpath = settings.buildscript.configurations.findByName(SETTINGS_CLASSPATH) ?: return emptyList()
    val artifacts = classpath.incoming.artifacts.artifacts
    val local = artifacts.filter { artifact -> isGuardedLocal(artifact.id.componentIdentifier) }
    return local.map { artifact -> artifact.file }
}

private fun hasSameContent(jar: File, location: File): Boolean = try {
    jar.isFile && location.isFile && Files.mismatch(jar.toPath(), location.toPath()) == NO_MISMATCH
} catch (ignored: IOException) {
    false
}

private fun codeSourceOf(type: Class<*>): File? {
    val location = type.protectionDomain?.codeSource?.location ?: return null
    return try {
        File(location.toURI())
    } catch (ignored: URISyntaxException) {
        null
    } catch (ignored: IllegalArgumentException) {
        null
    }
}

internal fun canonicalOf(file: File): File = try {
    file.canonicalFile
} catch (ignored: IOException) {
    file.absoluteFile
}

internal fun isProtectingVersion(version: String): Boolean {
    val parts = version.split(VERSION_SEPARATOR).take(PROTECTING_VERSION.size)
    val numbers = parts.map { part -> LEADING_DIGITS.find(part)?.value?.toIntOrNull() ?: 0 }
    val padded = numbers + List(PROTECTING_VERSION.size - numbers.size) { 0 }
    val difference = padded.zip(PROTECTING_VERSION).firstOrNull { (found, needed) -> found != needed }
    return difference == null || difference.first > difference.second
}

internal fun missingRepositoriesFailure(build: File): GradleException = GradleException(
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

internal fun unprotectedBuildFailure(build: File): GradleException = GradleException(
    """
        |This build admits local builds, but the build in ${escapedForMessage(build.path)}, which it
        |names in pluginManagement { includeBuild() }, was configured before Kreate could protect it
        |and does not apply the Kreate settings plugin 5.7.0 or later itself.
        |
        |Gradle configures such a build while it resolves the settings plugins of the root, so its
        |repositories could have served a version ending in -local-SNAPSHOT. Add to its settings
        |script, creating it if it is missing:
        |
        |    plugins {
        |        id("$SETTINGS_PLUGIN_ID")
        |    }
    """.trimMargin()
)

internal fun untraceableLocalCopyFailure(jar: String): GradleException = GradleException(
    """
        |A build of this composite applies a local build of the Kreate settings plugin,
        |${escapedForMessage(jar)}, that Kreate cannot trace to the settings classpath of that build.
        |
        |Kreate checks where a local build of Kreate came from through the artifacts Gradle resolved
        |for the settings script that applies it: the jar the class was loaded from has to match one
        |of them byte for byte. A copy that arrived another way, through an init script for example,
        |has nothing that vouches for it. Apply the local build through the
        |plugins block of the settings script, from the local repository, or apply a release.
    """.trimMargin()
)

internal fun unprotectedRootFailure(root: File): GradleException = GradleException(
    """
        |${escapedForMessage(root.path)} carries the trust rule for local builds in
        |$VERIFICATION_METADATA_PATH, but its settings script does not apply the Kreate settings
        |plugin 5.7.0 or later. Another build of the composite applies it, and that cannot protect the
        |projects of the root build. Add to the settings script of the root build:
        |
        |    plugins {
        |        id("$SETTINGS_PLUGIN_ID")
        |    }
    """.trimMargin()
)

internal fun unwatchedBuildsFailure(builds: List<File>): GradleException {
    val listed = builds.map { build -> escapedForMessage(build.path) }
    return GradleException(
        """
            |This build admits local builds, but Kreate was not told by Gradle that these builds were
            |added to it, so it could not protect them before they were configured:
            |
            |    ${listed.joinToString(LIST_SEPARATOR)}
            |
            |This Gradle version no longer reports added builds the way this Kreate release expects.
            |Use a Gradle version it supports, or remove the trust rule for local builds from
            |gradle/verification-metadata.xml.
        """.trimMargin()
    )
}

private fun unwatchableCompositeFailure(build: File): GradleException = GradleException(
    """
        |${escapedForMessage(build.path)} admits local builds, but Kreate cannot reach the build
        |registry of this Gradle version, so it cannot protect the other builds of the composite
        |before Gradle configures them.
        |
        |Use a Gradle version this Kreate release supports, or remove the trust rule for local builds
        |from gradle/verification-metadata.xml.
    """.trimMargin()
)

internal fun Gradle.rootBuild(): Gradle = generateSequence(this) { build -> build.parent }.last()
