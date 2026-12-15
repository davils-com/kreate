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

package com.davils.kreate.settings

import com.davils.kreate.settings.local.LocalMode
import com.davils.kreate.settings.local.LocalRepositoryRoute
import com.davils.kreate.settings.local.LocalTrustRuleState
import com.davils.kreate.settings.local.VERIFICATION_METADATA_PATH
import com.davils.kreate.settings.local.localTrustRuleStateOf
import com.davils.kreate.settings.wiring.CompositeRules
import com.davils.kreate.settings.wiring.LocalCiGuardAction
import com.davils.kreate.settings.wiring.LocalModeState
import com.davils.kreate.settings.wiring.LocalResolutionAction
import com.davils.kreate.settings.wiring.LocalRouteAction
import com.davils.kreate.settings.wiring.LocalStateWrite
import com.davils.kreate.settings.wiring.NativeToolchainDeclarationAction
import com.davils.kreate.settings.wiring.announceLocalMode
import com.davils.kreate.settings.wiring.checkLocalOrigins
import com.davils.kreate.settings.wiring.checkSettingsClasspath
import com.davils.kreate.settings.wiring.excludeLocalVersions
import com.davils.kreate.settings.wiring.governComposite
import com.davils.kreate.settings.wiring.governsLocalBuilds
import com.davils.kreate.settings.wiring.isBuildTreeRoot
import com.davils.kreate.settings.wiring.localOwnershipOf
import com.davils.kreate.settings.wiring.requirePluginRepositories
import com.davils.kreate.settings.wiring.rootBuild
import com.davils.kreate.settings.wiring.shareWorkspaceMembers
import com.davils.kreate.settings.wiring.trustRuleFailure
import com.davils.kreate.settings.wiring.trustRuleInCiFailure
import com.davils.kreate.settings.wiring.unreachableRepositoryFailure
import org.gradle.StartParameter
import org.gradle.api.Plugin
import org.gradle.api.artifacts.verification.DependencyVerificationMode
import org.gradle.api.initialization.Settings
import org.gradle.kotlin.dsl.create
import java.io.File

private const val EXTENSION_NAME: String = "kreateSettings"

/**
 * Makes a build resolve artifacts that a sibling checkout published locally.
 *
 * ```kotlin
 * // settings.gradle.kts
 * plugins {
 *     id("com.davils.kreate.settings") version "<version>"
 * }
 * ```
 *
 * This is the consumer half of the local development workflow. The project plugin
 * `com.davils.kreate` publishes; this one resolves. A repository needs both, and needs this one
 * in its `build-logic/settings.gradle.kts` as well — that is where the Kreate plugin marker
 * itself is resolved, and `build-logic` does not apply the project plugin.
 *
 * ### Why a settings plugin
 *
 * Dependency substitution has to be installed before anything resolves, and it has to reach every
 * project of the build including ones that never apply Kreate. A project plugin can guarantee
 * neither. The Kotlin Multiplatform and Android plugins both resolve during their own
 * `afterEvaluate`, so a project plugin doing this would work on most days — which is not a
 * standard dependency resolution can be held to.
 *
 * ### Nothing happens until something is published
 *
 * Applying this plugin does not change what a build resolves. It changes only what happens *after*
 * a `kreateLocalPublish` somewhere on the same machine, and reverts the moment
 * `kreateLocalClean` runs. In CI, where the state directory lives under a `GRADLE_USER_HOME` that
 * is recreated for every job, it resolves nothing locally, and fails any resolution that selects a
 * local version anyway.
 *
 * ### No remote serves a local version
 *
 * A local build carries the version `X.Y.Z-local-SNAPSHOT`. From the moment this plugin is applied,
 * every repository of `pluginManagement` and `dependencyResolutionManagement` other than the local
 * one excludes such versions, whether local mode is on or not, so a remote can never serve one in
 * place of the local build. A build that rejects project repositories declares the local
 * repository itself, through [KreateSettingsExtension.localRepository].
 *
 * Behind that exclusion, every dependency graph the build resolves once this plugin has applied is
 * checked, script plugins with a build script of their own included: each local version in it has
 * to come from the local Maven repository, and in CI none may appear at all.
 *
 * ### A composite is governed by its root
 *
 * When the verification metadata of the root build admits local builds, this plugin protects every
 * other build of the composite itself, whether that build applies it or not: before Gradle runs the
 * settings script of a build, it excludes local versions from the repositories of that script, of
 * its plugins, of its dependency resolution and of its projects, and checks every dependency graph
 * that build resolves as above. Each build then has to declare its plugin repositories, and the root
 * build has to apply this plugin itself.
 *
 * ### The Kotlin/Native data directory
 *
 * Before the plugins of a project apply, this plugin sets the extra property `konan.data.dir` of the
 * project to `kreate/konan` in the Gradle user home, unless the build sets `konan.data.dir` as a Gradle
 * property. The Kotlin Gradle plugin reads it once, while it is applied, and `com.davils.kreate`
 * installs the verified Kotlin/Native toolchain there, apart from `~/.konan`.
 *
 * @since 3.2.0
 */
public class KreateSettingsPlugin : Plugin<Settings> {
    /**
     * Applies the plugin to the given settings.
     *
     * The exclusion of local versions is installed at once, on every repository declared before or
     * after. The extension is read once the settings script has been evaluated, or earlier when the
     * script calls [KreateSettingsExtension.localRepository], because a `plugins { }` block is
     * applied before the rest of the script runs: a `kreateSettings { }` block further down still
     * takes effect.
     *
     * @param settings The settings to configure.
     * @since 3.2.0
     */
    override fun apply(settings: Settings) {
        val extension = settings.extensions.create<KreateSettingsExtension>(EXTENSION_NAME)
        val state = LocalModeState(settings, extension)
        extension.state = state
        settings.excludeLocalVersions()
        settings.checkLocalOrigins { state.inputs.ciVariable }
        settings.checkSettingsClasspath { state.inputs.ciVariable }
        settings.governComposite(CompositeRules { state.inputs.ciVariable })

        settings.gradle.settingsEvaluated {
            settings.refuseTrustRuleInCi(state)
            settings.requirePluginRepositories()
            settings.shareWorkspaceMembers()
            settings.shareLocalRepositoryRoute(state)
            settings.installLocalResolution(extension, state)
            settings.shareToolchainDeclaration()
        }
    }
}

private fun Settings.refuseTrustRuleInCi(state: LocalModeState) {
    val isRootBuild = gradle.isBuildTreeRoot()
    val ciVariable = state.inputs.ciVariable
    if (!isRootBuild || ciVariable == null || startParameter.writesVerificationMetadata()) return
    if (!governsLocalBuilds()) return

    throw trustRuleInCiFailure(File(settingsDir, VERIFICATION_METADATA_PATH), ciVariable)
}

private fun Settings.shareLocalRepositoryRoute(state: LocalModeState) {
    val route = state.routeIn(this)
    val isActive = state.mode is LocalMode.Active
    gradle.lifecycle.beforeProject(LocalRouteAction(route.name, isActive))
}

private fun Settings.shareToolchainDeclaration() {
    val repositories = dependencyResolutionManagement.repositories
    val declared = repositories.findByName(NativeToolchainNames.REPOSITORY_NAME) != null
    gradle.lifecycle.beforeProject(NativeToolchainDeclarationAction(declared))
}

private fun Settings.installLocalResolution(extension: KreateSettingsExtension, state: LocalModeState) {
    guardAgainstLocalVersionsInCi(state)

    val mode = state.mode
    if (mode !is LocalMode.Active) return

    requireTrustRule()

    val route = state.routeIn(this)
    if (route == LocalRepositoryRoute.UNREACHABLE) {
        throw unreachableRepositoryFailure(dependencyResolutionManagement.repositoriesMode.get())
    }

    val repository = state.repository
    substituteLocalArtifacts(mode, extension, repository, route == LocalRepositoryRoute.PROJECT)

    announceLocalMode(mode, repository)
}

private fun Settings.guardAgainstLocalVersionsInCi(state: LocalModeState) {
    val ciVariable = state.inputs.ciVariable ?: return
    gradle.lifecycle.beforeProject(LocalCiGuardAction(ciVariable))
}

private fun Settings.stateWriteOf(): LocalStateWrite? {
    val startParameter = gradle.rootBuild().startParameter
    if (startParameter.isWriteDependencyLocks) return LocalStateWrite.LOCKS
    if (startParameter.writesVerificationMetadata()) return LocalStateWrite.VERIFICATION_METADATA
    return null
}

private fun StartParameter.writesVerificationMetadata(): Boolean = writeDependencyVerifications.isNotEmpty()

private fun Settings.requireTrustRule() {
    val isRootBuild = gradle.isBuildTreeRoot()
    if (!isRootBuild) return

    val isVerifying = startParameter.dependencyVerificationMode != DependencyVerificationMode.OFF
    if (!isVerifying) return

    val metadata = File(settingsDir, VERIFICATION_METADATA_PATH)
    val state = localTrustRuleStateOf(metadata)
    val isAdmitted = state == LocalTrustRuleState.PRESENT || state == LocalTrustRuleState.NO_METADATA
    if (isAdmitted) return

    throw trustRuleFailure(metadata, state)
}

private fun Settings.substituteLocalArtifacts(
    mode: LocalMode.Active,
    extension: KreateSettingsExtension,
    repository: File,
    declaresProjectRepository: Boolean
) {
    gradle.lifecycle.beforeProject(
        LocalResolutionAction(
            substitutions = HashMap(mode.workspace.substitutions),
            repositoryName = extension.repositoryName.get(),
            repositoryUri = repository.toURI().toString(),
            repositoryPath = repository.absolutePath,
            declaresProjectRepository = declaresProjectRepository,
            ownership = localOwnershipOf(mode.workspace),
            stateWrite = stateWriteOf()
        )
    )
}
