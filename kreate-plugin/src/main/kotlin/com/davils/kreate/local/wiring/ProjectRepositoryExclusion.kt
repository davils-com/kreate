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

package com.davils.kreate.local.wiring

import com.davils.kreate.settings.local.LOCAL_VERSION_PATTERN
import org.gradle.api.Action
import org.gradle.api.artifacts.repositories.ArtifactRepository
import org.gradle.api.artifacts.repositories.MavenArtifactRepository
import org.gradle.api.artifacts.repositories.RepositoryContentDescriptor
import java.io.File

private const val ANY: String = ".*"

private const val FILE_SCHEME: String = "file"

internal class ProjectRepositoryExclusion(private val localRepositoryPath: String) : Action<ArtifactRepository> {
    override fun execute(repository: ArtifactRepository) {
        if (isLocalRepository(repository)) return
        repository.content(LOCAL_VERSIONS_EXCLUDED)
    }

    private fun isLocalRepository(repository: ArtifactRepository): Boolean {
        val maven = repository as? MavenArtifactRepository ?: return false
        val address = maven.url
        if (address.scheme != FILE_SCHEME) return false

        val location = File(address).absoluteFile
        return location == File(localRepositoryPath).absoluteFile
    }

    private companion object {
        private val LOCAL_VERSIONS_EXCLUDED: Action<RepositoryContentDescriptor> = Action {
            excludeVersionByRegex(ANY, ANY, LOCAL_VERSION_PATTERN)
        }
    }
}
