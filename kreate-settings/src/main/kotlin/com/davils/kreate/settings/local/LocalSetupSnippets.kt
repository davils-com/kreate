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
 * The plugin id of the settings plugin.
 *
 * @since 5.7.0
 */
@InternalKreateApi
public const val SETTINGS_PLUGIN_ID: String = "com.davils.kreate.settings"

/**
 * The call a settings script makes to declare the local repository.
 *
 * @since 5.7.0
 */
@InternalKreateApi
public const val LOCAL_REPOSITORY_CALL: String = "kreateSettings.localRepository(this)"

/**
 * The lines a settings script adds inside `dependencyResolutionManagement { repositories { } }`, so
 * that the local repository is consulted for `com.davils` alongside the shared repositories.
 *
 * The names `davilsReleases` and `davilsSnapshots` stand for the repositories the script already
 * declares for `com.davils`.
 *
 * @since 5.7.0
 */
@InternalKreateApi
public val LOCAL_REPOSITORY_SNIPPET: String =
    """
        dependencyResolutionManagement {
            repositoriesMode = RepositoriesMode.FAIL_ON_PROJECT_REPOS

            repositories {
                val davilsReleases = maven("https://repo.davils.com/releases") { ... }
                val davilsSnapshots = maven("https://repo.davils.com/snapshots") { ... }
                val kreateLocal = $LOCAL_REPOSITORY_CALL

                exclusiveContent {
                    forRepositories(*listOfNotNull(davilsReleases, davilsSnapshots, kreateLocal).toTypedArray())

                    filter {
                        includeGroupAndSubgroups("com.davils")
                    }
                }
            }
        }
    """.trimIndent()

/**
 * The lines a build adds to `gradle/verification-metadata.xml` so that local builds pass
 * dependency verification while every other `com.davils` artifact stays verified.
 *
 * @since 5.7.0
 */
@InternalKreateApi
public val TRUST_RULE_SNIPPET: String =
    """
        <trusted-artifacts>
           $TRUST_RULE_XML
        </trusted-artifacts>
    """.trimIndent()

/**
 * Indents every line of [snippet] by [indentation] spaces, for embedding it in a message.
 *
 * @param snippet The snippet to indent.
 * @param indentation The number of spaces.
 * @return The indented snippet.
 * @since 5.7.0
 */
@InternalKreateApi
public fun indentedSnippet(snippet: String, indentation: Int): String {
    val prefix = " ".repeat(indentation)
    val lines = snippet.lines()
    return lines.joinToString("\n") { line -> "$prefix$line".trimEnd() }
}
