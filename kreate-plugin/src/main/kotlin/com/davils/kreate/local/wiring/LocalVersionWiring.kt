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
import com.davils.kreate.local.LocalWorkflowTaskNames
import com.davils.kreate.settings.local.LOCAL_PROPERTY
import com.davils.kreate.settings.local.LocalVersionGuard
import com.davils.kreate.settings.local.ciVariablesWith
import com.davils.kreate.settings.local.gatherLocalModeInputs
import com.davils.kreate.settings.local.isActive
import com.davils.kreate.settings.local.isContinuousIntegrationValue
import com.davils.kreate.settings.local.resolveLocalMode
import org.gradle.api.Action
import org.gradle.api.GradleException
import org.gradle.api.Project
import org.gradle.api.artifacts.Configuration
import org.gradle.api.invocation.Gradle

internal fun Project.excludeLocalVersions() {
    repositories.configureEach(ProjectRepositoryExclusion())
}

internal fun Project.guardLocalVersions(extension: KreateExtension) {
    val ciVariables = ciVariablesWith(extension.local.ciEnvironmentVariables.get())
    val ciVariable = ciVariables.firstOrNull { variable -> isEnvironmentVariableSet(variable) }
    if (ciVariable != null) guardAgainstLocalVersionsInCi(ciVariable)

    refuseVerificationWrites(ciVariables)
}

private fun Project.isEnvironmentVariableSet(variable: String): Boolean {
    val value = providers.environmentVariable(variable).orNull
    return isContinuousIntegrationValue(value)
}

private fun Project.guardAgainstLocalVersionsInCi(ciVariable: String) {
    val guard = LocalVersionGuard(ciVariable)
    configurations.configureEach(Action<Configuration> { incoming.afterResolve(guard) })
}

private fun Project.refuseVerificationWrites(ciVariables: List<String>) {
    val startParameter = gradle.rootBuild().startParameter
    val writesMetadata = startParameter.writeDependencyVerifications.isNotEmpty()
    if (!writesMetadata) return

    val inputs = gatherLocalModeInputs(providers, gradle.gradleUserHomeDir, ciVariables)
    val mode = resolveLocalMode(inputs)
    if (!mode.isActive) return

    throw GradleException(
        """
            |Refusing --write-verification-metadata while resolving from the local Maven repository.
            |
            |The checksums of local builds would be recorded into the committed
            |gradle/verification-metadata.xml. Those builds exist on this machine only, and their
            |checksums would break every pipeline and every other checkout.
            |
            |Clear the local publications first with ./gradlew ${LocalWorkflowTaskNames.CLEAN}, or run the
            |build with local mode off: -P$LOCAL_PROPERTY=false --write-verification-metadata
        """.trimMargin()
    )
}

private fun Gradle.rootBuild(): Gradle = generateSequence(this) { build -> build.parent }.last()
