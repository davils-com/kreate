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
 * The outcome of reading dependency verification metadata.
 *
 * @since 5.7.0
 */
@InternalKreateApi
public sealed interface VerificationMetadataReading {
    /**
     * The file was read without ambiguity.
     *
     * @property document What Gradle reads from it.
     * @since 5.7.0
     */
    @InternalKreateApi
    public data class Read(public val document: VerificationMetadataDocument) : VerificationMetadataReading

    /**
     * The file is well-formed, but its structure leaves room for Gradle to read something Kreate would
     * not see, so Kreate refuses it.
     *
     * @property problem What is ambiguous, with control characters escaped.
     * @since 5.7.0
     */
    @InternalKreateApi
    public data class Refused(public val problem: String) : VerificationMetadataReading

    /**
     * The file is not well-formed XML, declares a document type, or cannot be read.
     *
     * @property problem Why it cannot be read, with control characters escaped.
     * @since 5.7.0
     */
    @InternalKreateApi
    public data class Unreadable(public val problem: String) : VerificationMetadataReading
}
