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

import com.davils.kreate.settings.local.LOCAL_VERSION_SUFFIX
import com.davils.kreate.settings.local.LocalModule
import com.davils.kreate.settings.local.LocalTaskNames
import com.davils.kreate.settings.local.LocalVersionGuard
import com.davils.kreate.settings.local.escapedForMessage
import com.davils.kreate.settings.local.isLocalVersion
import com.davils.kreate.settings.local.mavenLocalOf
import com.davils.kreate.settings.local.moduleDirectory
import org.gradle.api.Action
import org.gradle.api.GradleException
import org.gradle.api.artifacts.ArtifactView
import org.gradle.api.artifacts.DependencyResolutionListener
import org.gradle.api.artifacts.ResolvableDependencies
import org.gradle.api.artifacts.component.ComponentIdentifier
import org.gradle.api.artifacts.component.ModuleComponentIdentifier
import org.gradle.api.initialization.Settings
import java.io.File

private const val COORDINATE_SEPARATOR: String = "\n                   "

private val TIMESTAMPED_LOCAL_VERSION: Regex = Regex(".*-local-[0-9]{8}[.][0-9]{6}-[0-9]+")

internal fun Settings.checkLocalOrigins(ciVariable: () -> String?) {
    val providers = providers
    gradle.addListener(LocalOriginCheck(ciVariable) { mavenLocalOf(providers) })
}

internal class LocalOriginCheck(
    private val ciVariable: () -> String?,
    private val localRepository: () -> File
) : DependencyResolutionListener {
    override fun beforeResolve(dependencies: ResolvableDependencies) = Unit

    override fun afterResolve(dependencies: ResolvableDependencies) {
        val identifiers = dependencies.resolutionResult.allComponents.map { component -> component.id }
        val modules = identifiers.filterIsInstance<ModuleComponentIdentifier>()
        val local = modules.filter { identifier -> isLocalOrTimestamped(identifier.version) }
        if (local.isEmpty()) return

        ciVariable()?.let { variable -> LocalVersionGuard(variable).execute(dependencies) }

        val repository = canonicalOf(localRepository())
        val files = artifactsOf(dependencies, local.toSet())
        val foreign = local.filterNot { identifier -> isServedFrom(repository, identifier, files[identifier]) }
        if (foreign.isEmpty()) return

        val coordinates = foreign.map { identifier -> escapedForMessage(identifier.displayName) }
        throw GradleException(refusal(dependencies.path, coordinates.sorted(), repository))
    }

    private fun isLocalOrTimestamped(version: String): Boolean =
        isLocalVersion(version) || TIMESTAMPED_LOCAL_VERSION.matches(version)

    private fun artifactsOf(
        dependencies: ResolvableDependencies,
        local: Set<ComponentIdentifier>
    ): Map<ComponentIdentifier, List<File>> {
        val view = dependencies.artifactView(
            Action<ArtifactView.ViewConfiguration> {
                componentFilter { identifier -> identifier in local }
                lenient(true)
            }
        )
        val artifacts = view.artifacts.artifacts
        return artifacts.groupBy({ artifact -> artifact.id.componentIdentifier }, { artifact -> artifact.file })
    }

    private fun isServedFrom(repository: File, identifier: ModuleComponentIdentifier, files: List<File>?): Boolean {
        if (files.isNullOrEmpty()) {
            val module = LocalModule(identifier.group, identifier.module)
            return moduleDirectory(repository, module, identifier.version).isDirectory
        }
        return files.all { file -> canonicalOf(file).startsWith(repository) }
    }

    private fun refusal(configuration: String, coordinates: List<String>, repository: File): String =
        """
            |Kreate refuses a local build that the local repository did not serve.
            |
            |    Configuration: $configuration
            |    Resolved:      ${coordinates.joinToString(COORDINATE_SEPARATOR)}
            |
            |A version ending in $LOCAL_VERSION_SUFFIX is installed by ${LocalTaskNames.PUBLISH} into
            |${escapedForMessage(repository.path)}, and the trust rule for local builds admits it unsigned
            |only for that reason. Another repository served these, so nothing vouches for them.
            |
            |Find what requests them with ./gradlew dependencyInsight --dependency <group:name>, and
            |remove the repository or the declaration that brings them in.
        """.trimMargin()
}
