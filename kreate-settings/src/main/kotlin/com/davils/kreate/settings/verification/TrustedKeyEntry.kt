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
 * One coordinate a trusted key is trusted for: a `<trusted-key>` with coordinates of its own, or one
 * of its `<trusting>` children.
 *
 * Gradle ignores a `<trusted-key>` or `<trusting>` that names none of `group`, `name`, `version` and
 * `file`, so such an element yields no entry.
 *
 * @property id The fingerprint or key id of the trusted key.
 * @property attributes Every coordinate attribute of the element, by its full name.
 * @since 5.7.0
 */
@InternalKreateApi
public data class TrustedKeyEntry(public val id: String, public val attributes: Map<String, String>) {
    /**
     * The `group` attribute, or `null` when absent.
     *
     * @since 5.7.0
     */
    public val group: String? get() = attributes[VerificationGrammar.GROUP]

    /**
     * Whether Gradle reads the values as regular expressions.
     *
     * @since 5.7.0
     */
    public val isRegex: Boolean get() = attributes[VerificationGrammar.REGEX].toBoolean()
}
