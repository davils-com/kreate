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
 * Whether a build's dependency verification metadata admits local builds.
 *
 * @since 5.7.0
 */
@InternalKreateApi
public enum class LocalTrustRuleState {
    /**
     * The build has no verification metadata, so nothing is verified and nothing has to be admitted.
     *
     * @since 5.7.0
     */
    NO_METADATA,

    /**
     * The metadata carries the rule in exactly its committed form.
     *
     * @since 5.7.0
     */
    PRESENT,

    /**
     * The metadata carries no such rule, so every local build fails verification.
     *
     * @since 5.7.0
     */
    MISSING,

    /**
     * The metadata cannot be read.
     *
     * @since 5.7.0
     */
    UNREADABLE,

    /**
     * The metadata is well-formed, but its structure leaves room for Gradle to read something Kreate
     * would not see.
     *
     * @since 5.7.0
     */
    AMBIGUOUS,

    /**
     * The metadata carries an entry that resembles the rule without being exactly it.
     *
     * @since 5.7.0
     */
    VARIANT,

    /**
     * The metadata carries the rule, but removing it by its exact text, as the pipeline does before a
     * CI build, would leave it or a variant in force.
     *
     * @since 5.7.0
     */
    NOT_STRIPPABLE
}
