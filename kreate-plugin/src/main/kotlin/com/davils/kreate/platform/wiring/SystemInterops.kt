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

package com.davils.kreate.platform.wiring

import com.davils.kreate.cinterop.task.SystemInteropDefinition
import com.davils.kreate.platform.MultiplatformExtension
import com.davils.kreate.platform.NativeTarget
import com.davils.kreate.platform.SystemInteropSpec
import org.gradle.api.GradleException
import org.gradle.api.Project
import org.gradle.api.file.RegularFile
import org.gradle.api.provider.Provider
import org.gradle.api.tasks.TaskProvider
import org.jetbrains.kotlin.gradle.dsl.KotlinMultiplatformExtension
import org.jetbrains.kotlin.gradle.plugin.KotlinCompilation
import org.jetbrains.kotlin.gradle.plugin.mpp.KotlinNativeTarget
import org.jetbrains.kotlin.konan.target.KonanTarget

internal const val CINTEROP_COMMONIZATION_PROPERTY: String = "kotlin.mpp.enableCInteropCommonization"

internal const val SYSTEM_INTEROP_TASK_PREFIX: String = "kreateSystemInterop"

private const val DEFINITION_DIRECTORY: String = "kreate/system-interop"

private const val INTEROP_PACKAGE: String = "interop"

private const val ENABLED: String = "true"

private val INTEROP_NAME: Regex = Regex("[A-Za-z][A-Za-z0-9]*")

private val PACKAGE_UNSAFE: Regex = Regex("[^A-Za-z0-9_.]")

private val NATIVE_TARGET_OF: Map<KonanTarget, NativeTarget> = mapOf(
    KonanTarget.LINUX_X64 to NativeTarget.LINUX_X64,
    KonanTarget.MACOS_ARM64 to NativeTarget.MACOS_ARM64,
    KonanTarget.MINGW_X64 to NativeTarget.MINGW_X64
)

internal fun Project.registerSystemInterops(
    kotlin: KotlinMultiplatformExtension,
    multiplatform: MultiplatformExtension
) {
    val interops = multiplatform.systemInterops.toList()
    interops.forEach { spec -> registerSystemInterop(kotlin, spec) }
}

internal fun systemInteropTaskName(name: String): String =
    "$SYSTEM_INTEROP_TASK_PREFIX${name.replaceFirstChar { first -> first.uppercaseChar() }}"

internal fun defaultInteropPackage(group: String, name: String): String {
    val prefix = PACKAGE_UNSAFE.replace(group.lowercase(), "_")
    val segments = listOf(prefix, INTEROP_PACKAGE, name.lowercase()).filter { segment -> segment.isNotEmpty() }
    return segments.joinToString(".")
}

private fun Project.registerSystemInterop(kotlin: KotlinMultiplatformExtension, spec: SystemInteropSpec) {
    val targets = boundTargetsOf(kotlin, spec)
    val failure = failureOf(spec, targets)
    if (failure != null) throw failure

    val task = registerDefinition(spec)
    val definition = task.flatMap { definitionTask -> definitionTask.definitionFile }
    targets.forEach { target -> bind(target, spec.name, definition) }
}

private fun boundTargetsOf(kotlin: KotlinMultiplatformExtension, spec: SystemInteropSpec): List<KotlinNativeTarget> {
    val nativeTargets = kotlin.targets.withType(KotlinNativeTarget::class.java).toList()
    val requested = spec.targets.get()
    if (requested.isEmpty()) return nativeTargets.filter { target -> target.konanTarget.family.isPosix() }
    return nativeTargets.filter { target -> NATIVE_TARGET_OF[target.konanTarget] in requested }
}

private fun Project.failureOf(spec: SystemInteropSpec, targets: List<KotlinNativeTarget>): GradleException? {
    val commonized = providers.gradleProperty(CINTEROP_COMMONIZATION_PROPERTY).orNull == ENABLED
    return invalidNameFailure(spec)
        ?: noHeadersFailure(spec)
        ?: noTargetFailure(spec, targets)
        ?: undeclaredFailure(spec, targets)
        ?: commonizationFailure(spec, targets, commonized)
}

private fun invalidNameFailure(spec: SystemInteropSpec): GradleException? {
    if (INTEROP_NAME.matches(spec.name)) return null
    return GradleException(
        "The system interop '${spec.name}' needs a name of letters and digits that starts with a letter, " +
            "because it names its task, its definition file and its cinterop."
    )
}

private fun noHeadersFailure(spec: SystemInteropSpec): GradleException? {
    if (spec.headers.get().isNotEmpty()) return null
    return GradleException(
        "The system interop '${spec.name}' names no header. Add the system headers to bind, " +
            "such as headers.add(\"spawn.h\")."
    )
}

private fun noTargetFailure(spec: SystemInteropSpec, targets: List<KotlinNativeTarget>): GradleException? {
    if (targets.isNotEmpty()) return null
    return GradleException(
        "The system interop '${spec.name}' has no target to bind for. Without targets it binds every " +
            "declared Linux and Apple target; declare one, such as NativeTarget.LINUX_X64."
    )
}

private fun undeclaredFailure(spec: SystemInteropSpec, targets: List<KotlinNativeTarget>): GradleException? {
    val bound = targets.mapNotNull { target -> NATIVE_TARGET_OF[target.konanTarget] }.toSet()
    val undeclared = spec.targets.get() - bound
    if (undeclared.isEmpty()) return null
    return GradleException(
        "The system interop '${spec.name}' asks for ${undeclared.sorted().joinToString()}, which this " +
            "project does not declare. Declare the target or remove it from targets."
    )
}

private fun commonizationFailure(
    spec: SystemInteropSpec,
    targets: List<KotlinNativeTarget>,
    commonized: Boolean
): GradleException? {
    if (commonized || targets.size < 2) return null
    val names = targets.joinToString { target -> target.name }
    return GradleException(
        """
            The system interop '${spec.name}' is bound for $names, and a source set they share, such as
            posixMain or nativeMain, only sees its declarations once the Kotlin plugin commonizes it.
            Add this line to gradle.properties:

                $CINTEROP_COMMONIZATION_PROPERTY=true
        """.trimIndent()
    )
}

private fun Project.registerDefinition(spec: SystemInteropSpec): TaskProvider<SystemInteropDefinition> {
    val name = spec.name
    val headerFilter = spec.headerFilter.zip(spec.headers) { filter, headers -> filter.ifEmpty { headers } }
    val defaultPackage = provider { defaultInteropPackage(group.toString(), name) }
    val file = layout.buildDirectory.file("$DEFINITION_DIRECTORY/$name.def")

    return tasks.register(systemInteropTaskName(name), SystemInteropDefinition::class.java) {
        headers.set(spec.headers)
        this.headerFilter.set(headerFilter)
        packageName.set(spec.packageName.orElse(defaultPackage))
        compilerOptions.set(spec.compilerOptions)
        definitionFile.set(file)
    }
}

private fun bind(target: KotlinNativeTarget, name: String, definition: Provider<RegularFile>) {
    val main = target.compilations.getByName(KotlinCompilation.MAIN_COMPILATION_NAME)
    main.cinterops.create(name) { definitionFile.set(definition) }
}
