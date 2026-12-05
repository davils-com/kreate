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
 * One `<component>` of `<components>`.
 *
 * @property group The group of the component.
 * @property name The name of the component.
 * @property version The version of the component.
 * @property unsignedArtifacts The artifacts that carry a checksum but no `<pgp>` entry.
 * @property checkedArtifacts The artifacts that carry a checksum or a `<pgp>` entry, which Gradle
 * accepts on that entry alone.
 * @property ignoredKeys The ids of every `<ignored-key>` of the component's artifacts.
 * @since 5.7.0
 */
@InternalKreateApi
public data class ComponentEntry(
    public val group: String,
    public val name: String,
    public val version: String,
    public val unsignedArtifacts: List<String>,
    public val checkedArtifacts: List<String>,
    public val ignoredKeys: List<String>
)
