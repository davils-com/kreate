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

package com.davils.kreate.settings.wiring

import com.davils.kreate.settings.local.LocalTaskNames
import com.davils.kreate.settings.local.escapedForMessage
import org.gradle.api.logging.Logging
import java.util.concurrent.ConcurrentHashMap

internal class LocalDowngradeReport(
    private val buildToken: String,
    private val sink: (String) -> Unit = WARNINGS
) {
    fun skip(coordinate: String, localVersion: String, declaredVersion: String) {
        val key = listOf(buildToken, coordinate, localVersion, declaredVersion).joinToString(KEY_SEPARATOR)
        if (REPORTED.size >= MAX_REPORTED) REPORTED.clear()
        if (!REPORTED.add(key)) return

        sink(messageOf(coordinate, localVersion, declaredVersion))
    }

    private fun messageOf(coordinate: String, localVersion: String, declaredVersion: String): String {
        val declared = escapedForMessage("$coordinate:$declaredVersion")
        val local = escapedForMessage(localVersion)
        return "Kreate local mode keeps $declared: the local build $local is older than the version this " +
            "build declares. Publish the library again with ./gradlew ${LocalTaskNames.PUBLISH} from a " +
            "checkout of that version or later to use a local build."
    }

    private companion object {
        private const val KEY_SEPARATOR: String = "\u0000"

        private const val MAX_REPORTED: Int = 4_096

        private val REPORTED: MutableSet<String> = ConcurrentHashMap.newKeySet()

        private val WARNINGS: (String) -> Unit = Logging.getLogger(LocalDowngradeReport::class.java)::warn
    }
}
