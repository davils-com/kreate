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
import org.gradle.api.artifacts.Configuration
import org.gradle.api.artifacts.ProjectDependency
import org.gradle.api.artifacts.ResolvableDependencies

private const val ENTRY_SEPARATOR: Char = '='

private const val CONFIGURATION_SEPARATOR: Char = ','

private const val COMMENT_PREFIX: Char = '#'

private const val COORDINATE_SEPARATOR: Char = ':'

private const val COORDINATE_PARTS: Int = 3

internal class LocalLockRelease(
    private val configuration: Configuration,
    private val modules: Set<String>,
    private val lockFile: () -> String?
) : Action<ResolvableDependencies> {
    override fun execute(dependencies: ResolvableDependencies) {
        if (!involvesLocalBuild()) return

        configuration.resolutionStrategy.deactivateDependencyLocking()
    }

    private fun involvesLocalBuild(): Boolean {
        val external = configuration.allDependencies.filterNot { dependency -> dependency is ProjectDependency }
        val declared = external.map { dependency -> "${dependency.group}:${dependency.name}" }
        val constrained = configuration.allDependencyConstraints.map { constraint -> constraint.module.toString() }
        if ((declared + constrained).any { module -> module in modules }) return true

        val locked = lockedModulesOf(lockFile(), configuration.name)
        return locked.any { module -> module in modules }
    }
}

internal fun lockedModulesOf(lockFile: String?, configuration: String): Set<String> {
    val lines = lockFile?.lines().orEmpty()
    val entries = lines.filterNot { line -> line.isBlank() || line.startsWith(COMMENT_PREFIX) }
    val locked = entries.filter { entry -> configuration in configurationsOf(entry) }
    return locked.mapNotNull(::moduleOf).toSet()
}

private fun configurationsOf(entry: String): List<String> {
    val names = entry.substringAfter(ENTRY_SEPARATOR, "")
    return names.split(CONFIGURATION_SEPARATOR).map { name -> name.trim() }
}

private fun moduleOf(entry: String): String? {
    val parts = entry.substringBefore(ENTRY_SEPARATOR).split(COORDINATE_SEPARATOR)
    if (parts.size != COORDINATE_PARTS) return null

    return "${parts[0]}$COORDINATE_SEPARATOR${parts[1]}"
}
