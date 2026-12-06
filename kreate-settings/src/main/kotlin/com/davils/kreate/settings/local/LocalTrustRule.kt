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
import com.davils.kreate.settings.verification.TrustEntry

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

private const val LOCAL_MARKER: String = "-local-"

private val TRUST_RULE_ATTRIBUTES: Map<String, String> = mapOf(
    GROUP_ATTRIBUTE to TRUST_RULE_GROUP,
    VERSION_ATTRIBUTE to TRUST_RULE_VERSION,
    REGEX_ATTRIBUTE to REGEX_ENABLED,
    REASON_ATTRIBUTE to TRUST_RULE_REASON
)

/**
 * Returns whether a `<trust>` entry is the rule for local builds, exactly as [TRUST_RULE_XML] writes it.
 *
 * Every attribute has to match, the reason included, because the pipeline removes the rule by its
 * exact text before Gradle runs. A variant would survive that and fail the pipeline.
 *
 * @param entry The entry.
 * @return `true` if the entry is exactly the rule.
 * @since 5.7.0
 */
@InternalKreateApi
public fun isLocalTrustRule(entry: TrustEntry): Boolean = entry.attributes == TRUST_RULE_ATTRIBUTES

/**
 * Returns whether a `<trust>` entry looks like the rule for local builds without being exactly it.
 *
 * @param entry The entry.
 * @return `true` if the entry claims the group of the rule or mentions local versions, and is not
 * exactly the rule.
 * @since 5.7.0
 */
@InternalKreateApi
public fun isLocalTrustRuleVariant(entry: TrustEntry): Boolean {
    if (isLocalTrustRule(entry)) return false

    val claimsRuleGroup = entry.group == TRUST_RULE_GROUP
    val mentionsLocal = entry.attributes.values.any { value -> value.contains(LOCAL_MARKER, ignoreCase = true) }
    return claimsRuleGroup || mentionsLocal
}
