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

import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.nulls.shouldNotBeNull
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import org.gradle.api.Action
import org.gradle.api.initialization.Settings
import org.gradle.api.internal.GradleInternal
import org.gradle.api.internal.SettingsInternal
import org.gradle.internal.build.BuildAddedListener
import org.gradle.internal.build.BuildState
import org.gradle.internal.build.BuildStateRegistry
import org.gradle.internal.build.RootBuildState
import org.gradle.internal.event.DefaultListenerManager
import org.gradle.internal.event.ListenerManager
import org.gradle.internal.service.ServiceLookupException
import org.gradle.internal.service.ServiceRegistry
import org.gradle.internal.service.UnknownServiceException
import org.gradle.internal.service.scopes.Scope
import org.gradle.testfixtures.ProjectBuilder
import java.lang.reflect.InaccessibleObjectException
import java.util.function.Consumer

class BuildTreeWatchTest : FunSpec({

    fun buildOf(isLoaded: Boolean): Pair<BuildState, GradleInternal> {
        val model = mockk<GradleInternal>(relaxed = true)
        val build = mockk<BuildState>()
        every { build.isProjectsLoaded } returns isLoaded
        every { build.mutableModel } returns model
        return build to model
    }

    fun gradleWith(listeners: ListenerManager): GradleInternal {
        val services = mockk<ServiceRegistry>()
        every { services.get(ListenerManager::class.java) } returns listeners
        every { services.get(BuildStateRegistry::class.java) } returns mockk()
        val gradle = mockk<GradleInternal>()
        every { gradle.services } returns services
        return gradle
    }

    fun gradleFailingWith(failure: Throwable): GradleInternal {
        val services = mockk<ServiceRegistry>()
        every { services.get(ListenerManager::class.java) } throws failure
        val gradle = mockk<GradleInternal>()
        every { gradle.services } returns services
        return gradle
    }

    context("watching a composite") {

        val (loaded, loadedModel) = buildOf(isLoaded = true)
        val (pending, pendingModel) = buildOf(isLoaded = false)
        val (added, addedModel) = buildOf(isLoaded = false)
        val root = mockk<RootBuildState>()
        val loadedSettings = mockk<SettingsInternal>()
        every { loadedModel.settings } returns loadedSettings
        val registry = mockk<BuildStateRegistry>()
        every { registry.visitBuilds(any()) } answers {
            val visitor = firstArg<Consumer<BuildState>>()
            listOf(root, loaded, pending).forEach(visitor::accept)
        }
        val listeners = mockk<ListenerManager>()
        val listener = slot<Any>()
        every { listeners.addListener(capture(listener)) } returns Unit
        val check = mockk<Action<Settings>>(relaxed = true)

        BuildTreeWatch(registry, listeners).eachBuild(check)

        test("checks a build whose settings were evaluated before the watch began at once") {
            verify { check.execute(loadedSettings) }
        }

        test("checks a known build once its settings are evaluated") {
            verify { pendingModel.settingsEvaluated(check) }
        }

        test("checks a build added later once its settings are evaluated") {
            (listener.captured as BuildAddedListener).buildAdded(added)

            verify { addedModel.settingsEvaluated(check) }
        }

        test("leaves the root build to its own plugin") {
            verify(exactly = 0) { root.mutableModel }
        }
    }

    context("reaching the build tree") {

        test("succeeds on the Gradle version Kreate is built against") {
            val project = ProjectBuilder.builder().build()

            BuildTreeWatch.forBuild(project.gradle).shouldNotBeNull()
        }

        test("fails closed on a Gradle without internal services") {
            BuildTreeWatch.forBuild(mockk()).shouldBeNull()
        }

        test("fails closed on a listener manager of another kind") {
            BuildTreeWatch.forBuild(gradleWith(mockk())).shouldBeNull()
        }

        test("fails closed on a listener manager without a parent") {
            BuildTreeWatch.forBuild(gradleWith(DefaultListenerManager(Scope.Build::class.java))).shouldBeNull()
        }

        test("fails closed when the parent listener manager does not span the build tree") {
            val build = DefaultListenerManager(Scope.Global::class.java).createChild(Scope.Build::class.java)

            BuildTreeWatch.forBuild(gradleWith(build)).shouldBeNull()
        }

        test("fails closed when a service is missing or broken") {
            BuildTreeWatch.forBuild(gradleFailingWith(UnknownServiceException(ListenerManager::class.java, "m")))
                .shouldBeNull()
            BuildTreeWatch.forBuild(gradleFailingWith(ServiceLookupException("broken"))).shouldBeNull()
        }

        test("fails closed when the internals have changed shape") {
            BuildTreeWatch.forBuild(gradleFailingWith(NoSuchFieldException("parent"))).shouldBeNull()
            BuildTreeWatch.forBuild(gradleFailingWith(InaccessibleObjectException("closed"))).shouldBeNull()
            BuildTreeWatch.forBuild(gradleFailingWith(NoClassDefFoundError("gone"))).shouldBeNull()
        }
    }
})
