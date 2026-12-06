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

import com.davils.kreate.KreateExtension
import com.davils.kreate.settings.local.LocalVersionGuard
import com.davils.kreate.settings.local.ciVariablesWith
import com.davils.kreate.settings.local.isContinuousIntegrationValue
import org.gradle.api.Action
import org.gradle.api.Project
import org.gradle.api.artifacts.Configuration

internal fun Project.excludeLocalVersions() {
    repositories.configureEach(ProjectRepositoryExclusion())
}

internal fun Project.guardLocalVersions(extension: KreateExtension) {
    val ciVariables = ciVariablesWith(extension.local.ciEnvironmentVariables.get())
    val ciVariable = ciVariables.firstOrNull { variable -> isEnvironmentVariableSet(variable) }
    if (ciVariable != null) guardAgainstLocalVersionsInCi(ciVariable)
}

private fun Project.isEnvironmentVariableSet(variable: String): Boolean {
    val value = providers.environmentVariable(variable).orNull
    return isContinuousIntegrationValue(value)
}

private fun Project.guardAgainstLocalVersionsInCi(ciVariable: String) {
    val guard = LocalVersionGuard(ciVariable)
    configurations.configureEach(Action<Configuration> { incoming.afterResolve(guard) })
}
