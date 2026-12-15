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

package com.davils.kreate.locking.wiring

import com.davils.kreate.KreateExtension
import com.davils.kreate.assurance.wiring.ASSURANCE_COLLECTION
import com.davils.kreate.assurance.wiring.MEMBER_COLLECTIONS
import com.davils.kreate.locking.DependencyLockingTaskNames
import com.davils.kreate.task.KreateTaskGroup
import com.davils.kreate.testing.suite.enabledSuites
import com.davils.kreate.testing.suite.lowerCamelCaseName
import com.davils.kreate.toolchain.wiring.nativeToolchainConfigurations
import org.gradle.api.GradleException
import org.gradle.api.Project
import org.gradle.api.artifacts.Configuration
import org.gradle.api.artifacts.dsl.LockMode
import org.gradle.api.artifacts.result.UnresolvedDependencyResult
import org.jetbrains.kotlin.gradle.dsl.KotlinMultiplatformExtension
import org.jetbrains.kotlin.gradle.plugin.KotlinCompilation
import org.jetbrains.kotlin.gradle.plugin.KotlinTarget
import org.jetbrains.kotlin.gradle.plugin.mpp.KotlinNativeTarget

private const val COMPILE_CLASSPATH_SUFFIX = "CompileClasspath"
private const val RUNTIME_CLASSPATH_SUFFIX = "RuntimeClasspath"

internal fun Project.initializeDependencyLocking(extension: KreateExtension) {
    val lockingExtension = extension.project.dependencyLocking
    if (!lockingExtension.enabled.get()) return

    if (lockingExtension.strict.get()) {
        dependencyLocking.lockMode.set(LockMode.STRICT)
    }

    val lockedClasspaths = buildSet {
        addAll(lockingExtension.lockedClasspaths.get())
        addAll(multiplatformClasspaths())
        addAll(testSuiteClasspaths(extension))
    }

    if (lockingExtension.lockAllConfigurations.get()) {
        lockEveryConfiguration()
        return
    }

    lockClasspaths(lockedClasspaths)
}

private fun Project.lockEveryConfiguration() {
    dependencyLocking.lockAllConfigurations()
    configurations.matching { it.name == ASSURANCE_COLLECTION }.configureEach {
        resolutionStrategy.deactivateDependencyLocking()
    }
    unlockCommonizedCInterops()
    registerResolveAndLockAll { configurationName -> configurationName !in MEMBER_COLLECTIONS }
}

private fun Project.lockClasspaths(lockedClasspaths: Set<String>) {
    configurations.matching { it.name in lockedClasspaths }.configureEach {
        resolutionStrategy.activateDependencyLocking()
    }
    registerResolveAndLockAll { configurationName -> configurationName in lockedClasspaths }
}

internal fun Project.multiplatformClasspaths(): Set<String> {
    val multiplatform = extensions.findByType(KotlinMultiplatformExtension::class.java) ?: return emptySet()

    val classpaths = multiplatform.targets.flatMapTo(mutableSetOf()) { target -> classpathsOfTarget(target) }
    return classpaths + nativeToolchainConfigurations()
}

private fun classpathsOfTarget(target: KotlinTarget): List<String> {
    if (target is KotlinNativeTarget) return nativeClasspathsOf(target)
    return classpathsOf(target.name)
}

private fun nativeClasspathsOf(target: KotlinNativeTarget): List<String> {
    val lockedCompilations = setOf(KotlinCompilation.MAIN_COMPILATION_NAME, KotlinCompilation.TEST_COMPILATION_NAME)
    val compilations = target.compilations.filter { compilation -> compilation.name in lockedCompilations }
    return compilations.flatMap { compilation ->
        listOfNotNull(compilation.compileDependencyConfigurationName, compilation.runtimeDependencyConfigurationName)
    }
}

private fun Project.testSuiteClasspaths(extension: KreateExtension): Set<String> {
    val tests = extension.project.tests
    if (!tests.enabled.get()) return emptySet()

    val multiplatform = extensions.findByType(KotlinMultiplatformExtension::class.java)

    return tests.enabledSuites().flatMapTo(mutableSetOf()) { suite ->
        val sourceSetName = suite.sourceSetName.get()
        val prefixes = multiplatform
            ?.targets
            ?.map { target -> lowerCamelCaseName(target.name, sourceSetName) }
            ?: listOf(sourceSetName)

        prefixes.flatMap { prefix -> classpathsOf(prefix) }
    }
}

private fun classpathsOf(prefix: String): List<String> =
    listOf("$prefix$COMPILE_CLASSPATH_SUFFIX", "$prefix$RUNTIME_CLASSPATH_SUFFIX")

private fun Project.registerResolveAndLockAll(isLocked: (String) -> Boolean) {
    val isWriteDependencyLocks = gradle.startParameter.isWriteDependencyLocks

    tasks.register(DependencyLockingTaskNames.RESOLVE_AND_LOCK_ALL) {
        description = "Resolves the locked classpaths so that --write-locks records every one of them."
        group = KreateTaskGroup.LOCKING.label

        notCompatibleWithConfigurationCache("Resolves configurations at execution time.")

        doFirst {
            check(isWriteDependencyLocks) {
                "${DependencyLockingTaskNames.RESOLVE_AND_LOCK_ALL} only makes sense with " +
                    "--write-locks: ./gradlew ${DependencyLockingTaskNames.RESOLVE_AND_LOCK_ALL} " +
                    "--write-locks"
            }
        }

        doLast {
            val resolvable = project.resolvableConfigurations()
            val locked = resolvable.filter { configuration -> isLocked(configuration.name) }
            val collections = resolvable.filter { configuration -> configuration.name in MEMBER_COLLECTIONS }

            locked.forEach(::requireResolved)
            collections.forEach(::resolveCollection)
            logger.lifecycle(
                "Resolved ${locked.size} locked configuration(s): ${locked.joinToString { it.name }}"
            )
        }
    }
}

internal fun Project.resolvableConfigurations(): List<Configuration> {
    val resolvable = configurations.filter { configuration -> configuration.isCanBeResolved }
    return resolvable.filterNot { configuration -> configuration.isCommonizedCInterop() }
}

private fun resolveCollection(configuration: Configuration) {
    configuration.incoming.resolutionResult.rootComponent.get()
}

private fun requireResolved(configuration: Configuration) {
    val dependencies = configuration.incoming.resolutionResult.allDependencies
    val failed = dependencies.filterIsInstance<UnresolvedDependencyResult>()
    val unresolved = failed.firstOrNull() ?: return

    throw GradleException(
        "Could not resolve a dependency of ${configuration.name}, so --write-locks records nothing for it.",
        unresolved.failure
    )
}
