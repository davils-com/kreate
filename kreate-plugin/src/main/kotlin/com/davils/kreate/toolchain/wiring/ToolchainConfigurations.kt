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
package com.davils.kreate.toolchain.wiring

import com.davils.kreate.settings.NativeToolchainNames
import com.davils.kreate.toolchain.konan.KonanDistribution
import com.davils.kreate.toolchain.konan.KonanHost
import com.davils.kreate.toolchain.konan.KonanProperties
import com.davils.kreate.toolchain.konan.NativeTargetName
import com.davils.kreate.toolchain.konan.ToolchainArchive
import org.gradle.api.Project
import org.gradle.api.artifacts.Dependency
import org.gradle.api.provider.Provider
import org.jetbrains.kotlin.gradle.dsl.KotlinMultiplatformExtension
import org.jetbrains.kotlin.gradle.plugin.mpp.KotlinNativeTarget

private const val DISTRIBUTION_PREFIX: String = "kreateNativeDistribution"

private const val TOOLCHAIN_PREFIX: String = "kreateNativeToolchain"

private const val DECLARATIONS_SUFFIX: String = "Declarations"

private const val DISTRIBUTION_MODULE: String = "org.jetbrains.kotlin:kotlin-native-prebuilt"

internal fun distributionConfigurationName(host: KonanHost): String = DISTRIBUTION_PREFIX + host.configurationSuffix

internal fun toolchainConfigurationName(host: KonanHost): String = TOOLCHAIN_PREFIX + host.configurationSuffix

internal fun Project.nativeToolchainConfigurations(): Set<String> {
    if (nativeTargetNames().isEmpty()) return emptySet()
    return KonanHost.entries.flatMapTo(mutableSetOf()) { host ->
        listOf(distributionConfigurationName(host), toolchainConfigurationName(host))
    }
}

internal fun Project.nativeTargetNames(): Set<NativeTargetName> {
    val multiplatform = extensions.findByType(KotlinMultiplatformExtension::class.java) ?: return emptySet()
    val targets = multiplatform.targets.withType(KotlinNativeTarget::class.java)
    return targets.mapTo(mutableSetOf()) { target -> NativeTargetName(target.konanTarget.name) }
}

internal fun toolchainNotation(archive: ToolchainArchive, host: KonanHost, kotlinVersion: String): String {
    val coordinates = "${NativeToolchainNames.GROUP}:${archive.name}:$kotlinVersion"
    val directory = archive.directory.takeIf(String::isNotEmpty)
    val classifier = directory?.let { path -> ":$path" }.orEmpty()
    return "$coordinates$classifier@${host.archiveExtension}"
}

internal fun Project.registerToolchainSources(toolchain: ToolchainRequest) {
    KonanHost.entries.forEach { host -> registerDistribution(host, toolchain.kotlinVersion) }

    val distribution = configurations.named(distributionConfigurationName(toolchain.readingHost))
    val konan = lazy {
        val archive = distribution.get().singleFile
        KonanDistribution.propertiesOf(archive.toPath())
    }
    val properties = provider { konan.value }
    KonanHost.entries.forEach { host -> registerToolchain(host, toolchain, properties) }
}

private fun Project.registerDistribution(host: KonanHost, kotlinVersion: String) {
    val notation = "$DISTRIBUTION_MODULE:$kotlinVersion:${host.distributionClassifier}@${host.archiveExtension}"
    val distribution = dependencies.create(notation)
    val name = distributionConfigurationName(host)
    val declarations = configurations.dependencyScope(name + DECLARATIONS_SUFFIX) { dependencies.add(distribution) }
    configurations.resolvable(name) {
        isTransitive = false
        extendsFrom(declarations.get())
    }
}

private fun Project.registerToolchain(
    host: KonanHost,
    toolchain: ToolchainRequest,
    properties: Provider<KonanProperties>
) {
    val handler = dependencies
    val archives = properties.map { konan ->
        val toolchainArchives = konan.toolchainOf(host, toolchain.targets)
        toolchainArchives.map { archive -> handler.create(toolchainNotation(archive, host, toolchain.kotlinVersion)) }
    }
    val name = toolchainConfigurationName(host)
    val declarations = configurations.dependencyScope(name + DECLARATIONS_SUFFIX) {
        if (!toolchain.repositoryMissing) dependencies.addAllLater(archives.map<List<Dependency>> { it })
    }
    configurations.resolvable(name) {
        isTransitive = false
        extendsFrom(declarations.get())
    }
}
