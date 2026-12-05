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

import com.davils.kreate.settings.local.LOCAL_REPOSITORY_SNIPPET
import com.davils.kreate.settings.local.LocalModule
import com.davils.kreate.settings.local.LocalTaskNames
import com.davils.kreate.settings.local.escapedForMessage
import com.davils.kreate.settings.local.indentedSnippet
import com.davils.kreate.settings.local.moduleDirectory
import org.gradle.api.Action
import org.gradle.api.GradleException
import org.gradle.api.artifacts.ResolvableDependencies
import org.gradle.api.artifacts.component.ModuleComponentSelector
import org.gradle.api.artifacts.result.UnresolvedDependencyResult
import java.io.File
import java.io.Serializable

private const val SNIPPET_INDENTATION: Int = 4

private const val LIST_SEPARATOR: String = "\n    "

internal class LocalReachabilityCheck(
    private val substitutions: HashMap<String, String>,
    private val repositoryPath: String
) : Action<ResolvableDependencies>, Serializable {
    override fun execute(dependencies: ResolvableDependencies) {
        val result = dependencies.resolutionResult
        val unresolved = result.allDependencies.filterIsInstance<UnresolvedDependencyResult>()
        val local = unresolved.mapNotNull { dependency -> substitutedCoordinateOf(dependency) }
        if (local.isEmpty()) return

        val distinct = local.distinct().sorted()
        val repository = File(repositoryPath)
        val missing = distinct.filterNot { coordinate -> isInstalled(repository, coordinate) }
        if (missing.isNotEmpty()) throw removedFailure(dependencies.path, missing)
        throw unreachableFailure(dependencies.path, distinct)
    }

    private fun substitutedCoordinateOf(dependency: UnresolvedDependencyResult): String? {
        val selector = dependency.requested as? ModuleComponentSelector ?: return null
        val coordinate = "${selector.group}:${selector.module}"
        val version = substitutions[coordinate] ?: return null
        return "$coordinate:$version"
    }

    private fun isInstalled(repository: File, coordinate: String): Boolean {
        val module = LocalModule.parse(coordinate.substringBeforeLast(VERSION_SEPARATOR)) ?: return false
        val version = coordinate.substringAfterLast(VERSION_SEPARATOR)
        return moduleDirectory(repository, module, version).isDirectory
    }

    private fun removedFailure(configuration: String, missing: List<String>): GradleException = GradleException(
        """
            |Kreate local mode resolves these local builds, but they are no longer installed in
            |$repositoryPath:
            |
            |    ${missing.joinToString(LIST_SEPARATOR, transform = ::escapedForMessage)}
            |
            |Something removed them after they were published, most often ${LocalTaskNames.CLEAN} in
            |another checkout. Publish them again, or switch local mode off for this build with
            |-Pkreate.local=false. Configuration: $configuration.
        """.trimMargin()
    )

    private fun unreachableFailure(configuration: String, coordinates: List<String>): GradleException =
        GradleException(
            """
                |Kreate local mode resolves these local builds, but no repository of this build may
                |serve them:
                |
                |    ${coordinates.joinToString(LIST_SEPARATOR, transform = ::escapedForMessage)}
                |
                |They are installed in $repositoryPath, so the local repository is not consulted for
                |their group. Most often an exclusiveContent block claims the group for other
                |repositories only. Declare the local repository in the settings script and pass it to
                |that exclusiveContent block:
                |
                |${indentedSnippet(LOCAL_REPOSITORY_SNIPPET, SNIPPET_INDENTATION)}
                |
                |Do the same in build-logic/settings.gradle.kts. ./gradlew ${LocalTaskNames.STATUS}
                |checks the setup. Configuration: $configuration.
            """.trimMargin()
        )

    private companion object {
        private const val serialVersionUID: Long = 1L

        private const val VERSION_SEPARATOR: Char = ':'
    }
}
