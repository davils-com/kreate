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

package com.davils.kreate.settings

import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import org.gradle.api.Action
import org.gradle.api.Plugin
import org.gradle.api.artifacts.ConfigurationContainer
import org.gradle.api.artifacts.dsl.RepositoryHandler
import org.gradle.api.artifacts.repositories.ArtifactRepository
import org.gradle.api.artifacts.verification.DependencyVerificationMode
import org.gradle.api.initialization.ProjectDescriptor
import org.gradle.api.initialization.Settings
import org.gradle.api.initialization.dsl.ScriptHandler
import org.gradle.api.initialization.resolve.DependencyResolutionManagement
import org.gradle.api.initialization.resolve.RepositoriesMode
import org.gradle.api.internal.GradleInternal
import org.gradle.api.internal.StartParameterInternal
import org.gradle.api.invocation.Gradle
import org.gradle.api.invocation.GradleLifecycle
import org.gradle.api.plugins.ExtensionContainer
import org.gradle.api.plugins.ExtraPropertiesExtension
import org.gradle.api.plugins.PluginContainer
import org.gradle.api.provider.Property
import org.gradle.api.provider.ProviderFactory
import org.gradle.internal.build.BuildState
import org.gradle.internal.build.RootBuildState
import org.gradle.internal.service.ServiceRegistry
import org.gradle.plugin.management.PluginManagementSpec
import org.gradle.testfixtures.ProjectBuilder
import java.io.File

internal class FakeSettings(
    providers: ProviderFactory,
    gradleUserHome: File,
    settingsDirectory: File,
    repositoriesMode: RepositoriesMode = RepositoriesMode.PREFER_PROJECT,
    writesLocks: Boolean = false,
    writtenVerifications: List<String> = emptyList(),
    verificationMode: DependencyVerificationMode = DependencyVerificationMode.STRICT,
    parent: GradleInternal? = null
) {
    val lifecycle: GradleLifecycle = mockk(relaxed = true)

    val extensions: ExtensionContainer = mockk()

    val resolutionRepositories: RepositoryHandler = mockk(relaxed = true)

    val pluginRepositories: RepositoryHandler = mockk(relaxed = true)

    val resolutionExclusion = slot<Action<in ArtifactRepository>>()

    val pluginExclusion = slot<Action<in ArtifactRepository>>()

    val buildscriptRepositories: RepositoryHandler = mockk(relaxed = true)

    val buildscriptExclusion = slot<Action<in ArtifactRepository>>()

    val buildscriptConfigurations: ConfigurationContainer = mockk()

    val gradle: GradleInternal = mockk()

    val appliedPlugins: MutableMap<String, Plugin<*>> = mutableMapOf()

    val listeners: MutableList<Any> = mutableListOf()

    private val evaluated: MutableList<Action<in Settings>> = mutableListOf()

    val settings: Settings = mockk()

    init {
        val startParameter = mockk<StartParameterInternal>()
        every { startParameter.isWriteDependencyLocks } returns writesLocks
        every { startParameter.writeDependencyVerifications } returns writtenVerifications
        every { startParameter.dependencyVerificationMode } returns verificationMode

        every { gradle.settingsEvaluated(any<Action<in Settings>>()) } answers { evaluated.add(firstArg()) }
        every { gradle.addListener(any()) } answers { listeners.add(firstArg()) }
        every { gradle.extensions } returns fakeExtensions()
        every { gradle.gradleUserHomeDir } returns gradleUserHome
        every { gradle.lifecycle } returns lifecycle
        every { gradle.parent } returns parent
        val throughGradleBridge: Gradle = gradle
        every { throughGradleBridge.parent } returns parent
        every { gradle.startParameter } returns startParameter
        every { throughGradleBridge.startParameter } returns startParameter
        every { gradle.services } answers { treeServices }

        val owner: BuildState = parent?.let { mockk<BuildState>() } ?: mockk<RootBuildState>()
        every { gradle.owner } returns owner

        val pluginContainer = mockk<PluginContainer>()
        every { pluginContainer.findPlugin(any<String>()) } answers { appliedPlugins[firstArg()] }
        every { settings.plugins } returns pluginContainer

        val mode = mockk<Property<RepositoriesMode>>()
        every { mode.get() } returns repositoriesMode
        val resolution = mockk<DependencyResolutionManagement>()
        every { resolution.repositories } returns resolutionRepositories
        every { resolution.repositoriesMode } returns mode
        every { resolutionRepositories.configureEach(capture(resolutionExclusion)) } returns Unit
        every { resolutionRepositories.isEmpty() } returns true
        every { resolutionRepositories.findByName(any()) } returns null

        val plugins = mockk<PluginManagementSpec>()
        every { plugins.repositories } returns pluginRepositories
        every { pluginRepositories.configureEach(capture(pluginExclusion)) } returns Unit

        every { settings.extensions } returns extensions
        every { settings.gradle } returns gradle
        every { settings.providers } returns providers
        every { settings.settingsDir } returns settingsDirectory
        every { settings.rootDir } returns settingsDirectory
        val buildscript = mockk<ScriptHandler>()
        every { buildscript.repositories } returns buildscriptRepositories
        every { buildscriptRepositories.configureEach(capture(buildscriptExclusion)) } returns Unit
        every { buildscriptConfigurations.findByName(any()) } returns null
        every { buildscript.configurations } returns buildscriptConfigurations
        every { settings.buildscript } returns buildscript
        every { settings.startParameter } returns startParameter
        every { settings.dependencyResolutionManagement } returns resolution
        every { settings.pluginManagement } returns plugins
        val nested = descriptorOf(":a", descriptorOf(":a:x"))
        every { settings.rootProject } returns descriptorOf(":", descriptorOf(":b"), nested)
    }

    fun evaluate() {
        evaluated.toList().forEach { action -> action.execute(settings) }
    }

    private fun descriptorOf(path: String, vararg children: ProjectDescriptor): ProjectDescriptor {
        val descriptor = mockk<ProjectDescriptor>()
        every { descriptor.path } returns path
        every { descriptor.name } returns path.substringAfterLast(':').ifEmpty { "root" }
        every { descriptor.children } returns children.toSet()
        return descriptor
    }

    companion object {
        private val treeServices: ServiceRegistry by lazy {
            val project = ProjectBuilder.builder().build()
            (project.gradle as GradleInternal).services
        }

        fun fakeExtensions(): ExtensionContainer {
            val values = mutableMapOf<String, Any>()
            val extras = mockk<ExtraPropertiesExtension>()
            every { extras.has(any()) } answers { firstArg<String>() in values }
            every { extras.get(any()) } answers { values[firstArg()] }
            every { extras.set(any(), any()) } answers { values[firstArg()] = secondArg<Any>() }
            every { extras.properties } answers { values.toMap() }
            val extensions = mockk<ExtensionContainer>()
            every { extensions.extraProperties } returns extras
            return extensions
        }
    }
}
