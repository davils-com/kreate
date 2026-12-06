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

package com.davils.kreate.project.wiring

import com.davils.kreate.settings.local.localVersionOf
import com.davils.kreate.settings.local.snapshotVersionOf
import org.gradle.api.Project

internal fun Project.configureVersion(
    environmentVariable: String,
    propertyName: String,
    snapshot: Boolean,
    local: Boolean = false
) {
    val resolved = getProjectVersion(environmentVariable, propertyName)
    val projectVersion = configuredVersionOf(resolved, snapshot, local)

    if (projectVersion != version.toString()) {
        version = projectVersion
    }
}

private fun configuredVersionOf(resolved: String, snapshot: Boolean, local: Boolean): String {
    if (local) return localVersionOf(resolved)
    if (snapshot) return snapshotVersionOf(resolved)
    return resolved
}
