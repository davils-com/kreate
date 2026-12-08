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
package com.davils.kreate.toolchain

/**
 * The names of the tasks that install and guard the verified Kotlin/Native toolchain.
 *
 * Kreate registers them in every project with a Kotlin/Native target.
 *
 * @since 5.8.0
 */
public object ToolchainTaskNames {
    /**
     * Extracts the toolchain archives that Gradle resolved and verified into the Kotlin/Native data
     * directory, before the Kotlin plugin prepares its distribution.
     *
     * @since 5.8.0
     */
    public const val INSTALL: String = "kreateNativeToolchainInstall"

    /**
     * Fails the build when the Kotlin/Native compiler downloaded anything itself, past dependency
     * verification.
     *
     * @since 5.8.0
     */
    public const val GUARD: String = "kreateNativeToolchainGuard"

    /**
     * Runs after the native compile, link and cinterop tasks and fails the build when the
     * Kotlin/Native compiler downloaded anything itself while they ran.
     *
     * @since 5.8.0
     */
    public const val AUDIT: String = "kreateNativeToolchainAudit"
}
