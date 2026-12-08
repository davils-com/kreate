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

internal fun Project.applySymbolProcessingForNative() {
    val kotlin = extensions.getByType<KotlinMultiplatformExtension>()
    val nativeTargets = kotlin.targets.withType<KotlinNativeTarget>()
    nativeTargets.all { project.pluginManager.apply(GradlePluginId.KSP) }
}

internal fun Project.feedSymbolProcessorsOfTests(target: KotlinTarget) {
    val test = target.compilations.getByName(KotlinCompilation.TEST_COMPILATION_NAME)
    val processingTask = test.compileKotlinTaskName.replaceFirst(COMPILE_PREFIX, KSP_PREFIX)
    val processorClasspath = configurations.findByName(processingTask + PROCESSOR_CLASSPATH_SUFFIX) ?: return
    val sourceSetName = test.defaultSourceSet.name
    val declaredName = KSP_PREFIX + sourceSetName.replaceFirstChar(Char::uppercaseChar)
    val declared = configurations.findByName(declaredName) ?: return
    processorClasspath.extendsFrom(declared)
}
