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

package com.davils.kreate.local

import com.davils.kreate.settings.local.LocalTaskNames

/**
 * The names of the tasks the local development workflow registers.
 *
 * @since 4.0.0
 */
public object LocalWorkflowTaskNames {
    /**
     * Publishes the build into the local workspace.
     *
     * @since 4.0.0
     */
    public const val PUBLISH: String = LocalTaskNames.PUBLISH

    /**
     * Publishes every library of the local workspace in dependency order.
     *
     * @since 4.0.0
     */
    public const val PUBLISH_ALL: String = LocalTaskNames.PUBLISH_ALL

    /**
     * Reports which libraries are resolved locally.
     *
     * @since 4.0.0
     */
    public const val STATUS: String = LocalTaskNames.STATUS

    /**
     * Removes the local publications of the build.
     *
     * @since 4.0.0
     */
    public const val CLEAN: String = LocalTaskNames.CLEAN

    /**
     * Checks that `gradle/verification-metadata.xml` admits local builds of `com.davils` and nothing
     * broader. Part of `check`.
     *
     * @since 5.7.0
     */
    public const val TRUST_CHECK: String = LocalTaskNames.TRUST_CHECK
}
