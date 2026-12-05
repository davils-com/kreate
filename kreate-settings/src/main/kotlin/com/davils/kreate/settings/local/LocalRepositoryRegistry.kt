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
import org.gradle.api.plugins.ExtensionAware
import org.gradle.api.plugins.ExtraPropertiesExtension
import java.util.Collections
import java.util.WeakHashMap

/**
 * The repositories Kreate itself declared for the local Maven repository.
 *
 * Every other repository, a `mavenLocal()` of the build included, excludes versions ending in
 * [LOCAL_VERSION_SUFFIX]. Only the exact objects recorded here are exempt, so a repository that
 * merely points at the same directory is not: Gradle's repositories compare by identity. The record
 * holds the repositories weakly and is shared by both plugins, which see the same class when the
 * settings plugin is applied. The repository itself carries a mark as well, so that a copy of
 * Kreate loaded by another build of the composite, which protects that build, recognises it too.
 *
 * @since 5.7.0
 */
@InternalKreateApi
public object LocalRepositoryRegistry {
    private const val MARK: String = "com.davils.kreate.localRepository"

    private val declared: MutableSet<Any> = Collections.synchronizedSet(Collections.newSetFromMap(WeakHashMap()))

    /**
     * Records a repository Kreate declared.
     *
     * @param repository The repository.
     * @since 5.7.0
     */
    public fun register(repository: Any) {
        declared.add(repository)
        extrasOf(repository)?.set(MARK, true)
    }

    /**
     * Returns whether Kreate declared this exact repository.
     *
     * @param repository The repository.
     * @return `true` only for the very object Kreate declared.
     * @since 5.7.0
     */
    public fun isDeclared(repository: Any): Boolean {
        if (repository in declared) return true
        return extrasOf(repository)?.has(MARK) == true
    }

    private fun extrasOf(repository: Any): ExtraPropertiesExtension? =
        (repository as? ExtensionAware)?.extensions?.extraProperties
}
