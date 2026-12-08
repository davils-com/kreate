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
import com.davils.kreate.settings.local.LocalWorkspace
import com.davils.kreate.settings.local.TRUST_RULE_GROUP
import com.davils.kreate.settings.local.escapedForMessage
import com.davils.kreate.settings.local.isLocalVersion
import com.davils.kreate.settings.local.mavenLocalOf
import com.davils.kreate.settings.local.moduleDirectory
import com.davils.kreate.settings.local.readLocalWorkspace
import com.davils.kreate.settings.local.stateDirectoryOf
import org.gradle.api.Action
import org.gradle.api.GradleException
import org.gradle.api.artifacts.DependencyResolutionListener
import org.gradle.api.artifacts.ResolvableDependencies
import org.gradle.api.artifacts.component.ComponentIdentifier
import org.gradle.api.artifacts.component.ModuleComponentIdentifier
import org.gradle.api.artifacts.result.UnresolvedDependencyResult
import org.gradle.api.initialization.Settings
import org.gradle.api.internal.artifacts.repositories.resolver.MavenUniqueSnapshotComponentIdentifier
import java.io.File

private const val COORDINATE_SEPARATOR: String = "\n                   "

internal const val SETTINGS_CLASSPATH: String = "classpath"

private val GUARDED_GROUP: Regex = Regex(TRUST_RULE_GROUP)

private val TIMESTAMPED_LOCAL_VERSION: Regex = Regex(TIMESTAMPED_LOCAL_PATTERN)

internal fun isGuardedLocal(identifier: ComponentIdentifier): Boolean {
    val module = identifier as? ModuleComponentIdentifier ?: return false
    val isLocal = isLocalVersion(module.version) || TIMESTAMPED_LOCAL_VERSION.matches(module.version)
    return isLocal && GUARDED_GROUP.matches(module.group)
}

internal fun Settings.checkLocalOrigins(ciVariable: () -> String?) {
    gradle.addListener(localOriginCheckOf(ciVariable))
}

internal fun Settings.checkSettingsClasspath(ciVariable: () -> String?) {
    val classpath = buildscript.configurations.findByName(SETTINGS_CLASSPATH) ?: return
    val check = localOriginCheckOf(ciVariable)
    if (classpath.dependencies.isNotEmpty()) return check.afterResolve(classpath.incoming)

    gradle.settingsEvaluated(Action { check.afterResolve(classpath.incoming) })
}

private fun Settings.localOriginCheckOf(ciVariable: () -> String?): LocalOriginCheck {
    val providers = providers
    val userHome = gradle.gradleUserHomeDir
    return LocalOriginCheck(
        ciVariable = ciVariable,
        localRepository = { mavenLocalOf(providers) },
        workspace = { readLocalWorkspace(stateDirectoryOf(providers, userHome)) }
    )
}

internal class LocalOriginCheck(
    private val ciVariable: () -> String?,
    private val localRepository: () -> File,
    private val workspace: () -> LocalWorkspace,
    private val selectedComponents: (ResolvableDependencies) -> List<ComponentIdentifier> = ::selectedComponentsOf
) : DependencyResolutionListener {
    override fun beforeResolve(dependencies: ResolvableDependencies) {
        val repositories = repositoriesOf(dependencies)
        repositories.forEach { repository -> ResolutionExclusion.enforce(repository, dependencies.path) }
    }

    override fun afterResolve(dependencies: ResolvableDependencies) {
        val result = dependencies.resolutionResult
        val modules = result.allComponents.mapNotNull { component -> component.id as? ModuleComponentIdentifier }
        val resolved = modules.filter(::isGuardedLocal)
        val failed = result.allDependencies.any { dependency -> dependency is UnresolvedDependencyResult }
        if (resolved.isEmpty() && !failed) return

        val selected = selectedLocalOf(dependencies, failed)
        val files = artifactsOf(dependencies)
        val candidates = buildList {
            addAll(resolved)
            addAll(selected)
            addAll(files.keys)
        }
        val local = candidates.distinct()
        if (local.isEmpty()) return

        val coordinates = local.map { identifier -> escapedForMessage(identifier.displayName) }
        val ci = ciVariable()
        if (ci != null) throw LocalVersionGuard(ci).refusalOf(dependencies.path, coordinates.sorted())

        val repository = canonicalOf(localRepository())
        val recorded = workspace()
        val foreign = local.filterNot { identifier -> isTrusted(identifier, files[identifier], repository, recorded) }
        if (foreign.isEmpty()) return

        val refused = foreign.map { identifier -> escapedForMessage(identifier.displayName) }
        throw GradleException(refusal(dependencies.path, refused.sorted(), repository))
    }

    private fun selectedLocalOf(
        dependencies: ResolvableDependencies,
        failed: Boolean
    ): List<ModuleComponentIdentifier> {
        if (!failed) return emptyList()

        val components = selectedComponents(dependencies)
        val modules = components.filterIsInstance<ModuleComponentIdentifier>()
        return modules.filter(::isGuardedLocal)
    }

    private fun artifactsOf(dependencies: ResolvableDependencies): Map<ModuleComponentIdentifier, List<File>> {
        val view = dependencies.artifactView(
            Action {
                componentFilter(::isGuardedLocal)
                lenient(true)
            }
        )
        val artifacts = view.artifacts.artifacts.mapNotNull { artifact ->
            val identifier = artifact.id.componentIdentifier as? ModuleComponentIdentifier
            identifier?.let { module -> module to artifact.file }
        }
        return artifacts.groupBy({ (identifier, _) -> identifier }, { (_, file) -> file })
    }

    private fun isTrusted(
        identifier: ModuleComponentIdentifier,
        files: List<File>?,
        repository: File,
        recorded: LocalWorkspace
    ): Boolean {
        if (isTimestamped(identifier)) return false

        val module = LocalModule(identifier.group, identifier.module)
        val isRecorded = recorded.libraries.any { library ->
            library.version == identifier.version && module in library.modules
        }
        return isRecorded && isServedFrom(repository, module, identifier.version, files)
    }

    private fun isTimestamped(identifier: ModuleComponentIdentifier): Boolean =
        identifier is MavenUniqueSnapshotComponentIdentifier || TIMESTAMPED_LOCAL_VERSION.matches(identifier.version)

    private fun isServedFrom(repository: File, module: LocalModule, version: String, files: List<File>?): Boolean {
        if (files.isNullOrEmpty()) return moduleDirectory(repository, module, version).isDirectory
        val directory = moduleDirectory(repository, module, version)
        return files.all { file -> canonicalOf(file).startsWith(repository) || hasCopyIn(directory, file) }
    }

    private fun refusal(configuration: String, coordinates: List<String>, repository: File): String =
        """
            |Kreate refuses a local build that it did not install into the local repository.
            |
            |    Configuration: $configuration
            |    Resolved:      ${coordinates.joinToString(COORDINATE_SEPARATOR)}
            |
            |A version ending in $LOCAL_VERSION_SUFFIX is installed by ${LocalTaskNames.PUBLISH} into
            |${escapedForMessage(repository.path)} and recorded in Kreate's local state, and the trust rule
            |for local builds admits it unsigned only for that reason. These were served by another
            |repository, carry a timestamped version Kreate never installs, or were not recorded by
            |${LocalTaskNames.PUBLISH}, so nothing vouches for them.
            |
            |Find what requests them with ./gradlew dependencyInsight --dependency <group:name>, and
            |remove the repository or the declaration that brings them in, or publish the build again
            |with ${LocalTaskNames.PUBLISH}.
        """.trimMargin()
}
