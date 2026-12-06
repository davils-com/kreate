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
import org.gradle.api.artifacts.repositories.ArtifactRepository
import org.gradle.api.internal.artifacts.ConfigurationResolver
import org.gradle.api.internal.artifacts.configurations.ConfigurationInternal
import java.lang.reflect.InaccessibleObjectException

private const val CONFIGURATION_FIELD: String = "configuration"

private const val RESOLVER_FIELD: String = "resolver"

internal fun repositoriesOf(dependencies: ResolvableDependencies): List<ArtifactRepository> {
    val resolver = resolverOf(dependencies) ?: throw unreachableRepositoriesFailure(dependencies.path)
    val repositories = resolver.allRepositories.map { repository -> repository as? ArtifactRepository }
    return repositories.map { repository -> repository ?: throw unreachableRepositoriesFailure(dependencies.path) }
}

internal fun configurationOf(dependencies: ResolvableDependencies): ConfigurationInternal? =
    reflected { fieldOf(dependencies, CONFIGURATION_FIELD) as? ConfigurationInternal }

private fun resolverOf(dependencies: ResolvableDependencies): ConfigurationResolver? = reflected {
    val configuration = fieldOf(dependencies, CONFIGURATION_FIELD)
    configuration?.let { owner -> fieldOf(owner, RESOLVER_FIELD) } as? ConfigurationResolver
}

private fun <T : Any> reflected(read: () -> T?): T? = try {
    read()
} catch (ignored: InaccessibleObjectException) {
    null
} catch (ignored: IllegalAccessException) {
    null
} catch (ignored: SecurityException) {
    null
}

private fun fieldOf(target: Any, name: String): Any? {
    val types = generateSequence<Class<*>>(target.javaClass) { type -> type.superclass }
    val field = types.firstNotNullOfOrNull { type -> type.declaredFields.firstOrNull { field -> field.name == name } }
    field?.isAccessible = true
    return field?.get(target)
}

private fun unreachableRepositoriesFailure(configuration: String): GradleException = GradleException(
    """
        |Kreate cannot reach the repositories that resolve ${escapedForMessage(configuration)}, so it
        |cannot make sure that none of them serves a version ending in -local-SNAPSHOT.
        |
        |This Gradle version no longer keeps them where this Kreate release expects. Use a Gradle
        |version it supports.
    """.trimMargin()
)
