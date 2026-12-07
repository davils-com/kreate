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
package com.davils.kreate.assurance.wiring

import org.gradle.api.Project
import org.gradle.api.artifacts.Configuration
import org.gradle.api.artifacts.Dependency
import org.gradle.api.artifacts.result.ResolvedArtifactResult
import org.gradle.api.attributes.Category
import org.gradle.api.attributes.Usage
import org.gradle.api.provider.Provider
import java.io.File

internal const val ASSURANCE_COLLECTION: String = "kreateAssuranceProjects"

internal const val WORKSPACE_COLLECTION: String = "kreateWorkspace"

internal val MEMBER_COLLECTIONS: Set<String> = setOf(ASSURANCE_COLLECTION, WORKSPACE_COLLECTION)

internal fun Configuration.offeredTo(owner: Project, usage: String) {
    attributes.attribute(Usage.USAGE_ATTRIBUTE, owner.objects.named(Usage::class.java, usage))
    attributes.attribute(Category.CATEGORY_ATTRIBUTE, owner.objects.named(Category::class.java, usage))
}

internal fun Project.collectedFiles(name: String, usage: String, members: Provider<Set<String>>): Provider<List<File>> {
    val owner = this
    val collected = configurations.resolvable(name) {
        isTransitive = false
        offeredTo(owner, usage)
    }
    val others = members.map { paths -> paths.filter { member -> member != owner.path } }
    val projectDependencies = others.map { paths -> paths.map { member -> owner.projectDependency(member) } }
    collected.configure { dependencies.addAllLater(projectDependencies) }
    return collected.flatMap { configuration -> configuration.filesOffered(usage) }
}

private fun Configuration.filesOffered(usage: String): Provider<List<File>> {
    val view = incoming.artifactView { lenient(true) }
    val offered = view.artifacts.resolvedArtifacts.map { artifacts ->
        artifacts.filter { artifact -> artifact.usage() == usage }
    }
    return offered.map { artifacts -> artifacts.map { artifact -> artifact.file } }
}

private fun ResolvedArtifactResult.usage(): String? {
    val attributes = variant.attributes
    val usage = Usage.USAGE_ATTRIBUTE.name
    val key = attributes.keySet().firstOrNull { attribute -> attribute.name == usage } ?: return null
    return attributes.getAttribute(key)?.toString()
}

private fun Project.projectDependency(member: String): Dependency = dependencies.project(mapOf("path" to member))
