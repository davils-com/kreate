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

import com.davils.kreate.settings.local.escapedForMessage
import org.gradle.api.GradleException
import org.gradle.api.artifacts.ResolvableDependencies
import org.gradle.api.artifacts.component.ComponentIdentifier

internal fun selectedComponentsOf(dependencies: ResolvableDependencies): List<ComponentIdentifier> {
    val configuration = configurationOf(dependencies) ?: throw unreachableGraphFailure(dependencies.path)
    val components = try {
        val results = configuration.resolutionAccess.results
        val graph = results.value.visitedGraph
        graph.graphStructureSource.get().components()
    } catch (ignored: LinkageError) {
        throw unreachableGraphFailure(dependencies.path)
    }
    return (0 until components.count()).map { index -> components.id(index) }
}

private fun unreachableGraphFailure(configuration: String): GradleException = GradleException(
    """
        |Kreate cannot read the versions that the failed resolution of ${escapedForMessage(configuration)}
        |selected, so it cannot make sure that none of them ends in -local-SNAPSHOT.
        |
        |This Gradle version no longer keeps them where this Kreate release expects. Use a Gradle
        |version it supports.
    """.trimMargin()
)
