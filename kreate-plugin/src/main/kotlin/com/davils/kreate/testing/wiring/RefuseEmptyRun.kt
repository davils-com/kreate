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

import org.gradle.api.Action
import org.gradle.api.GradleException
import org.gradle.api.Task
import org.gradle.api.file.FileCollection

internal class RefuseEmptyRun(
    private val executed: ExecutedTests,
    private val testSources: FileCollection
) : Action<Task> {
    override fun execute(task: Task) {
        if (executed.count > 0L || testSources.isEmpty) return
        throw GradleException(
            """
                The task '${task.path}' ran no test, although its target has test sources.

                The test binary of a Kotlin/Native target runs only the tests that Kotest or
                kotlin.test registered in it. A binary without them passes with every test
                skipped, so Kreate fails the run instead. Check that KSP processed the test
                compilation and that the specs are in the shared source set of the suite.
            """.trimIndent()
        )
    }
}
