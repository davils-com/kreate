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

import com.davils.kreate.settings.local.DEFAULT_CI_VARIABLES
import com.davils.kreate.settings.wiring.LocalModeState
import com.davils.kreate.settings.wiring.NativeToolchainRepository
import org.gradle.api.artifacts.dsl.RepositoryHandler
import org.gradle.api.artifacts.repositories.IvyArtifactRepository
import org.gradle.api.artifacts.repositories.MavenArtifactRepository
import org.gradle.api.model.ObjectFactory
import org.gradle.api.provider.ListProperty
import org.gradle.api.provider.Property
import javax.inject.Inject

private const val DEFAULT_REPOSITORY_NAME: String = "KreateLocal"

/**
 * Extension for the settings half of the local development workflow.
 *
 * Configured in `settings.gradle.kts` through the `kreateSettings { }` block. Everything here has
 * a working default, and a repository that simply applies the plugin gets the intended behaviour
 * without writing the block at all.
 *
 * @param factory The object factory used for creating properties.
 * @since 3.2.0
 */
public abstract class KreateSettingsExtension @Inject constructor(
    factory: ObjectFactory
) {
    /**
     * Whether this build resolves locally published artifacts.
     *
     * Defaults to `true`. Switching it off here is a decision about the repository — a build that
     * must never resolve anything local, whatever a developer has installed. For switching it off
     * once, `-Pkreate.local=false` on the command line is the right instrument.
     *
     * @since 3.2.0
     */
    public val enabled: Property<Boolean> = factory.property(Boolean::class.java).convention(true)

    /**
     * The name the injected local Maven repository is reported under.
     *
     * Defaults to `KreateLocal`. It appears in resolution errors and in `--info` output, and a
     * recognisable name is what turns a "could not find" into an obvious diagnosis.
     *
     * @since 3.2.0
     */
    public val repositoryName: Property<String> =
        factory.property(String::class.java).convention(DEFAULT_REPOSITORY_NAME)

    /**
     * The environment variables whose presence means the build is running in CI.
     *
     * `CI`, `GITLAB_CI`, `GITHUB_ACTIONS`, `CI_PIPELINE_ID`, `JENKINS_URL`, `TEAMCITY_VERSION` and
     * `TF_BUILD` always count, whatever this list holds: it can only add variables, never remove one.
     * A blank value, `false` and `0`, in any case, count as unset. Must agree with the project
     * plugin's list: a build whose settings substituted a snapshot while its projects still enforced
     * lock files would fail in a way neither half explains.
     *
     * @since 3.2.0
     */
    public val ciEnvironmentVariables: ListProperty<String> = factory
        .listProperty(String::class.java)
        .convention(DEFAULT_CI_VARIABLES)

    internal var state: LocalModeState? = null

    /**
     * Declares the local repository on [repositories] while local mode is on, and returns it.
     *
     * A build that sets `repositoriesMode = RepositoriesMode.FAIL_ON_PROJECT_REPOS`, or that claims
     * `com.davils` for its shared repositories with `exclusiveContent`, can reach the local
     * repository only if its settings script declares it there itself:
     *
     * ```kotlin
     * dependencyResolutionManagement {
     *     repositoriesMode = RepositoriesMode.FAIL_ON_PROJECT_REPOS
     *
     *     repositories {
     *         val davilsReleases = maven("https://repo.davils.com/releases") { ... }
     *         val davilsSnapshots = maven("https://repo.davils.com/snapshots") { ... }
     *         val kreateLocal = kreateSettings.localRepository(this)
     *
     *         exclusiveContent {
     *             forRepositories(*listOfNotNull(davilsReleases, davilsSnapshots, kreateLocal).toTypedArray())
     *             filter { includeGroupAndSubgroups("com.davils") }
     *         }
     *     }
     * }
     * ```
     *
     * The repository points at the local Maven repository, serves snapshots only, and serves only
     * versions ending in `-local-SNAPSHOT` of the modules a `kreateLocalPublish` recorded. It is the
     * only repository of the build that is not barred from serving such a version. While local mode
     * is off, which includes every CI build, nothing is declared and the result is `null`, so the
     * block above declares nothing more than the shared repositories.
     *
     * It cannot be called inside the `pluginManagement { }` block: Gradle evaluates that block
     * before it applies any settings plugin, so `kreateSettings` does not exist there yet. To reach
     * local builds of a plugin, declare it in a `pluginManagement.repositories { }` block placed
     * after the `plugins { }` block of the settings script:
     *
     * ```kotlin
     * pluginManagement.repositories {
     *     kreateSettings.localRepository(this)
     * }
     * ```
     *
     * The call reads [enabled], [repositoryName] and [ciEnvironmentVariables] and fixes them, so a
     * `kreateSettings { }` block has to come before it; changing them afterwards fails. Calling it
     * again with the same handler returns the same repository.
     *
     * @param repositories The repositories to declare the local repository on, normally those of
     * `dependencyResolutionManagement`, or `pluginManagement.repositories` after the `plugins { }`
     * block.
     * @return The declared repository, or `null` while local mode is off.
     * @throws IllegalStateException If the extension was not registered by the settings plugin.
     * @since 5.7.0
     */
    public fun localRepository(repositories: RepositoryHandler): MavenArtifactRepository? {
        val attached = checkNotNull(state) {
            "kreateSettings.localRepository(...) works only on the extension the " +
                "com.davils.kreate.settings plugin registers."
        }
        return attached.declare(repositories)
    }

    /**
     * Declares the repository the Kotlin/Native toolchain resolves from on [repositories], and returns it.
     *
     * A project with a Kotlin/Native target needs it: Kreate resolves LLVM, the sysroots, libffi and lldb
     * through it, so Gradle's dependency verification checks every archive before the compiler uses it.
     * Declare it where the build declares its other repositories, normally in
     * `dependencyResolutionManagement`:
     *
     * ```kotlin
     * dependencyResolutionManagement {
     *     repositories {
     *         mavenCentral()
     *         kreateSettings.nativeToolchainRepository(this)
     *     }
     * }
     * ```
     *
     * The repository is an Ivy repository on `https://download.jetbrains.com/kotlin/native`, inside
     * `exclusiveContent`: it serves the group `kotlin-native-toolchain` and nothing else, and no other
     * repository serves that group. It reads no state of the settings plugin, so it can be declared
     * anywhere in the settings script. Calling it again with the same handler returns the same repository.
     *
     * @param repositories The repositories to declare the toolchain repository on, normally those of
     * `dependencyResolutionManagement`.
     * @return The declared repository.
     * @since 5.8.0
     */
    public fun nativeToolchainRepository(repositories: RepositoryHandler): IvyArtifactRepository {
        val existing = repositories.findByName(NativeToolchainNames.REPOSITORY_NAME)
        if (existing is IvyArtifactRepository) return existing

        val repository = repositories.ivy(NativeToolchainRepository())
        repositories.exclusiveContent {
            forRepositories(repository)
            filter { includeGroup(NativeToolchainNames.GROUP) }
        }
        return repository
    }
}
