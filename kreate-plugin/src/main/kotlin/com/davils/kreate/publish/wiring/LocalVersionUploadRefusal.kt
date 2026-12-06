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

package com.davils.kreate.publish.wiring

import com.davils.kreate.local.LocalWorkflowTaskNames
import com.davils.kreate.settings.local.LOCAL_PUBLISH_PROPERTY
import com.davils.kreate.settings.local.LOCAL_VERSION_SUFFIX
import com.davils.kreate.settings.local.escapedForMessage
import org.gradle.api.Action
import org.gradle.api.GradleException
import org.gradle.api.Task
import org.gradle.api.provider.Provider

private const val VERSION_SEPARATOR: Char = ':'

private const val LOCAL_MARKER: String = "-local"

internal class LocalVersionUploadRefusal(
    private val coordinate: Provider<String>,
    private val repositoryName: Provider<String>
) : Action<Task> {
    override fun execute(task: Task) {
        val published = coordinate.get()
        val version = published.substringAfterLast(VERSION_SEPARATOR)
        val isLocal = version.contains(LOCAL_MARKER, ignoreCase = true)
        if (!isLocal) return

        val shown = escapedForMessage(published)
        val repository = escapedForMessage(repositoryName.get())
        throw GradleException(
            """
                |Refusing to publish $shown to the repository '$repository'.
                |
                |A version ending in $LOCAL_VERSION_SUFFIX is a local build. It exists to be installed
                |into the local Maven repository by ${LocalWorkflowTaskNames.PUBLISH}, and nowhere else:
                |a shared repository that served it would hand one machine's working copy to everyone.
                |
                |Publish from a separate invocation that neither runs ${LocalWorkflowTaskNames.PUBLISH}
                |nor passes -P$LOCAL_PUBLISH_PROPERTY=true.
            """.trimMargin()
        )
    }
}
