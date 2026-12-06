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

package com.davils.kreate.settings.local

import com.davils.kreate.settings.InternalKreateApi

/**
 * The extra property of the root project the settings plugin records, as `true` or `false`, whether
 * local mode is active in, so that `kreateLocalTrustCheck` requires the trust rule only then.
 *
 * @since 5.7.0
 */
@InternalKreateApi
public const val LOCAL_MODE_ACTIVE_PROPERTY: String = "kreate.local.active"

/**
 * The extra property of the root project the settings plugin records its [LocalRepositoryRoute] in,
 * by name, so that `kreateLocalStatus` can diagnose the setup of the build it runs in.
 *
 * @since 5.7.0
 */
@InternalKreateApi
public const val LOCAL_REPOSITORY_ROUTE_PROPERTY: String = "kreate.local.repository.route"

/**
 * How a build reaches the local repository.
 *
 * @since 5.7.0
 */
@InternalKreateApi
public enum class LocalRepositoryRoute {
    /**
     * The settings script declares it through `kreateSettings.localRepository(...)`.
     *
     * @since 5.7.0
     */
    SETTINGS,

    /**
     * The settings plugin adds it to every project, because the build allows project repositories
     * and its settings script does not declare it.
     *
     * @since 5.7.0
     */
    PROJECT,

    /**
     * The settings script does not declare it, and the build rejects or ignores project
     * repositories, so it cannot be reached at all.
     *
     * @since 5.7.0
     */
    UNREACHABLE
}
