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
package com.davils.kreate.toolchain.wiring

import org.gradle.api.Project
import java.io.File

internal const val KONAN_DATA_DIRECTORY_PROPERTY: String = "konan.data.dir"

private const val KREATE_KONAN_DIRECTORY: String = "kreate/konan"

private const val DEPENDENCIES_DIRECTORY: String = "dependencies"

internal fun Project.useKreateKonanDataDirectory() {
    if (findProperty(KONAN_DATA_DIRECTORY_PROPERTY) != null) return

    val directory = File(gradle.gradleUserHomeDir, KREATE_KONAN_DIRECTORY)
    extensions.extraProperties[KONAN_DATA_DIRECTORY_PROPERTY] = directory.absolutePath
}

internal fun Project.konanDependenciesDirectory(): File {
    val dataDirectory = findProperty(KONAN_DATA_DIRECTORY_PROPERTY)
        ?: File(gradle.gradleUserHomeDir, KREATE_KONAN_DIRECTORY)
    return File(dataDirectory.toString(), DEPENDENCIES_DIRECTORY)
}
