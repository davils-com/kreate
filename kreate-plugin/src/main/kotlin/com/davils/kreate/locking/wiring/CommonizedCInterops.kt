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

package com.davils.kreate.locking.wiring

import org.gradle.api.Project
import org.gradle.api.artifacts.Configuration
import org.gradle.api.attributes.Usage

private const val COMMONIZED_CINTEROP_USAGE: String = "kotlin-commonized-cinterop"

internal fun Configuration.isCommonizedCInterop(): Boolean {
    val usage = attributes.getAttribute(Usage.USAGE_ATTRIBUTE) ?: return false
    return usage.name == COMMONIZED_CINTEROP_USAGE
}

internal fun Project.unlockCommonizedCInterops() {
    configurations.configureEach { unlockOnResolveWhenCommonized(this) }
}

private fun unlockOnResolveWhenCommonized(configuration: Configuration) {
    configuration.incoming.beforeResolve { unlockWhenCommonized(configuration) }
}

private fun unlockWhenCommonized(configuration: Configuration) {
    if (!configuration.isCommonizedCInterop()) return
    configuration.resolutionStrategy.deactivateDependencyLocking()
}
