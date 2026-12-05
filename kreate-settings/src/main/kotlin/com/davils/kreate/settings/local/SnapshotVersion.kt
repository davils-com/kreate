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
 * The version suffix every Maven snapshot carries, local or not.
 *
 * A remote snapshot repository serves versions with this suffix as well, which is why a local
 * publication carries [LOCAL_VERSION_SUFFIX] instead: the two can never name the same version.
 *
 * @since 3.2.0
 */
@InternalKreateApi
public const val SNAPSHOT_SUFFIX: String = "-SNAPSHOT"

/**
 * The version Gradle reports for a project that never had one assigned.
 *
 * @since 3.2.0
 */
@InternalKreateApi
public const val UNSPECIFIED_VERSION: String = "unspecified"

/**
 * Returns the snapshot version of [version], as a pipeline publishes it to a shared repository.
 *
 * Idempotent, so that a version already ending in the suffix does not grow a second one. A local
 * publication uses [localVersionOf] instead.
 *
 * @param version The version the project resolved.
 * @return The version with the snapshot suffix applied.
 * @throws IllegalArgumentException If the version is blank or was never assigned.
 * @since 3.2.0
 */
@InternalKreateApi
public fun snapshotVersionOf(version: String): String {
    val trimmed = assignedVersionOf(version)
    if (trimmed.endsWith(SNAPSHOT_SUFFIX)) return trimmed

    return "$trimmed$SNAPSHOT_SUFFIX"
}

/**
 * The version suffix that marks a locally published build.
 *
 * A local build of `3.0.0` is installed as `3.0.0-local-SNAPSHOT`. It is still a snapshot, so the
 * local repository can be declared with `mavenContent { snapshotsOnly() }` and never shadow the
 * release `3.0.0`, and it is distinct from the `3.0.0-SNAPSHOT` a pipeline publishes to a shared
 * snapshot repository, so a remote snapshot can never be served in place of the local build.
 *
 * @since 5.7.0
 */
@InternalKreateApi
public const val LOCAL_VERSION_SUFFIX: String = "-local$SNAPSHOT_SUFFIX"

/**
 * The regular expression every local version matches, as Gradle's content filters and the trust
 * rule of dependency verification read it.
 *
 * @since 5.7.0
 */
@InternalKreateApi
public const val LOCAL_VERSION_PATTERN: String = ".*$LOCAL_VERSION_SUFFIX"

/**
 * Whether [version] is the version of a local publication.
 *
 * @param version The version to test.
 * @return `true` when the version carries [LOCAL_VERSION_SUFFIX].
 * @since 5.7.0
 */
@InternalKreateApi
public fun isLocalVersion(version: String): Boolean = version.endsWith(LOCAL_VERSION_SUFFIX)

/**
 * Returns the version a local publication of [version] carries.
 *
 * Idempotent, so that a version already carrying [LOCAL_VERSION_SUFFIX] does not grow a second
 * one, and a plain snapshot loses its [SNAPSHOT_SUFFIX] first, so that `3.0.0-SNAPSHOT` becomes
 * `3.0.0-local-SNAPSHOT` rather than `3.0.0-SNAPSHOT-local-SNAPSHOT`.
 *
 * @param version The version the project resolved.
 * @return The version with the local suffix applied.
 * @throws IllegalArgumentException If the version is blank or was never assigned.
 * @since 5.7.0
 */
@InternalKreateApi
public fun localVersionOf(version: String): String {
    val trimmed = assignedVersionOf(version)
    if (isLocalVersion(trimmed)) return trimmed

    val release = trimmed.removeSuffix(SNAPSHOT_SUFFIX)
    return "$release$LOCAL_VERSION_SUFFIX"
}

private fun assignedVersionOf(version: String): String {
    val trimmed = version.trim()
    val isAssigned = trimmed.isNotEmpty() && trimmed != UNSPECIFIED_VERSION
    require(isAssigned) {
        "Cannot derive a local version from '$version'. Kreate resolves the version from the " +
            "configured environment variable or project property; set one of them before " +
            "publishing locally."
    }
    return trimmed
}
