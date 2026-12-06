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

import com.davils.kreate.settings.local.LOCAL_MODE_ACTIVE_PROPERTY
import com.davils.kreate.settings.local.LOCAL_REPOSITORY_ROUTE_PROPERTY
import org.gradle.api.IsolatedAction
import org.gradle.api.Project

private const val ROOT_PATH: String = ":"

internal class LocalRouteAction(private val route: String, private val active: Boolean) : IsolatedAction<Project> {
    override fun execute(target: Project) {
        if (target.path != ROOT_PATH) return
        val extras = target.extensions.extraProperties
        extras.set(LOCAL_REPOSITORY_ROUTE_PROPERTY, route)
        extras.set(LOCAL_MODE_ACTIVE_PROPERTY, active.toString())
    }
}
