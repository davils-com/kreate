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

import com.davils.kreate.settings.NativeToolchainNames
import org.gradle.api.IsolatedAction
import org.gradle.api.Project
import java.io.File

internal class NativeToolchainDeclarationAction(private val declared: Boolean) : IsolatedAction<Project> {
    override fun execute(target: Project) {
        val properties = target.extensions.extraProperties
        properties.set(NativeToolchainNames.SETTINGS_DECLARATION_PROPERTY, declared.toString())

        val chosenDirectory = target.providers.gradleProperty(NativeToolchainNames.DATA_DIRECTORY_PROPERTY)
        if (chosenDirectory.isPresent) return

        val directory = File(target.gradle.gradleUserHomeDir, NativeToolchainNames.DATA_DIRECTORY)
        properties.set(NativeToolchainNames.DATA_DIRECTORY_PROPERTY, directory.absolutePath)
    }
}
