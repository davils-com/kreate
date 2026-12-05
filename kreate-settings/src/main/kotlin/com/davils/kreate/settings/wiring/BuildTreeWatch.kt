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

import org.gradle.api.Action
import org.gradle.api.initialization.Settings
import org.gradle.api.internal.GradleInternal
import org.gradle.api.invocation.Gradle
import org.gradle.internal.build.BuildAddedListener
import org.gradle.internal.build.BuildState
import org.gradle.internal.build.BuildStateRegistry
import org.gradle.internal.build.RootBuildState
import org.gradle.internal.event.DefaultListenerManager
import org.gradle.internal.event.ListenerManager
import org.gradle.internal.service.ServiceLookupException
import org.gradle.internal.service.UnknownServiceException
import org.gradle.internal.service.scopes.Scope
import java.lang.reflect.InaccessibleObjectException

private const val PARENT_FIELD: String = "parent"

private const val SCOPE_FIELD: String = "scope"

internal class BuildTreeWatch(
    private val registry: BuildStateRegistry,
    private val treeListeners: ListenerManager
) {
    fun eachBuild(check: Action<Settings>) {
        registry.visitBuilds { build -> watch(build, check) }
        treeListeners.addListener(BuildAddedListener { build -> watch(build, check) })
    }

    private fun watch(build: BuildState, check: Action<Settings>) {
        if (build is RootBuildState) return

        val model = build.mutableModel
        if (build.isProjectsLoaded) return check.execute(model.settings)
        model.settingsEvaluated(check)
    }

    companion object {
        fun forBuild(gradle: Gradle): BuildTreeWatch? = try {
            watchOf(gradle)
        } catch (ignored: UnknownServiceException) {
            null
        } catch (ignored: ServiceLookupException) {
            null
        } catch (ignored: ReflectiveOperationException) {
            null
        } catch (ignored: InaccessibleObjectException) {
            null
        } catch (ignored: LinkageError) {
            null
        }

        private fun watchOf(gradle: Gradle): BuildTreeWatch? {
            val services = (gradle as? GradleInternal)?.services ?: return null
            val buildListeners = services.get(ListenerManager::class.java) as? DefaultListenerManager ?: return null
            val treeListeners = treeListenersOf(buildListeners) ?: return null
            return BuildTreeWatch(services.get(BuildStateRegistry::class.java), treeListeners)
        }

        private fun treeListenersOf(buildListeners: DefaultListenerManager): DefaultListenerManager? {
            val parent = fieldOf(buildListeners, PARENT_FIELD) as? DefaultListenerManager ?: return null
            val isTreeScope = fieldOf(parent, SCOPE_FIELD) == Scope.BuildTree::class.java
            return parent.takeIf { isTreeScope }
        }

        private fun fieldOf(listeners: DefaultListenerManager, name: String): Any? {
            val field = DefaultListenerManager::class.java.getDeclaredField(name)
            field.isAccessible = true
            return field.get(listeners)
        }
    }
}
