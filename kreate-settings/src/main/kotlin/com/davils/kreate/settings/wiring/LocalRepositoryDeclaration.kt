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
import org.gradle.api.artifacts.repositories.MavenArtifactRepository
import org.gradle.api.artifacts.repositories.MavenRepositoryContentDescriptor
import org.gradle.api.artifacts.repositories.RepositoryContentDescriptor
import java.io.Serializable

private const val COORDINATE_SEPARATOR: Char = ':'

private const val ANY: String = ".*"

private const val NOT_LOCAL_VERSION: String = "(?!$LOCAL_VERSION_PATTERN$).*"

internal class LocalRepositoryDeclaration(
    private val repositoryName: String,
    private val repositoryUri: String,
    private val coordinates: List<String>
) : Action<MavenArtifactRepository>, Serializable {
    override fun execute(repository: MavenArtifactRepository) {
        val modules = coordinates
            .map { key -> key.substringBefore(COORDINATE_SEPARATOR) to key.substringAfter(COORDINATE_SEPARATOR) }
            .filter { (group, name) -> group.isNotEmpty() && name.isNotEmpty() }

        val snapshotsOnly = Action<MavenRepositoryContentDescriptor> { snapshotsOnly() }
        val onlyPublished = Action<RepositoryContentDescriptor> {
            modules.forEach { (group, name) -> includeModule(group, name) }
            excludeVersionByRegex(ANY, ANY, NOT_LOCAL_VERSION)
        }

        LocalRepositoryRegistry.register(repository)
        repository.name = repositoryName
        repository.setUrl(repositoryUri)
        repository.mavenContent(snapshotsOnly)
        repository.content(onlyPublished)
    }

    private companion object {
        private const val serialVersionUID: Long = 1L
    }
}
