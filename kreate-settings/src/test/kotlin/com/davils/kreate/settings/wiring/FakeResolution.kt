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

import com.davils.kreate.settings.FakeSettings
import com.davils.kreate.settings.local.providerOf
import io.mockk.every
import io.mockk.mockk
import org.gradle.api.artifacts.ArtifactCollection
import org.gradle.api.artifacts.ArtifactView
import org.gradle.api.artifacts.Configuration
import org.gradle.api.artifacts.DependencySet
import org.gradle.api.artifacts.ModuleVersionIdentifier
import org.gradle.api.artifacts.ResolvableDependencies
import org.gradle.api.artifacts.component.BuildIdentifier
import org.gradle.api.artifacts.component.ComponentArtifactIdentifier
import org.gradle.api.artifacts.component.ComponentIdentifier
import org.gradle.api.artifacts.component.ModuleComponentIdentifier
import org.gradle.api.artifacts.component.ProjectComponentIdentifier
import org.gradle.api.artifacts.result.DependencyResult
import org.gradle.api.artifacts.result.ResolutionResult
import org.gradle.api.artifacts.result.ResolvedArtifactResult
import org.gradle.api.artifacts.result.ResolvedComponentResult
import org.gradle.api.artifacts.result.UnresolvedDependencyResult
import java.io.File

internal fun moduleOf(group: String, name: String, version: String): ModuleComponentIdentifier {
    val identifier = mockk<ModuleComponentIdentifier>()
    every { identifier.group } returns group
    every { identifier.module } returns name
    every { identifier.version } returns version
    every { identifier.displayName } returns "$group:$name:$version"
    return identifier
}

internal fun resolvedDependencies(
    components: List<ComponentIdentifier>,
    artifacts: Map<ComponentIdentifier, List<File>> = emptyMap(),
    failed: Boolean = false
): ResolvableDependencies {
    val build = mockk<BuildIdentifier>()
    every { build.buildPath } returns ":"
    val rootIdentifier = mockk<ProjectComponentIdentifier>()
    every { rootIdentifier.build } returns build
    val root = componentOf(rootIdentifier)
    val result = mockk<ResolutionResult>()
    every { result.rootComponent } returns providerOf(root)
    every { result.allComponents } returns components.map(::componentOf).toSet() + root
    val unresolved: DependencyResult = mockk<UnresolvedDependencyResult>()
    val requested = unresolved.takeIf { failed } ?: mockk<DependencyResult>()
    every { result.allDependencies } returns setOf(requested)

    val resolved = artifacts.flatMap { (identifier, files) -> files.map { file -> artifactOf(identifier, file) } }
    val collection = mockk<ArtifactCollection>()
    every { collection.artifacts } returns resolved.toSet()
    val view = mockk<ArtifactView>()
    every { view.artifacts } returns collection

    val dependencies = mockk<ResolvableDependencies>()
    every { dependencies.resolutionResult } returns result
    every { dependencies.path } returns ":classpath"
    every { dependencies.artifactView(any()) } returns view
    every { dependencies.artifacts } returns collection
    return dependencies
}

internal fun FakeSettings.resolvesClasspath(
    dependencies: ResolvableDependencies,
    isDeclared: Boolean = true
) {
    val declared = mockk<DependencySet>()
    every { declared.isEmpty() } returns !isDeclared
    val classpath = mockk<Configuration>()
    every { classpath.dependencies } returns declared
    every { classpath.incoming } returns dependencies
    every { buildscriptConfigurations.findByName("classpath") } returns classpath
}

private fun componentOf(identifier: ComponentIdentifier): ResolvedComponentResult {
    val component = mockk<ResolvedComponentResult>()
    every { component.id } returns identifier
    val moduleVersion = (identifier as? ModuleComponentIdentifier)?.let { module ->
        val version = mockk<ModuleVersionIdentifier>()
        every { version.version } returns module.version
        every { version.toString() } returns module.displayName
        version
    }
    every { component.moduleVersion } returns moduleVersion
    return component
}

private fun artifactOf(identifier: ComponentIdentifier, file: File): ResolvedArtifactResult {
    val artifactIdentifier = mockk<ComponentArtifactIdentifier>()
    every { artifactIdentifier.componentIdentifier } returns identifier
    val artifact = mockk<ResolvedArtifactResult>()
    every { artifact.id } returns artifactIdentifier
    every { artifact.file } returns file
    return artifact
}
