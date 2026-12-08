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

package com.davils.kreate.testing.wiring

import org.gradle.api.Task
import org.gradle.api.file.FileCollection
import org.jetbrains.kotlin.gradle.plugin.ExecutionTaskHolder
import org.jetbrains.kotlin.gradle.plugin.KotlinTarget
import org.jetbrains.kotlin.gradle.plugin.mpp.KotlinNativeTargetWithTests

internal fun refuseEmptyNativeRuns(target: KotlinTarget, testSources: FileCollection) {
    val nativeTarget = target as? KotlinNativeTargetWithTests<*> ?: return
    nativeTarget.testRuns.configureEach { guardRun(this, testSources) }
}

private fun guardRun(testRun: Any, testSources: FileCollection) {
    val holder = testRun as? ExecutionTaskHolder<*> ?: return
    holder.executionTask.configure { guardAgainstEmptyRun(testSources) }
}

private fun Task.guardAgainstEmptyRun(testSources: FileCollection) {
    val executed = ExecutedTests()
    doFirst(CountExecutedTests(executed))
    doLast(RefuseEmptyRun(executed, testSources))
}
