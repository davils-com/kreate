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

import com.davils.kreate.gradle.GradlePluginId
import org.gradle.api.Project
import org.gradle.kotlin.dsl.getByType
import org.gradle.kotlin.dsl.withType
import org.jetbrains.kotlin.gradle.dsl.KotlinMultiplatformExtension
import org.jetbrains.kotlin.gradle.plugin.KotlinCompilation
import org.jetbrains.kotlin.gradle.plugin.KotlinTarget
import org.jetbrains.kotlin.gradle.plugin.mpp.KotlinNativeTarget

private const val KSP_PREFIX: String = "ksp"

private const val COMPILE_PREFIX: String = "compile"

private const val PROCESSOR_CLASSPATH_SUFFIX: String = "ProcessorClasspath"

private const val KOTEST_PROCESSOR: String = "io.kotest:kotest-framework-symbol-processor"

internal fun Project.applySymbolProcessingForNative() {
    val kotlin = extensions.getByType<KotlinMultiplatformExtension>()
    val nativeTargets = kotlin.targets.withType<KotlinNativeTarget>()
    nativeTargets.all { project.pluginManager.apply(GradlePluginId.KSP) }
}

internal fun Project.feedSymbolProcessorsOfTests(target: KotlinTarget) {
    val test = target.compilations.getByName(KotlinCompilation.TEST_COMPILATION_NAME)
    val processingTask = test.compileKotlinTaskName.replaceFirst(COMPILE_PREFIX, KSP_PREFIX)
    val processorClasspath = configurations.findByName(processingTask + PROCESSOR_CLASSPATH_SUFFIX) ?: return
    val declared = configurations.findByName(processorsDeclaredFor(test)) ?: return
    processorClasspath.extendsFrom(declared)
}

internal fun Project.declareKotestProcessorOfTests(target: KotlinTarget, kotestVersion: String) {
    if (target !is KotlinNativeTarget) return
    val test = target.compilations.getByName(KotlinCompilation.TEST_COMPILATION_NAME)
    dependencies.add(processorsDeclaredFor(test), "$KOTEST_PROCESSOR:$kotestVersion")
}

private fun processorsDeclaredFor(compilation: KotlinCompilation<*>): String {
    val sourceSetName = compilation.defaultSourceSet.name
    return KSP_PREFIX + sourceSetName.replaceFirstChar(Char::uppercaseChar)
}
