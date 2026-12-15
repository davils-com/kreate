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
import org.gradle.api.GradleException
import org.jetbrains.kotlin.gradle.ExperimentalKotlinGradlePluginApi
import org.jetbrains.kotlin.gradle.dsl.KotlinMultiplatformExtension
import org.jetbrains.kotlin.gradle.plugin.KotlinHierarchyBuilder
import org.jetbrains.kotlin.gradle.plugin.mpp.KotlinNativeTarget
import org.jetbrains.kotlin.konan.target.Family

internal const val POSIX_GROUP: String = "posix"

private const val NATIVE_GROUP: String = "native"

private const val LINUX_GROUP: String = "linux"

private const val APPLE_GROUP: String = "apple"

internal fun Family.isPosix(): Boolean = this == Family.LINUX || isAppleFamily

internal fun KotlinMultiplatformExtension.sharesPosix(
    sharedSourceSets: MultiplatformSharedSourceSetsExtension
): Boolean {
    if (!sharedSourceSets.posix.get()) return false

    val nativeTargets = targets.withType(KotlinNativeTarget::class.java)
    val declaresPosix = nativeTargets.any { target -> target.konanTarget.family.isPosix() }
    if (!declaresPosix) throw noPosixTargetFailure()
    return true
}

@OptIn(ExperimentalKotlinGradlePluginApi::class)
internal fun KotlinHierarchyBuilder.Root.groupPosix() {
    common {
        group(NATIVE_GROUP) {
            group(POSIX_GROUP) {
                group(LINUX_GROUP)
                group(APPLE_GROUP)
            }
        }
    }
}

private fun noPosixTargetFailure(): GradleException = GradleException(
    """
        sharedSourceSets { posix = true } asks for posixMain, the source set of the Linux and Apple
        targets, but this project declares none of them. Declare a Linux or Apple target, such as
        NativeTarget.LINUX_X64, or set posix = false.
    """.trimIndent()
)
