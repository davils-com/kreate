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

import com.davils.kreate.settings.local.LocalLibrary
import com.davils.kreate.settings.local.LocalWorkspace
import org.gradle.api.Project
import org.gradle.api.initialization.ProjectDescriptor
import org.gradle.api.initialization.Settings
import java.io.Serializable

internal class LocalOwnership(
    val origins: HashMap<String, String>,
    val named: HashSet<String>
) : Serializable {
    fun foreignOf(substitutions: Map<String, String>, roots: Set<String>): HashMap<String, String> {
        val foreign = substitutions.filterKeys { coordinate -> !isOwn(coordinate, roots) }
        return HashMap(foreign)
    }

    private fun isOwn(coordinate: String, roots: Set<String>): Boolean {
        if (coordinate in named) return true

        val origin = origins[coordinate] ?: return true
        return origin in roots
    }

    private companion object {
        private const val serialVersionUID: Long = 1L
    }
}

internal fun Settings.localOwnershipOf(workspace: LocalWorkspace): LocalOwnership {
    val projectNames = namesOf(rootProject).toSet()
    val origins = workspace.libraries.flatMap { library ->
        val root = canonicalOf(library.repository).path
        library.modules.map { module -> module.coordinate to root }
    }
    val named = workspace.libraries.filter { library -> library.isNamedLike(rootProject.name, projectNames) }
    val coordinates = named.flatMap { library -> library.modules.map { module -> module.coordinate } }
    return LocalOwnership(HashMap(origins.toMap()), HashSet(coordinates))
}

internal fun buildRootsOf(project: Project): Set<String> {
    val included = project.gradle.includedBuilds.map { build -> canonicalOf(build.projectDir).path }
    return (included + canonicalOf(project.rootDir).path).toSet()
}

private fun LocalLibrary.isNamedLike(rootName: String, projectNames: Set<String>): Boolean {
    if (library == rootName) return true

    return modules.any { module -> module.name in projectNames }
}

private fun namesOf(project: ProjectDescriptor): List<String> =
    listOf(project.name) + project.children.flatMap(::namesOf)
