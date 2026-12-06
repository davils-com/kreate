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
import java.io.File
import java.lang.reflect.InaccessibleObjectException
import java.util.Collections
import java.util.IdentityHashMap

private const val PARENT_FIELD: String = "parent"

private const val SCOPE_FIELD: String = "scope"

private const val WATCHED_PROPERTY: String = "kreate.settings.watched"

internal class BuildTreeWatch(
    private val registry: BuildStateRegistry,
    private val treeListeners: ListenerManager
) {
    private val seen: MutableSet<BuildState> = Collections.synchronizedSet(Collections.newSetFromMap(IdentityHashMap()))

    val rootDirectory: File get() = registry.rootBuild.buildRootDir

    fun start(rules: CompositeRules) {
        val root = registry.rootBuild.mutableModel
        val extras = root.extensions.extraProperties
        synchronized(extras) {
            if (extras.has(WATCHED_PROPERTY)) return
            extras.set(WATCHED_PROPERTY, true)
        }

        settingsOf(root)?.let(rules::checkRoot)
        registry.visitBuilds { build -> watch(build, rules) }
        treeListeners.addListener(BuildAddedListener { build -> watch(build, rules) })
        root.projectsLoaded(
            Action<Gradle> {
                rules.checkRoot(root.settings)
                requireComplete()
            }
        )
    }

    fun requireComplete() {
        val unseen = mutableListOf<File>()
        registry.visitBuilds { build ->
            val isUnseen = build !is RootBuildState && build !in seen
            if (isUnseen) unseen.add(build.buildRootDir)
        }
        if (unseen.isNotEmpty()) throw unwatchedBuildsFailure(unseen)
    }

    private fun watch(build: BuildState, rules: CompositeRules) {
        if (build is RootBuildState) return

        seen.add(build)
        val model = build.mutableModel
        if (build.isProjectsLoaded) return rules.checkConfigured(model.settings)
        model.beforeSettings(Action<Settings> { rules.protect(this) })
        model.settingsEvaluated(Action<Settings> { rules.check(this) })
    }

    private fun settingsOf(build: GradleInternal): Settings? = try {
        build.settings
    } catch (ignored: IllegalStateException) {
        null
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
