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
package com.davils.kreate.settings.verification

import com.davils.kreate.settings.InternalKreateApi

/**
 * One `<trust>` entry of `<trusted-artifacts>`, with its attributes exactly as Gradle reads them.
 *
 * @property attributes Every attribute of the element, by its full name.
 * @since 5.7.0
 */
@InternalKreateApi
public data class TrustEntry(public val attributes: Map<String, String>) {
    /**
     * The `group` attribute, or `null` when absent.
     *
     * @since 5.7.0
     */
    public val group: String? get() = attributes[VerificationGrammar.GROUP]

    /**
     * The `name` attribute, or `null` when absent.
     *
     * @since 5.7.0
     */
    public val name: String? get() = attributes[VerificationGrammar.NAME]

    /**
     * The `version` attribute, or `null` when absent.
     *
     * @since 5.7.0
     */
    public val version: String? get() = attributes[VerificationGrammar.VERSION]

    /**
     * The `file` attribute, or `null` when absent.
     *
     * @since 5.7.0
     */
    public val file: String? get() = attributes[VerificationGrammar.FILE]

    /**
     * Whether Gradle reads the values as regular expressions, which it decides with
     * [java.lang.Boolean.parseBoolean], so `TRUE` counts as well.
     *
     * @since 5.7.0
     */
    public val isRegex: Boolean get() = attributes[VerificationGrammar.REGEX].toBoolean()

    /**
     * The `reason` attribute, or `null` when absent.
     *
     * @since 5.7.0
     */
    public val reason: String? get() = attributes[VerificationGrammar.REASON]
}
