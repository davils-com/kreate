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

import com.davils.kreate.settings.local.LOCAL_VERSION_PATTERN
import com.davils.kreate.settings.local.LocalRepositoryRegistry
import org.gradle.api.Action
import org.gradle.api.artifacts.repositories.ArtifactRepository
import org.gradle.api.artifacts.repositories.RepositoryContentDescriptor
import org.gradle.api.initialization.Settings
import java.io.Serializable

private const val ANY: String = ".*"

internal fun Settings.excludeLocalVersions() {
    val exclusion = RemoteRepositoryExclusion()
    pluginManagement.repositories.configureEach(exclusion)
    dependencyResolutionManagement.repositories.configureEach(exclusion)
    gradle.lifecycle.beforeProject(ProjectRepositoryExclusionAction())
}

internal class RemoteRepositoryExclusion : Action<ArtifactRepository>, Serializable {
    override fun execute(repository: ArtifactRepository) {
        if (LocalRepositoryRegistry.isDeclared(repository)) return
        repository.content(LOCAL_VERSIONS_EXCLUDED)
    }

    private companion object {
        private const val serialVersionUID: Long = 1L

        private val LOCAL_VERSIONS_EXCLUDED: Action<RepositoryContentDescriptor> = Action {
            excludeVersionByRegex(ANY, ANY, LOCAL_VERSION_PATTERN)
        }
    }
}
