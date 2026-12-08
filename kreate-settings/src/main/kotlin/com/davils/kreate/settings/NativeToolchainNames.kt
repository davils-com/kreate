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
package com.davils.kreate.settings

/**
 * The names of the Kotlin/Native toolchain repository, where both artefacts can read them.
 *
 * The settings plugin declares the repository through
 * [KreateSettingsExtension.nativeToolchainRepository], while `kreate-plugin` resolves the toolchain
 * archives from it under [GROUP].
 *
 * @since 5.8.0
 */
@InternalKreateApi
public object NativeToolchainNames {
    /**
     * The group every toolchain archive resolves under, served by the toolchain repository alone.
     *
     * @since 5.8.0
     */
    public const val GROUP: String = "kotlin-native-toolchain"

    /**
     * The name the toolchain repository is reported under.
     *
     * @since 5.8.0
     */
    public const val REPOSITORY_NAME: String = "KotlinNativeToolchain"

    /**
     * The address JetBrains serves the archives of the Kotlin/Native toolchain from.
     *
     * @since 5.8.0
     */
    public const val REPOSITORY_URL: String = "https://download.jetbrains.com/kotlin/native"

    /**
     * The extra property of every project that tells whether the settings declare the toolchain
     * repository, `true` or `false`; absent when the settings plugin is not applied.
     *
     * @since 5.8.0
     */
    public const val SETTINGS_DECLARATION_PROPERTY: String = "kreate.nativeToolchainRepository.declared"

    /**
     * The property the Kotlin Gradle plugin reads the Kotlin/Native data directory from. The settings
     * plugin sets it as an extra property of every project before the project's plugins apply, unless
     * the build sets it as a Gradle property.
     *
     * @since 5.8.0
     */
    public const val DATA_DIRECTORY_PROPERTY: String = "konan.data.dir"

    /**
     * The Kotlin/Native data directory Kreate installs the verified toolchain into, relative to the
     * Gradle user home.
     *
     * @since 5.8.0
     */
    public const val DATA_DIRECTORY: String = "kreate/konan"
}
