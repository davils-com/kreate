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

import com.davils.kreate.settings.NativeToolchainNames
import org.gradle.api.Action
import org.gradle.api.artifacts.repositories.IvyArtifactRepository
import java.io.Serializable

private const val NESTED_ARCHIVE_PATTERN: String = "[revision]/[artifact].[ext]"

private const val ROOT_ARCHIVE_PATTERN: String = "[artifact].[ext]"

internal class NativeToolchainRepository : Action<IvyArtifactRepository>, Serializable {
    override fun execute(repository: IvyArtifactRepository) {
        repository.name = NativeToolchainNames.REPOSITORY_NAME
        repository.setUrl(NativeToolchainNames.REPOSITORY_URL)
        repository.patternLayout {
            artifact(NESTED_ARCHIVE_PATTERN)
            artifact(ROOT_ARCHIVE_PATTERN)
        }
        repository.metadataSources { artifact() }
    }

    private companion object {
        private const val serialVersionUID: Long = 1L
    }
}
