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

import com.davils.kreate.cinterop.CInteropExtension
import org.gradle.api.Action
import org.gradle.api.NamedDomainObjectContainer
import org.gradle.api.provider.MapProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.Nested
import javax.inject.Inject

/**
 * Extension for configuring Kotlin Multiplatform settings.
 *
 * This extension provides the targets Kreate declares, the source sets it shares between them, where
 * the Kotlin plugin finds the tools of its JavaScript and Wasm targets, and nested configuration for
 * C-interop.
 *
 * @since 1.0.0
 */
public abstract class MultiplatformExtension @Inject constructor() {
    /**
     * Configuration for C-interop.
     * @since 1.0.0
     */
    @get:Nested
    public abstract val cInterop: CInteropExtension

    /**
     * The targets Kreate declares on the project.
     *
     * @since 5.1.0
     */
    @get:Nested
    public abstract val targets: MultiplatformTargetsExtension

    /**
     * The source sets Kreate adds to the hierarchy of the project, shared by several targets.
     *
     * @since 5.10.0
     */
    @get:Nested
    public abstract val sharedSourceSets: MultiplatformSharedSourceSetsExtension

    /**
     * The system interops of the project: cinterop definitions that bind C functions of the operating
     * system from its headers, without a library to link. Empty by default.
     *
     * @see SystemInteropSpec
     * @since 5.12.0
     */
    public abstract val systemInterops: NamedDomainObjectContainer<SystemInteropSpec>

    /**
     * Whether Node.js and Yarn for the JavaScript and Wasm targets come from the repositories of the
     * settings. Defaults to `false`.
     *
     * The Kotlin plugin adds a repository for each of them to the project, which a build with
     * `RepositoriesMode.FAIL_ON_PROJECT_REPOS` refuses. When this is `true`, Kreate stops the Kotlin
     * plugin from adding them, and the settings declare Ivy repositories that serve the modules
     * `org.nodejs:node` and `com.yarnpkg:yarn`. The root project of a multi-project build sets it as
     * well, because the Kotlin plugin installs the packages of every project there.
     *
     * @since 5.1.0
     */
    public abstract val toolsFromSettingsRepositories: Property<Boolean>

    /**
     * Versions that npm packages of the JavaScript and Wasm toolchain resolve to, by package name,
     * such as `"serialize-javascript" to "7.1.3"`. Empty by default.
     *
     * The Kotlin plugin installs the packages its test runner needs, Mocha among them, through Yarn
     * and records them in `kotlin-js-store/yarn.lock` and `kotlin-js-store/wasm/yarn.lock`. When a
     * scan finds a vulnerability in one of them, an entry here becomes a Yarn resolution of the
     * JavaScript and of the Wasm toolchain and pins the fixed version, even outside the range the
     * package that depends on it asks for. Kreate does not check that the pinned version still works
     * with that package; the tests that run on JavaScript and Wasm do. The Kotlin plugin installs the
     * packages of every project in the root project, so the root project of a multi-project build sets
     * the same entries.
     *
     * @since 5.2.0
     */
    public abstract val npmResolutions: MapProperty<String, String>

    /**
     * Configures the targets Kreate declares, and declares them right away on a project with the
     * Kotlin Multiplatform plugin.
     *
     * @param action The configuration action.
     * @since 5.1.0
     */
    public fun targets(action: Action<MultiplatformTargetsExtension>) {
        action.execute(targets)
        targets.declareNow()
    }

    /**
     * Configures the source sets Kreate adds to the hierarchy of the project.
     *
     * @param action The configuration action.
     * @since 5.10.0
     */
    public fun sharedSourceSets(action: Action<MultiplatformSharedSourceSetsExtension>) {
        action.execute(sharedSourceSets)
    }

    /**
     * Configures the system interops of the project.
     *
     * @param action The configuration action.
     * @since 5.12.0
     */
    public fun systemInterops(action: Action<NamedDomainObjectContainer<SystemInteropSpec>>) {
        action.execute(systemInterops)
    }

    /**
     * Configures the [CInteropExtension] using the provided action.
     *
     * @param action The configuration action.
     * @since 1.0.0
     */
    public fun cInterop(action: Action<CInteropExtension>) {
        action.execute(cInterop)
    }
}
