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
package com.davils.kreate.toolchain.konan

import java.io.InputStream
import java.util.Properties

private const val REFERENCE_PREFIX: String = "$"

private const val PATH_SEPARATOR: String = "/"

private const val LOCATION_SUFFIX: String = ".default"

private const val PUBLIC_LOCATION: String = "remote:public:"

private const val INTERNAL_LOCATION: String = "remote:internal"

private const val ROOT_DIRECTORY: String = ""

private const val DEPENDENCIES_KEY: String = "dependencies"

private const val LLVM_HOME_KEY: String = "llvmHome"

private const val DEVELOPER_SUFFIX: String = ".dev"

private const val USER_SUFFIX: String = ".user"

private val HOST_KEYS: List<String> = listOf(LLVM_HOME_KEY, "libffiDir", DEPENDENCIES_KEY)

private val WHITESPACE: Regex = Regex("\\s+")

internal class KonanProperties(private val properties: Properties) {
    fun toolchainOf(host: KonanHost, targets: Set<NativeTargetName>): List<ToolchainArchive> {
        val hostKeys = HOST_KEYS.map { key -> "$key.${host.konanName}" }
        val targetKeys = targets.map { target -> "$DEPENDENCIES_KEY.${host.konanName}-${target.konanName}" }
        val names = (hostKeys + targetKeys).flatMap(::archiveNamesOf)
        val archives = names.distinct().mapNotNull(::archiveOf)
        return archives.sortedBy { archive -> archive.name }
    }

    private fun archiveNamesOf(key: String): List<String> {
        val value = properties.getProperty(key) ?: return emptyList()
        val tokens = tokensOf(value).map { token -> userBuildOf(key, token) }
        return tokens.flatMap { token -> resolve(token, visiting = setOf(key)) }
    }

    private fun userBuildOf(key: String, token: String): String {
        val isDeveloperBuild = token.startsWith(REFERENCE_PREFIX) && token.endsWith(DEVELOPER_SUFFIX)
        if (!key.startsWith(LLVM_HOME_KEY) || !isDeveloperBuild) return token
        val userToken = token.removeSuffix(DEVELOPER_SUFFIX) + USER_SUFFIX
        val userKey = userToken.removePrefix(REFERENCE_PREFIX)
        if (properties.getProperty(userKey) == null) return token
        return userToken
    }

    private fun resolve(token: String, visiting: Set<String>): List<String> {
        if (!token.startsWith(REFERENCE_PREFIX)) return listOf(token.substringBefore(PATH_SEPARATOR))

        val reference = token.removePrefix(REFERENCE_PREFIX)
        val key = reference.substringBefore(PATH_SEPARATOR)
        require(key !in visiting) { "konan.properties refers to '$key' in a cycle." }
        val value = requireNotNull(properties.getProperty(key)) {
            "konan.properties refers to the missing property '$key'."
        }
        return tokensOf(value).flatMap { nested -> resolve(nested, visiting + key) }
    }

    private fun archiveOf(name: String): ToolchainArchive? {
        val location = properties.getProperty(name + LOCATION_SUFFIX)?.trim()
        if (location == INTERNAL_LOCATION) return null
        return ToolchainArchive(requireSafeSegment(name), directoryOf(location))
    }

    private fun directoryOf(location: String?): String {
        if (location == null) return ROOT_DIRECTORY

        require(location.startsWith(PUBLIC_LOCATION)) { "konan.properties names an unknown archive location." }
        val directory = location.removePrefix(PUBLIC_LOCATION)
        directory.split(PATH_SEPARATOR).forEach(::requireSafeSegment)
        return directory
    }

    private fun requireSafeSegment(segment: String): String {
        require(isSafeArchiveSegment(segment)) { "konan.properties names an archive with an unsafe name or location." }
        return segment
    }

    private fun tokensOf(value: String): List<String> {
        val tokens = value.trim().split(WHITESPACE)
        return tokens.filter { token -> token.isNotEmpty() }
    }

    companion object {
        fun read(stream: InputStream): KonanProperties {
            val properties = Properties()
            properties.load(stream)
            return KonanProperties(properties)
        }
    }
}
