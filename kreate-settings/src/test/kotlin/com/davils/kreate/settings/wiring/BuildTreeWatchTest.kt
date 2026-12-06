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

import com.davils.kreate.settings.FakeSettings
import io.kotest.assertions.throwables.shouldNotThrowAny
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import org.gradle.api.Action
import org.gradle.api.GradleException
import org.gradle.api.initialization.Settings
import org.gradle.api.internal.GradleInternal
import org.gradle.api.internal.SettingsInternal
import org.gradle.api.invocation.Gradle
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
import java.io.File
import java.lang.reflect.InaccessibleObjectException
import java.util.function.Consumer

class BuildTreeWatchTest : FunSpec({

    fun buildOf(isLoaded: Boolean): Pair<BuildState, GradleInternal> {
        val model = mockk<GradleInternal>(relaxed = true)
        val build = mockk<BuildState>()
        every { build.buildRootDir } returns File("build")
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
        val (missed, _) = buildOf(isLoaded = false)
        every { missed.buildRootDir } returns File("missed-build")
        val rootModel = mockk<GradleInternal>()
        every { rootModel.extensions } returns FakeSettings.fakeExtensions()
        val rootSettings = mockk<SettingsInternal>()
        every { rootModel.settings } throws IllegalStateException("The settings are not yet available.")
        val projectsLoaded = slot<Action<Gradle>>()
        every { rootModel.projectsLoaded(capture(projectsLoaded)) } returns Unit
        val root = mockk<RootBuildState>()
        every { root.mutableModel } returns rootModel
        every { root.buildRootDir } returns File("root-build")
        val loadedSettings = mockk<SettingsInternal>()
        every { loadedModel.settings } returns loadedSettings
        val known = mutableListOf<BuildState>(root, loaded, pending)
        val registry = mockk<BuildStateRegistry>()
        every { registry.rootBuild } returns root
        every { registry.visitBuilds(any()) } answers {
            val visitor = firstArg<Consumer<BuildState>>()
            known.toList().forEach(visitor::accept)
        }
        val listeners = mockk<ListenerManager>()
        val listener = slot<Any>()
        every { listeners.addListener(capture(listener)) } returns Unit
        val rules = mockk<CompositeRules>(relaxed = true)
        val watch = BuildTreeWatch(registry, listeners)

        watch.start(rules)

        test("knows the directory of the root build") {
            watch.rootDirectory shouldBe File("root-build")
        }

        test("checks a build Gradle configured before the watch began at once") {
            verify { rules.checkConfigured(loadedSettings) }
        }

        test("protects a known build before its settings script runs and checks it afterwards") {
            val before = slot<Action<Settings>>()
            val after = slot<Action<Settings>>()
            verify { pendingModel.beforeSettings(capture(before)) }
            verify { pendingModel.settingsEvaluated(capture(after)) }
            val settings = mockk<Settings>()

            before.captured.execute(settings)
            after.captured.execute(settings)

            verify { rules.protect(settings) }
            verify { rules.check(settings) }
        }

        test("protects and checks a build added later") {
            known.add(added)
            (listener.captured as BuildAddedListener).buildAdded(added)

            verify { addedModel.beforeSettings(any<Action<Settings>>()) }
            verify { addedModel.settingsEvaluated(any<Action<Settings>>()) }
        }

        test("leaves the root build to its own plugin") {
            verify(exactly = 0) { rules.checkConfigured(match { it !== loadedSettings }) }
        }

        test("starts only once per build tree") {
            watch.start(rules)
            BuildTreeWatch(registry, listeners).start(rules)

            verify(exactly = 1) { listeners.addListener(any()) }
        }

        test("leaves the root build to be checked once its settings are available") {
            verify(exactly = 0) { rules.checkRoot(any()) }
        }

        test("passes its self-test while it has seen every build") {
            every { rootModel.settings } returns rootSettings

            shouldNotThrowAny { projectsLoaded.captured.execute(rootModel) }
        }

        test("checks once the root build has loaded its projects that it protects itself") {
            every { rootModel.settings } returns rootSettings

            projectsLoaded.captured.execute(rootModel)

            verify { rules.checkRoot(rootSettings) }
        }

        test("fails its self-test when Gradle added a build it was not told about") {
            known.add(missed)

            val failure = shouldThrow<GradleException> { watch.requireComplete() }

            failure.message.orEmpty() shouldContain "missed-build"
        }
    }

    context("watching a composite whose root build has evaluated its settings") {

        test("checks at once that the root build protects itself") {
            val rootSettings = mockk<SettingsInternal>()
            val rootModel = mockk<GradleInternal>(relaxed = true)
            every { rootModel.extensions } returns FakeSettings.fakeExtensions()
            every { rootModel.settings } returns rootSettings
            val root = mockk<RootBuildState>()
            every { root.mutableModel } returns rootModel
            val registry = mockk<BuildStateRegistry>(relaxed = true)
            every { registry.rootBuild } returns root
            val rules = mockk<CompositeRules>(relaxed = true)
            every { rules.checkRoot(rootSettings) } throws GradleException("unprotected root")

            val failure = shouldThrow<GradleException> { BuildTreeWatch(registry, mockk(relaxed = true)).start(rules) }

            failure.message shouldBe "unprotected root"
            verify(exactly = 0) { registry.visitBuilds(any()) }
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
