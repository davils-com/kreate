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

import com.davils.kreate.settings.KreateSettingsExtension
import com.davils.kreate.settings.local.LocalMode
import com.davils.kreate.settings.local.LocalModeInputs
import com.davils.kreate.settings.local.LocalRepositoryRoute
import com.davils.kreate.settings.local.gatherLocalModeInputs
import com.davils.kreate.settings.local.mavenLocalOf
import com.davils.kreate.settings.local.resolveLocalMode
import org.gradle.api.artifacts.dsl.RepositoryHandler
import org.gradle.api.artifacts.repositories.MavenArtifactRepository
import org.gradle.api.initialization.Settings
import org.gradle.api.initialization.resolve.RepositoriesMode
import java.io.File
import java.util.IdentityHashMap

private const val SWITCHED_OFF_REASON: String = "it was switched off with kreateSettings { enabled = false }"

internal class LocalModeState(
    private val settings: Settings,
    private val extension: KreateSettingsExtension
) {
    private val declarations: MutableMap<RepositoryHandler, MavenArtifactRepository?> = IdentityHashMap()

    var isDeclaringLocalRepository: Boolean = false
        private set

    val inputs: LocalModeInputs by lazy {
        val ciVariables = extension.ciEnvironmentVariables.get()
        gatherLocalModeInputs(settings.providers, settings.gradle.gradleUserHomeDir, ciVariables)
    }

    val mode: LocalMode by lazy { modeOf() }

    val repository: File by lazy { mavenLocalOf(settings.providers) }

    fun declare(repositories: RepositoryHandler): MavenArtifactRepository? {
        settleExtension()
        if (declarations.containsKey(repositories)) return declarations[repositories]

        val declared = declareIfActive(repositories)
        declarations[repositories] = declared
        return declared
    }

    fun routeIn(target: Settings): LocalRepositoryRoute {
        val resolution = target.dependencyResolutionManagement
        if (declarations.containsKey(resolution.repositories)) return LocalRepositoryRoute.SETTINGS

        val repositoriesMode = resolution.repositoriesMode.get()
        if (repositoriesMode == RepositoriesMode.PREFER_PROJECT) return LocalRepositoryRoute.PROJECT
        return LocalRepositoryRoute.UNREACHABLE
    }

    private fun declareIfActive(repositories: RepositoryHandler): MavenArtifactRepository? {
        val active = mode as? LocalMode.Active ?: return null

        val substitutions = active.workspace.substitutions
        val declaration = LocalRepositoryDeclaration(
            repositoryName = extension.repositoryName.get(),
            repositoryUri = repository.toURI().toString(),
            coordinates = substitutions.keys.sorted()
        )

        isDeclaringLocalRepository = true
        try {
            return repositories.maven(declaration)
        } finally {
            isDeclaringLocalRepository = false
        }
    }

    private fun modeOf(): LocalMode {
        if (!extension.enabled.get()) return LocalMode.Inactive(SWITCHED_OFF_REASON)
        return resolveLocalMode(inputs)
    }

    private fun settleExtension() {
        extension.enabled.disallowChanges()
        extension.repositoryName.disallowChanges()
        extension.ciEnvironmentVariables.disallowChanges()
    }
}
