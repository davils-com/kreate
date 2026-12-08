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

import com.davils.kreate.settings.NativeToolchainNames
import org.gradle.api.Project
import java.io.File

private const val DEPENDENCIES_DIRECTORY: String = "dependencies"

internal fun Project.konanDependenciesDirectory(): File {
    val ownProperty = extensions.extraProperties.properties[NativeToolchainNames.DATA_DIRECTORY_PROPERTY]
    val gradleProperty = providers.gradleProperty(NativeToolchainNames.DATA_DIRECTORY_PROPERTY).orNull
    val defaultDirectory = File(gradle.gradleUserHomeDir, NativeToolchainNames.DATA_DIRECTORY)
    val dataDirectory = ownProperty?.toString() ?: gradleProperty ?: defaultDirectory.absolutePath
    return File(dataDirectory, DEPENDENCIES_DIRECTORY)
}
