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

import org.gradle.api.Project
import org.gradle.api.attributes.java.TargetJvmVersion
import org.gradle.api.provider.Provider
import org.jetbrains.kotlin.gradle.dsl.KotlinMultiplatformExtension
import org.jetbrains.kotlin.gradle.targets.jvm.KotlinJvmTarget

internal const val PUBLISHED_CONFIGURATION_SUFFIX: String = "-published"

internal fun Project.declareTargetJvmVersion(kotlin: KotlinMultiplatformExtension, version: Provider<Int>) {
    val jvmTargets = kotlin.targets.withType(KotlinJvmTarget::class.java)
    jvmTargets.configureEach { declareTargetJvmVersionOf(this, version) }
}

internal fun elementsConfigurationNamesOf(target: KotlinJvmTarget): Set<String> {
    val elements = listOf(target.apiElementsConfigurationName, target.runtimeElementsConfigurationName)
    val published = elements.map { name -> "$name$PUBLISHED_CONFIGURATION_SUFFIX" }
    return (elements + published).toSet()
}

private fun Project.declareTargetJvmVersionOf(target: KotlinJvmTarget, version: Provider<Int>) {
    val names = elementsConfigurationNamesOf(target)
    val elements = configurations.named { name -> name in names }
    elements.configureEach { attributes.attributeProvider(TargetJvmVersion.TARGET_JVM_VERSION_ATTRIBUTE, version) }
}
