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
 * Where Gradle reads the dependency verification metadata of a build, relative to its root.
 *
 * @since 5.7.0
 */
@InternalKreateApi
public const val VERIFICATION_METADATA_PATH: String = "gradle/verification-metadata.xml"

/**
 * The group pattern of the trust rule that admits local builds: the whole `com.davils` namespace.
 *
 * @since 5.7.0
 */
@InternalKreateApi
public const val TRUST_RULE_GROUP: String = "^com[.]davils($|([.].*))"

/**
 * The version pattern of the trust rule that admits local builds, which only a local build matches.
 *
 * @since 5.7.0
 */
@InternalKreateApi
public const val TRUST_RULE_VERSION: String = LOCAL_VERSION_PATTERN

/**
 * The reason the trust rule that admits local builds is written with.
 *
 * @since 5.7.0
 */
@InternalKreateApi
public const val TRUST_RULE_REASON: String =
    "Builds installed by kreateLocalPublish are unsigned and exist on this machine only. Every " +
        "other com.davils artifact is verified by its signature."

/**
 * The trust rule that admits local builds, as it is written into `<trusted-artifacts>`.
 *
 * @since 5.7.0
 */
@InternalKreateApi
public const val TRUST_RULE_XML: String =
    """<trust group="$TRUST_RULE_GROUP" version="$TRUST_RULE_VERSION" regex="true" reason="$TRUST_RULE_REASON"/>"""

private const val GROUP_ATTRIBUTE: String = "group"

private const val VERSION_ATTRIBUTE: String = "version"

private const val REGEX_ATTRIBUTE: String = "regex"

private const val REASON_ATTRIBUTE: String = "reason"

private const val REGEX_ENABLED: String = "true"

private val TRUST_RULE_ATTRIBUTES: Set<String> =
    setOf(GROUP_ATTRIBUTE, VERSION_ATTRIBUTE, REGEX_ATTRIBUTE, REASON_ATTRIBUTE)

/**
 * Whether a `<trust>` entry is the rule that admits local builds, in exactly its committed form.
 *
 * The group, version and `regex` attributes have to match exactly, a reason has to be given, and
 * nothing else may be set: a `name` or `file` attribute narrows the rule below what a local
 * publication needs, and any other shape is not the rule this check vouches for.
 *
 * @param attributes The attributes of the entry, keyed by their local name.
 * @return `true` for the exact rule.
 * @since 5.7.0
 */
@InternalKreateApi
public fun isLocalTrustRule(attributes: Map<String, String>): Boolean {
    val hasExactlyTheRuleAttributes = attributes.keys == TRUST_RULE_ATTRIBUTES
    if (!hasExactlyTheRuleAttributes) return false

    val isGroup = attributes[GROUP_ATTRIBUTE] == TRUST_RULE_GROUP
    val isVersion = attributes[VERSION_ATTRIBUTE] == TRUST_RULE_VERSION
    val isRegex = attributes[REGEX_ATTRIBUTE] == REGEX_ENABLED
    val hasReason = attributes[REASON_ATTRIBUTE].trimmedOrNull() != null
    return isGroup && isVersion && isRegex && hasReason
}
