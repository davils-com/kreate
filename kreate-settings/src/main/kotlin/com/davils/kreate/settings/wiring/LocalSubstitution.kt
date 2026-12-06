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
import org.gradle.api.Action
import org.gradle.api.artifacts.DependencyResolveDetails
import java.io.Serializable

internal const val LOCAL_BUILD_REASON: String = "resolved from a local build"

private const val COORDINATE_SEPARATOR: Char = ':'

internal class LocalSubstitution(
    private val substitutions: HashMap<String, String>,
    private val stateWrite: LocalStateWrite?
) : Action<DependencyResolveDetails>, Serializable {
    override fun execute(details: DependencyResolveDetails) {
        val requested = details.requested
        val coordinate = "${requested.group}$COORDINATE_SEPARATOR${requested.name}"
        val substituted = substitutions[coordinate]
        val version = substituted ?: requested.version?.takeIf(::isLocalVersion) ?: return

        val write = stateWrite
        if (write != null) throw stateWriteRefusal(write, listOf("$coordinate$COORDINATE_SEPARATOR$version"))
        if (substituted == null) return

        details.useVersion(substituted)
        details.because(LOCAL_BUILD_REASON)
    }

    private companion object {
        private const val serialVersionUID: Long = 1L
    }
}
