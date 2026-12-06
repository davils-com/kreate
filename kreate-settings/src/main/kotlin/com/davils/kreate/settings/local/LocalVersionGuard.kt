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

package com.davils.kreate.settings.local

import com.davils.kreate.settings.InternalKreateApi
import org.gradle.api.Action
import org.gradle.api.GradleException
import org.gradle.api.artifacts.ResolvableDependencies
import org.gradle.api.artifacts.component.ProjectComponentIdentifier
import org.gradle.api.artifacts.result.ResolvedComponentResult
import java.io.Serializable

/**
 * Fails a resolution in CI as soon as any resolved component carries a local version.
 *
 * The projects of the build that resolves are left out: their version is the one the build is
 * about to produce, and a local publish in CI is refused by the publishing task itself.
 *
 * Registered with `afterResolve` on every configuration while the build runs in CI, by the settings
 * plugin for every project of the build and by the project plugin for every project that applies
 * it. A dependency graph is resolved once and its result is stored in the configuration cache, so
 * the guard runs whenever a graph is actually resolved and a stored entry never skips it.
 *
 * @param ciVariable The CI variable that was found, for the message.
 * @since 5.7.0
 */
@InternalKreateApi
public class LocalVersionGuard(
    private val ciVariable: String
) : Action<ResolvableDependencies>, Serializable {
    /**
     * Inspects a resolved configuration.
     *
     * @param dependencies The resolved dependencies of a configuration.
     * @throws GradleException If a resolved component carries a local version.
     * @since 5.7.0
     */
    override fun execute(dependencies: ResolvableDependencies) {
        val result = dependencies.resolutionResult
        val root = result.rootComponent.get()
        val build = buildPathOf(root)
        val foreign = result.allComponents.filterNot { component -> isOfBuild(component, build) }
        val identifiers = foreign.mapNotNull { component -> component.moduleVersion }
        val local = identifiers.filter { identifier -> isLocalVersion(identifier.version) }
        if (local.isEmpty()) return

        val coordinates = local.map { identifier -> escapedForMessage(identifier.toString()) }
        throw refusalOf(dependencies.path, coordinates.sorted())
    }

    internal fun refusalOf(configuration: String, coordinates: List<String>): GradleException =
        GradleException(refusal(configuration, coordinates))

    private fun isOfBuild(component: ResolvedComponentResult, build: String?): Boolean {
        val path = buildPathOf(component) ?: return false
        return path == build
    }

    private fun buildPathOf(component: ResolvedComponentResult): String? {
        val project = component.id as? ProjectComponentIdentifier ?: return null
        return project.build.buildPath
    }

    private fun refusal(configuration: String, coordinates: List<String>): String =
        """
            |Kreate refuses to resolve a local build in CI.
            |
            |    Configuration: $configuration
            |    Detected by:   $ciVariable
            |    Resolved:      ${coordinates.joinToString(COORDINATE_SEPARATOR)}
            |
            |A version ending in $LOCAL_VERSION_SUFFIX is installed by ${LocalTaskNames.PUBLISH} on one
            |developer's machine. A pipeline that resolves one builds something nobody can reproduce,
            |and must not test, sign or release it.
            |
            |Find what requests it with ./gradlew dependencyInsight --dependency <group:name>, and remove
            |the repository or the declaration that brings it in.
        """.trimMargin()

    private companion object {
        private const val serialVersionUID: Long = 1L

        private const val COORDINATE_SEPARATOR: String = "\n                   "
    }
}
