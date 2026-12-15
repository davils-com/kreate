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

import com.davils.kreate.settings.local.isLocalVersion
import com.davils.kreate.settings.local.isOlderThanDeclared
import org.gradle.api.Action
import org.gradle.api.artifacts.DependencySubstitution
import org.gradle.api.artifacts.DependencySubstitutions
import org.gradle.api.artifacts.component.ModuleComponentSelector

internal const val LOCAL_BUILD_REASON: String = "resolved from a local build"

private const val COORDINATE_SEPARATOR: Char = ':'

private const val UNNAMED_BUILD: String = "build"

internal class LocalSubstitution(
    private val substitutions: Map<String, String>,
    private val stateWrite: LocalStateWrite?,
    private val selectors: DependencySubstitutions,
    private val downgrades: LocalDowngradeReport = LocalDowngradeReport(UNNAMED_BUILD)
) : Action<DependencySubstitution> {
    override fun execute(substitution: DependencySubstitution) {
        val requested = substitution.requested as? ModuleComponentSelector ?: return
        val coordinate = "${requested.group}$COORDINATE_SEPARATOR${requested.module}"
        val substituted = currentLocalVersionOf(coordinate, requested.version)
        val version = substituted ?: requested.version.takeIf(::isLocalVersion) ?: return

        val write = stateWrite
        if (write != null) throw stateWriteRefusal(write, listOf("$coordinate$COORDINATE_SEPARATOR$version"))
        if (substituted == null) return

        val module = selectors.module("$coordinate$COORDINATE_SEPARATOR$substituted")
        val target = selectors.variant(module, RequestedVariant(requested))
        substitution.useTarget(target, LOCAL_BUILD_REASON)
    }

    private fun currentLocalVersionOf(coordinate: String, declaredVersion: String): String? {
        val local = substitutions[coordinate] ?: return null
        val isOlder = isOlderThanDeclared(local, declaredVersion)
        if (isOlder) downgrades.skip(coordinate, local, declaredVersion)
        return local.takeUnless { isOlder }
    }
}
