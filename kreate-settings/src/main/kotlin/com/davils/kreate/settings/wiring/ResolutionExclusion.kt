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
import com.davils.kreate.settings.local.LocalRepositoryRegistry
import com.davils.kreate.settings.local.escapedForMessage
import org.gradle.api.GradleException
import org.gradle.api.artifacts.ModuleIdentifier
import org.gradle.api.artifacts.component.ModuleComponentIdentifier
import org.gradle.api.artifacts.repositories.ArtifactRepository
import org.gradle.api.internal.artifacts.DefaultModuleIdentifier
import org.gradle.api.internal.artifacts.repositories.ArtifactResolutionDetails
import org.gradle.api.internal.artifacts.repositories.ContentFilteringRepository
import org.gradle.internal.component.external.model.DefaultModuleComponentIdentifier
import java.util.Collections
import java.util.WeakHashMap

private const val PROBE_GROUP: String = "com.davils"

private const val PROBE_MODULE: String = "kreate-exclusion-probe"

private const val PROBE_RELEASE: String = "0"

internal object ResolutionExclusion {
    private val checked: MutableSet<ArtifactRepository> =
        Collections.synchronizedSet(Collections.newSetFromMap(WeakHashMap()))

    fun enforce(repository: ArtifactRepository, configuration: String) {
        if (LocalRepositoryRegistry.isDeclared(repository) || repository in checked) return

        val isExcluding = excludeNow(repository) || excludesLocalVersions(repository)
        if (!isExcluding && LocalRepositoryRegistry.isRelocated(repository)) {
            throw relocatedRepositoryFailure(repository.name, configuration)
        }
        checked.add(repository)
    }

    private fun excludeNow(repository: ArtifactRepository): Boolean = try {
        repository.content(LOCAL_VERSIONS_EXCLUDED)
        true
    } catch (ignored: IllegalStateException) {
        false
    }

    internal fun excludesLocalVersions(repository: ArtifactRepository): Boolean {
        val filter = (repository as? ContentFilteringRepository)?.contentFilter ?: return false
        val local = Probe("$PROBE_RELEASE$LOCAL_VERSION_SUFFIX")
        val release = Probe(PROBE_RELEASE)
        filter.execute(local)
        filter.execute(release)
        return local.isExcluded && !release.isExcluded
    }

    private fun relocatedRepositoryFailure(repository: String, configuration: String): GradleException =
        GradleException(
            """
                |The local repository Kreate declared, ${escapedForMessage(repository)}, was pointed
                |elsewhere after Gradle had already used it, and Kreate can no longer keep it from serving a
                |version ending in -local-SNAPSHOT while it resolves ${escapedForMessage(configuration)}.
                |
                |Only the local repository at the location Kreate declared may serve local builds. Remove
                |the setUrl() of the repository that kreateSettings.localRepository() returns.
            """.trimMargin()
        )

    private class Probe(version: String) : ArtifactResolutionDetails {
        private val module: ModuleIdentifier = DefaultModuleIdentifier.newId(PROBE_GROUP, PROBE_MODULE)

        private val component: ModuleComponentIdentifier = DefaultModuleComponentIdentifier.newId(module, version)

        var isExcluded: Boolean = false
            private set

        override fun getModuleId(): ModuleIdentifier = module

        override fun getComponentId(): ModuleComponentIdentifier = component

        override fun isVersionListing(): Boolean = false

        override fun notFound() {
            isExcluded = true
        }
    }
}
