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
import org.gradle.api.artifacts.repositories.MavenArtifactRepository
import org.gradle.api.plugins.ExtensionAware
import org.gradle.api.plugins.ExtraPropertiesExtension
import java.lang.reflect.Method
import java.net.URI
import java.util.Collections
import java.util.WeakHashMap
import java.util.function.Predicate

/**
 * The repositories Kreate itself declared for the local Maven repository.
 *
 * Every other repository, a `mavenLocal()` of the build included, excludes versions ending in
 * [LOCAL_VERSION_SUFFIX]. Only the exact objects recorded here are exempt, and only while they still
 * point at the location they had when Kreate declared them, so a repository that merely points at
 * the same directory is not: Gradle's repositories compare by identity. The settings plugin asks
 * again right before every resolution, so a repository pointed elsewhere after Kreate declared it
 * is excluded from then on, or fails the resolution when Gradle no longer allows its content to
 * change. The record holds the
 * repositories weakly and is shared by both plugins, which see the same class when the settings
 * plugin is applied. A copy of Kreate loaded by another build of the composite asks the copy that
 * declared a repository, through that repository; a value merely set on the repository exempts
 * nothing.
 *
 * @since 5.7.0
 */
@InternalKreateApi
public object LocalRepositoryRegistry {
    private const val MARK: String = "com.davils.kreate.localRepository"

    private val PREDICATE_TEST: Method = Predicate::class.java.getMethod("test", Any::class.java)

    private val declared: MutableMap<Any, URI> = Collections.synchronizedMap(WeakHashMap())

    /**
     * Records a repository Kreate declared, at the location it points to now.
     *
     * @param repository The repository, its location already set.
     * @since 5.7.0
     */
    public fun register(repository: MavenArtifactRepository) {
        declared[repository] = repository.url
        extrasOf(repository)?.set(MARK, Recognition)
    }

    /**
     * Returns whether Kreate declared this exact repository and it still points where it did.
     *
     * The answer holds for the moment it is asked only, since a build can point the repository
     * elsewhere at any time; the settings plugin therefore asks again before every resolution.
     *
     * @param repository The repository.
     * @return `true` only for the very object Kreate declared, at its declared location.
     * @since 5.7.0
     */
    public fun isDeclared(repository: Any): Boolean {
        if (isRecorded(repository)) return true

        val extras = extrasOf(repository) ?: return false
        val recognition = extras.properties[MARK] as? Predicate<*> ?: return false
        if (recognition.javaClass.name != Recognition::class.java.name) return false
        return PREDICATE_TEST.invoke(recognition, repository) == true
    }

    internal fun isRelocated(repository: Any): Boolean {
        val isMarked = extrasOf(repository)?.has(MARK) == true
        return isMarked && !isDeclared(repository)
    }

    private fun isRecorded(repository: Any): Boolean {
        val location = declared[repository] ?: return false
        return (repository as? MavenArtifactRepository)?.url == location
    }

    private fun extrasOf(repository: Any): ExtraPropertiesExtension? =
        (repository as? ExtensionAware)?.extensions?.extraProperties

    internal object Recognition : Predicate<Any> {
        override fun test(repository: Any): Boolean = isRecorded(repository)
    }
}
