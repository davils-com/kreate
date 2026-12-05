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
import java.util.concurrent.TimeUnit

private const val LOCAL_SNAPSHOT_CACHE_SECONDS: Int = 0

internal class LocalResolutionAction(
    private val substitutions: HashMap<String, String>,
    private val repositoryName: String,
    private val repositoryUri: String,
    private val repositoryPath: String,
    private val declaresProjectRepository: Boolean
) : IsolatedAction<Project> {
    override fun execute(target: Project) {
        if (declaresProjectRepository) {
            val coordinates = substitutions.keys.sorted()
            target.repositories.maven(LocalRepositoryDeclaration(repositoryName, repositoryUri, coordinates))
        }
        target.configurations.configureEach(resolutionAction())
    }

    private fun resolutionAction(): Action<Configuration> {
        val forced = substitutions.map { (coordinate, version) -> "$coordinate:$version" }
        val reachability = LocalReachabilityCheck(substitutions, repositoryPath)

        val strategy = Action<ResolutionStrategy> {
            force(*forced.toTypedArray())
            cacheChangingModulesFor(LOCAL_SNAPSHOT_CACHE_SECONDS, TimeUnit.SECONDS)
        }

        return Action {
            resolutionStrategy(strategy)
            incoming.afterResolve(reachability)
        }
    }
}
