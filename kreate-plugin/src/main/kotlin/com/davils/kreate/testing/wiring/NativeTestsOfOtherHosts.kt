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

package com.davils.kreate.testing.wiring

import com.davils.kreate.host.HostPlatform
import com.davils.kreate.host.OperatingSystem
import org.gradle.api.Project
import org.gradle.api.Task
import org.jetbrains.kotlin.gradle.dsl.KotlinMultiplatformExtension
import org.jetbrains.kotlin.gradle.plugin.ExecutionTaskHolder
import org.jetbrains.kotlin.gradle.plugin.KotlinCompilation
import org.jetbrains.kotlin.gradle.plugin.mpp.KotlinNativeCompilation
import org.jetbrains.kotlin.gradle.plugin.mpp.KotlinNativeTarget
import org.jetbrains.kotlin.gradle.plugin.mpp.KotlinNativeTargetWithTests
import org.jetbrains.kotlin.gradle.plugin.mpp.TestExecutable
import org.jetbrains.kotlin.konan.target.Family

private const val COMPILE_TASK_PREFIX: String = "compile"

private const val SYMBOL_PROCESSING_TASK_PREFIX: String = "ksp"

private val SYSTEM_OF_FAMILY: Map<Family, OperatingSystem> = mapOf(
    Family.LINUX to OperatingSystem.LINUX,
    Family.MINGW to OperatingSystem.WINDOWS,
    Family.OSX to OperatingSystem.MACOS
)

internal fun KotlinMultiplatformExtension.skipNativeTestsOfOtherHosts(
    host: HostPlatform,
    compilesTests: Boolean
) {
    val hostSystem = host.operatingSystemOrNull() ?: return
    val nativeTargets = targets.withType(KotlinNativeTarget::class.java)
    nativeTargets.configureEach { skipTestsUnlessRunnableOn(this, hostSystem, compilesTests) }
}

internal fun Family.cannotRunOn(hostSystem: OperatingSystem): Boolean {
    val system = SYSTEM_OF_FAMILY[this] ?: return false
    return system != hostSystem
}

internal fun symbolProcessingTaskNameOf(compileTaskName: String): String =
    "$SYMBOL_PROCESSING_TASK_PREFIX${compileTaskName.removePrefix(COMPILE_TASK_PREFIX)}"

private fun skipTestsUnlessRunnableOn(
    target: KotlinNativeTarget,
    hostSystem: OperatingSystem,
    compilesTests: Boolean
) {
    val family = target.konanTarget.family
    if (!family.cannotRunOn(hostSystem)) return

    val testExecutables = target.binaries.withType(TestExecutable::class.java)
    testExecutables.configureEach { linkTaskProvider.configure { disable() } }
    if (!compilesTests) skipTestCompilations(target)
    val targetWithTests = target as? KotlinNativeTargetWithTests<*> ?: return
    targetWithTests.testRuns.configureEach { skipRun(this) }
}

private fun skipTestCompilations(target: KotlinNativeTarget) {
    val project = target.project
    val testCompilations = target.compilations.matching { compilation -> compilation.isTest() }
    testCompilations.configureEach { skipCompilation(project, this) }
}

private fun KotlinNativeCompilation.isTest(): Boolean = name != KotlinCompilation.MAIN_COMPILATION_NAME

private fun skipCompilation(project: Project, compilation: KotlinNativeCompilation) {
    val compileTask = compilation.compileTaskProvider
    compileTask.configure { disable() }
    project.disableTaskNamed(symbolProcessingTaskNameOf(compileTask.name))
    compilation.cinterops.configureEach { project.disableTaskNamed(interopProcessingTaskName) }
}

private fun Project.disableTaskNamed(taskName: String) {
    val matching = tasks.named { name -> name == taskName }
    matching.configureEach { disable() }
}

private fun skipRun(testRun: Any) {
    val holder = testRun as? ExecutionTaskHolder<*> ?: return
    holder.executionTask.configure { disable() }
}

private fun Task.disable() {
    enabled = false
}
