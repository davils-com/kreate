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

import com.davils.kreate.platform.MultiplatformSharedSourceSetsExtension
import org.jetbrains.kotlin.gradle.ExperimentalKotlinGradlePluginApi
import org.jetbrains.kotlin.gradle.dsl.KotlinMultiplatformExtension
import org.jetbrains.kotlin.gradle.plugin.KotlinHierarchyBuilder
import org.jetbrains.kotlin.gradle.plugin.KotlinHierarchyTemplate
import org.jetbrains.kotlin.gradle.plugin.mpp.KotlinNativeTarget
import org.jetbrains.kotlin.gradle.targets.jvm.KotlinJvmTarget

internal const val JVM_AND_NATIVE_GROUP: String = "jvmAndNative"

private const val NATIVE_GROUP: String = "native"

internal fun KotlinMultiplatformExtension.sharesJvmAndNative(
    sharedSourceSets: MultiplatformSharedSourceSetsExtension
): Boolean {
    if (!sharedSourceSets.jvmAndNative.get()) return false

    val declaresJvm = targets.any { target -> target is KotlinJvmTarget }
    val declaresNative = targets.any { target -> target is KotlinNativeTarget }
    return declaresJvm && declaresNative
}

@OptIn(ExperimentalKotlinGradlePluginApi::class)
internal fun KotlinMultiplatformExtension.applyJvmAndNativeHierarchy(
    sharedSourceSets: MultiplatformSharedSourceSetsExtension
) {
    if (!sharesJvmAndNative(sharedSourceSets)) return
    applyHierarchyTemplate(KotlinHierarchyTemplate.default) { groupJvmAndNative() }
}

@OptIn(ExperimentalKotlinGradlePluginApi::class)
internal fun KotlinHierarchyBuilder.Root.groupJvmAndNative() {
    common {
        group(JVM_AND_NATIVE_GROUP) {
            withJvm()
            group(NATIVE_GROUP)
        }
    }
}
