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

import com.davils.kreate.settings.local.LocalVersionGuard
import org.gradle.api.Action
import org.gradle.api.IsolatedAction
import org.gradle.api.Project
import org.gradle.api.artifacts.Configuration

internal class LocalCiGuardAction(private val ciVariable: String) : IsolatedAction<Project> {
    override fun execute(target: Project) {
        val guard = LocalVersionGuard(ciVariable)
        val action = Action<Configuration> { incoming.afterResolve(guard) }
        target.configurations.configureEach(action)
        target.buildscript.configurations.configureEach(action)
    }
}
