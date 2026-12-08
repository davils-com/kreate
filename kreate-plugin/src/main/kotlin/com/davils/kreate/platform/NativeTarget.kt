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

package com.davils.kreate.platform

/**
 * A Kotlin/Native target Kreate declares on a Kotlin Multiplatform project.
 *
 * A native target compiles on every host, but its tests run only on a host of the same operating
 * system, and `macosArm64` links only where Xcode is installed. Every project with a native target
 * gets the Kotlin/Native toolchain that Gradle resolved and verified, which needs the repository of
 * `kreateSettings.nativeToolchainRepository(this)` in the settings.
 *
 * @since 5.8.0
 */
public enum class NativeTarget {
    /**
     * Linux on x86_64, declared as `linuxX64()`.
     *
     * @since 5.8.0
     */
    LINUX_X64,

    /**
     * macOS on Apple silicon, declared as `macosArm64()`.
     *
     * @since 5.8.0
     */
    MACOS_ARM64,

    /**
     * Windows on x86_64 through MinGW, declared as `mingwX64()`.
     *
     * @since 5.8.0
     */
    MINGW_X64
}
