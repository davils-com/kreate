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
 * The dependency verification metadata of a build, as Gradle reads it.
 *
 * @property verifyMetadata Whether Gradle verifies metadata files, `true` when the element is absent.
 * @property verifySignatures Whether Gradle verifies signatures, `false` when the element is absent.
 * @property trustEntries Every `<trust>` entry.
 * @property trustedKeys Every coordinate a trusted key is trusted for.
 * @property components Every `<component>` entry.
 * @property ignoredKeys The ids of every `<ignored-key>` of `<configuration>`, which Gradle ignores
 * for every artifact.
 * @since 5.7.0
 */
@InternalKreateApi
public data class VerificationMetadataDocument(
    public val verifyMetadata: Boolean,
    public val verifySignatures: Boolean,
    public val trustEntries: List<TrustEntry>,
    public val trustedKeys: List<TrustedKeyEntry>,
    public val components: List<ComponentEntry>,
    public val ignoredKeys: List<String>
)
