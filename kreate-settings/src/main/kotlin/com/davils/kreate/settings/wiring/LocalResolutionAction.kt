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

import org.gradle.api.Action
import org.gradle.api.IsolatedAction
import org.gradle.api.Project
import org.gradle.api.artifacts.Configuration
import org.gradle.api.artifacts.ResolutionStrategy
import java.util.UUID
import java.util.concurrent.TimeUnit

private const val LOCAL_SNAPSHOT_CACHE_SECONDS: Int = 0

private const val DEFAULT_LOCK_FILE: String = "gradle.lockfile"

internal class LocalResolutionAction(
    private val substitutions: HashMap<String, String>,
    private val repositoryName: String,
    private val repositoryUri: String,
    private val repositoryPath: String,
    private val declaresProjectRepository: Boolean,
    private val ownership: LocalOwnership,
    private val stateWrite: LocalStateWrite? = null,
    private val buildToken: String = UUID.randomUUID().toString()
) : IsolatedAction<Project> {
    override fun execute(target: Project) {
        val foreign = ownership.foreignOf(substitutions, buildRootsOf(target))
        if (declaresProjectRepository) {
            val coordinates = foreign.keys.sorted()
            target.repositories.maven(LocalRepositoryDeclaration(repositoryName, repositoryUri, coordinates))
        }
        target.configurations.configureEach(resolutionAction(foreign, lockFileOf(target)))
    }

    private fun resolutionAction(foreign: HashMap<String, String>, lockFile: () -> String?): Action<Configuration> {
        val reachability = LocalReachabilityCheck(foreign, repositoryPath)
        val modules = foreign.keys.toSet()

        val strategy = Action<ResolutionStrategy> {
            val rules = dependencySubstitution
            rules.all(LocalSubstitution(foreign, stateWrite, rules, LocalDowngradeReport(buildToken)))
            cacheChangingModulesFor(LOCAL_SNAPSHOT_CACHE_SECONDS, TimeUnit.SECONDS)
        }

        return Action {
            resolutionStrategy(strategy)
            guardLocking(this, modules, lockFile, reachability)
        }
    }

    private fun guardLocking(
        configuration: Configuration,
        modules: Set<String>,
        lockFile: () -> String?,
        reachability: LocalReachabilityCheck
    ) {
        if (stateWrite != null) return

        configuration.incoming.beforeResolve(LocalLockRelease(configuration, modules, lockFile))
        configuration.incoming.afterResolve(reachability)
    }

    private fun lockFileOf(target: Project): () -> String? {
        val providers = target.providers
        val fallback = target.layout.projectDirectory.file(DEFAULT_LOCK_FILE)
        val lockFile = target.dependencyLocking.lockFile.orElse(fallback)
        return { providers.fileContents(lockFile).asText.orNull }
    }
}
