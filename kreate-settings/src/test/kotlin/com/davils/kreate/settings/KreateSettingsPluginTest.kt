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

import com.davils.kreate.settings.local.LocalLibrary
import com.davils.kreate.settings.local.LocalModule
import com.davils.kreate.settings.local.LocalWorkspace
import com.davils.kreate.settings.local.MAVEN_REPO_LOCAL_PROPERTY
import com.davils.kreate.settings.local.TRUST_RULE_REASON
import com.davils.kreate.settings.local.TRUST_RULE_XML
import com.davils.kreate.settings.local.fakeProviders
import com.davils.kreate.settings.local.freshDirectory
import com.davils.kreate.settings.wiring.LocalCiGuardAction
import com.davils.kreate.settings.wiring.LocalOriginCheck
import com.davils.kreate.settings.wiring.LocalResolutionAction
import com.davils.kreate.settings.wiring.LocalRouteAction
import com.davils.kreate.settings.wiring.NativeToolchainDeclarationAction
import com.davils.kreate.settings.wiring.ProjectRepositoryExclusionAction
import com.davils.kreate.settings.wiring.RemoteRepositoryExclusion
import com.davils.kreate.settings.wiring.WorkspaceMembersAction
import com.davils.kreate.settings.wiring.moduleOf
import com.davils.kreate.settings.wiring.resolvedDependencies
import com.davils.kreate.settings.wiring.resolvesClasspath
import io.kotest.assertions.throwables.shouldNotThrowAny
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.engine.spec.tempdir
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.types.shouldBeInstanceOf
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import org.gradle.api.Action
import org.gradle.api.GradleException
import org.gradle.api.IsolatedAction
import org.gradle.api.Project
import org.gradle.api.artifacts.Configuration
import org.gradle.api.artifacts.DependencySubstitution
import org.gradle.api.artifacts.ResolutionStrategy
import org.gradle.api.artifacts.ResolvableDependencies
import org.gradle.api.artifacts.component.ModuleComponentSelector
import org.gradle.api.artifacts.dsl.RepositoryHandler
import org.gradle.api.artifacts.repositories.IvyArtifactRepository
import org.gradle.api.artifacts.repositories.MavenArtifactRepository
import org.gradle.api.artifacts.verification.DependencyVerificationMode
import org.gradle.api.initialization.resolve.RepositoriesMode
import org.gradle.api.internal.GradleInternal
import org.gradle.api.internal.StartParameterInternal
import org.gradle.api.invocation.Gradle
import org.gradle.api.provider.ProviderFactory
import org.gradle.internal.build.RootBuildState
import org.gradle.testfixtures.ProjectBuilder
import java.io.File

class KreateSettingsPluginTest : FunSpec({

    val workspace = tempdir()

    val published = LocalWorkspace(
        listOf(
            LocalLibrary(
                library = "core",
                group = "com.example",
                repository = File("/workspace/core"),
                version = "1.0.0-local-SNAPSHOT",
                publishedAt = null,
                kreateVersion = "3.2.0",
                modules = listOf(LocalModule(group = "com.example", name = "core"))
            )
        )
    )

    fun extension(): KreateSettingsExtension {
        val builder = ProjectBuilder.builder()
        val project = builder.withProjectDir(workspace.freshDirectory("project")).build()
        return project.objects.newInstance(KreateSettingsExtension::class.java)
    }

    fun publishedProviders(repository: File, environment: Map<String, String> = emptyMap()): ProviderFactory =
        fakeProviders(
            environment = environment,
            systemProperties = mapOf(MAVEN_REPO_LOCAL_PROPERTY to repository.path),
            workspace = published
        )

    fun applied(
        extension: KreateSettingsExtension,
        providers: ProviderFactory,
        repositoriesMode: RepositoriesMode = RepositoriesMode.PREFER_PROJECT,
        settingsDirectory: File = workspace.freshDirectory("settings"),
        writesLocks: Boolean = false,
        writtenVerifications: List<String> = emptyList(),
        verificationMode: DependencyVerificationMode = DependencyVerificationMode.STRICT,
        parent: GradleInternal? = null,
        classpath: ResolvableDependencies? = null,
        isClasspathDeclared: Boolean = true
    ): FakeSettings {
        val fake = FakeSettings(
            providers = providers,
            gradleUserHome = workspace.freshDirectory("home"),
            settingsDirectory = settingsDirectory,
            repositoriesMode = repositoriesMode,
            writesLocks = writesLocks,
            writtenVerifications = writtenVerifications,
            verificationMode = verificationMode,
            parent = parent
        )
        every { fake.extensions.create("kreateSettings", KreateSettingsExtension::class.java, *anyVararg()) } returns
            extension
        classpath?.let { dependencies -> fake.resolvesClasspath(dependencies, isClasspathDeclared) }
        KreateSettingsPlugin().apply(fake.settings)
        return fake
    }

    fun rootBuild(): GradleInternal {
        val startParameter = mockk<StartParameterInternal>()
        every { startParameter.isWriteDependencyLocks } returns false
        every { startParameter.writeDependencyVerifications } returns emptyList()
        val root = mockk<GradleInternal>()
        every { root.parent } returns null
        val rootThroughGradleBridge: Gradle = root
        every { rootThroughGradleBridge.parent } returns null
        every { root.startParameter } returns startParameter
        every { rootThroughGradleBridge.startParameter } returns startParameter
        every { root.extensions } returns FakeSettings.fakeExtensions()
        return root
    }

    fun beforeProjectActions(fake: FakeSettings): List<IsolatedAction<in Project>> {
        val captured = mutableListOf<IsolatedAction<in Project>>()
        verify { fake.lifecycle.beforeProject(capture(captured)) }
        return captured
    }

    fun resolutionOf(fake: FakeSettings): LocalResolutionAction {
        val resolutions = beforeProjectActions(fake).filterIsInstance<LocalResolutionAction>()
        return resolutions.single()
    }

    fun substitutionOf(fake: FakeSettings): Action<in DependencySubstitution> {
        val project = mockk<Project>(relaxed = true)
        val each = slot<Action<in Configuration>>()
        every { project.configurations.configureEach(capture(each)) } returns Unit
        resolutionOf(fake).execute(project)

        val configuration = mockk<Configuration>(relaxed = true)
        val strategyAction = slot<Action<in ResolutionStrategy>>()
        every { configuration.resolutionStrategy(capture(strategyAction)) } returns configuration
        each.captured.execute(configuration)

        val strategy = mockk<ResolutionStrategy>(relaxed = true)
        val rule = slot<Action<in DependencySubstitution>>()
        every { strategy.dependencySubstitution.all(capture(rule)) } returns mockk()
        strategyAction.captured.execute(strategy)
        return rule.captured
    }

    fun requestOf(name: String): DependencySubstitution {
        val requested = mockk<ModuleComponentSelector>()
        every { requested.group } returns "com.example"
        every { requested.module } returns name
        every { requested.version } returns "1.0.0"
        val substitution = mockk<DependencySubstitution>(relaxed = true)
        every { substitution.requested } returns requested
        return substitution
    }

    fun verificationMetadata(directory: File, trust: String) {
        val metadata = File(directory, "gradle/verification-metadata.xml")
        metadata.parentFile.mkdirs()
        metadata.writeText(
            """
                <?xml version="1.0" encoding="UTF-8"?>
                <verification-metadata xmlns="https://schema.gradle.org/dependency-verification">
                   <configuration>
                      <verify-metadata>true</verify-metadata>
                      <verify-signatures>true</verify-signatures>
                      <trusted-artifacts>
                         $trust
                      </trusted-artifacts>
                   </configuration>
                </verification-metadata>
            """.trimIndent()
        )
    }

    context("applying the plugin") {

        test("registers the kreateSettings extension and attaches the local mode to it") {
            val created = extension()
            val fake = applied(created, fakeProviders())

            verify { fake.extensions.create("kreateSettings", KreateSettingsExtension::class.java, *anyVararg()) }
            created.state.shouldNotBeNull()
        }

        test("excludes local versions from every repository of the settings at once") {
            val fake = applied(extension(), fakeProviders())

            fake.resolutionExclusion.captured.shouldBeInstanceOf<RemoteRepositoryExclusion>()
            fake.pluginExclusion.captured.shouldBeInstanceOf<RemoteRepositoryExclusion>()
        }

        test("checks where every local version the build resolves came from") {
            val fake = applied(extension(), fakeProviders())

            fake.listeners.filterIsInstance<LocalOriginCheck>().size shouldBe 1
        }

        test("checks where every local version its own settings script resolved came from") {
            val local = moduleOf("com.davils", "victim", "1.1.0-local-SNAPSHOT")
            val jar = File(workspace.freshDirectory("cache"), "victim-1.1.0-local-SNAPSHOT.jar")
            val classpath = resolvedDependencies(listOf(local), mapOf(local to listOf(jar)))

            val failure = shouldThrow<GradleException> { applied(extension(), fakeProviders(), classpath = classpath) }

            failure.message.orEmpty() shouldContain "com.davils:victim:1.1.0-local-SNAPSHOT"
        }

        test("checks a settings classpath still empty at apply once the settings script was evaluated") {
            val local = moduleOf("com.davils", "victim", "1.1.0-local-SNAPSHOT")
            val jar = File(workspace.freshDirectory("cache"), "victim-1.1.0-local-SNAPSHOT.jar")
            val classpath = resolvedDependencies(listOf(local), mapOf(local to listOf(jar)))

            val fake = applied(
                extension(),
                fakeProviders(),
                classpath = classpath,
                isClasspathDeclared = false
            )

            verify(exactly = 0) { classpath.resolutionResult }
            val failure = shouldThrow<GradleException> { fake.evaluate() }
            failure.message.orEmpty() shouldContain "com.davils:victim:1.1.0-local-SNAPSHOT"
        }

        test("defers everything else until the settings script was evaluated") {
            val fake = applied(extension(), publishedProviders(workspace.freshDirectory()))

            beforeProjectActions(fake).map { action -> action::class } shouldBe
                listOf(ProjectRepositoryExclusionAction::class)
        }

        test("excludes local versions from the repositories of the settings script and of every project") {
            val fake = applied(extension(), fakeProviders())

            fake.pluginExclusion.captured.shouldBeInstanceOf<RemoteRepositoryExclusion>()
            fake.resolutionExclusion.captured.shouldBeInstanceOf<RemoteRepositoryExclusion>()
            fake.buildscriptExclusion.isCaptured shouldBe false
        }
    }

    context("once the settings were evaluated") {

        test("shares the paths of every project with the root project, sorted and nested") {
            val fake = applied(extension(), fakeProviders())

            fake.evaluate()

            val action = beforeProjectActions(fake).single { candidate -> candidate is WorkspaceMembersAction }
            val builder = ProjectBuilder.builder()
            val root = builder.withProjectDir(workspace.freshDirectory("root")).build()
            action.execute(root)
            root.extensions.extraProperties.get("kreate.workspace.members") shouldBe ":,:a,:a:x,:b"
        }

        test("shares how the build reaches the local repository with the root project") {
            val fake = applied(extension(), fakeProviders(), RepositoriesMode.FAIL_ON_PROJECT_REPOS)

            fake.evaluate()

            val action = beforeProjectActions(fake).single { candidate -> candidate is LocalRouteAction }
            val builder = ProjectBuilder.builder()
            val root = builder.withProjectDir(workspace.freshDirectory("root")).build()
            action.execute(root)
            root.extensions.extraProperties.get("kreate.local.repository.route") shouldBe "UNREACHABLE"
        }

        mapOf(true to "true", false to "false").forEach { (declared, shared) ->
            test("tells every project whether the settings declare the toolchain repository, here $declared") {
                val fake = applied(extension(), fakeProviders())
                val repository = mockk<IvyArtifactRepository>().takeIf { declared }
                every { fake.resolutionRepositories.findByName("KotlinNativeToolchain") } returns repository

                fake.evaluate()

                val action = beforeProjectActions(fake).single { it is NativeToolchainDeclarationAction }
                val builder = ProjectBuilder.builder()
                val project = builder.withProjectDir(workspace.freshDirectory("project")).build()
                action.execute(project)
                project.extensions.extraProperties.get("kreate.nativeToolchainRepository.declared") shouldBe shared
            }
        }

        test("points every project at the Kreate data directory of Kotlin/Native before its plugins apply") {
            val fake = applied(extension(), fakeProviders())

            fake.evaluate()

            val action = beforeProjectActions(fake).single { it is NativeToolchainDeclarationAction }
            val builder = ProjectBuilder.builder()
            val project = builder.withProjectDir(workspace.freshDirectory("project")).build()
            action.execute(project)
            val expected = File(project.gradle.gradleUserHomeDir, "kreate/konan").absolutePath
            project.extensions.extraProperties.get("konan.data.dir") shouldBe expected
        }

        test("does nothing when the repository switched local mode off") {
            val disabled = extension()
            disabled.enabled.set(false)
            val fake = applied(disabled, publishedProviders(workspace.freshDirectory()))

            fake.evaluate()

            beforeProjectActions(fake).filterIsInstance<LocalResolutionAction>() shouldBe emptyList()
            verify(exactly = 0) { fake.lifecycle.afterProject(any()) }
        }

        test("does nothing when nothing is published") {
            val fake = applied(extension(), fakeProviders())

            fake.evaluate()

            beforeProjectActions(fake).filterIsInstance<LocalResolutionAction>() shouldBe emptyList()
            verify(exactly = 0) { fake.lifecycle.afterProject(any()) }
        }

        test("fails in CI when the runner carries local state") {
            val fake = applied(extension(), publishedProviders(workspace.freshDirectory(), mapOf("CI" to "true")))

            val failure = shouldThrow<GradleException> { fake.evaluate() }

            failure.message.orEmpty() shouldContain "while running in CI"
        }

        test("guards every project against local versions in CI, even with local mode switched off") {
            val disabled = extension()
            disabled.enabled.set(false)
            val fake = applied(disabled, fakeProviders(environment = mapOf("GITHUB_ACTIONS" to "true")))

            fake.evaluate()

            beforeProjectActions(fake).filterIsInstance<LocalCiGuardAction>().size shouldBe 1
        }

        test("fails in CI while the metadata still admits local builds") {
            val directory = workspace.freshDirectory("settings")
            verificationMetadata(directory, TRUST_RULE_XML)
            val providers = fakeProviders(environment = mapOf("GITHUB_ACTIONS" to "true"))
            val fake = applied(extension(), providers, settingsDirectory = directory)

            val failure = shouldThrow<GradleException> { fake.evaluate() }

            failure.message.orEmpty() shouldContain "refuses to build in CI, detected by GITHUB_ACTIONS"
            failure.message.orEmpty() shouldContain "admits local builds"
        }

        test("fails in CI while the metadata carries a variant of the rule") {
            val directory = workspace.freshDirectory("settings")
            verificationMetadata(directory, TRUST_RULE_XML.replace(TRUST_RULE_REASON, "r"))
            val providers = fakeProviders(environment = mapOf("CI" to "1"))
            val fake = applied(extension(), providers, settingsDirectory = directory)

            val failure = shouldThrow<GradleException> { fake.evaluate() }

            failure.message.orEmpty() shouldContain "refuses to build in CI, detected by CI"
            failure.message.orEmpty() shouldContain "admits local builds"
        }

        test("fails in CI while the metadata admits local builds of a build a GradleBuild task runs") {
            val directory = workspace.freshDirectory("settings")
            verificationMetadata(directory, TRUST_RULE_XML)
            val providers = fakeProviders(environment = mapOf("GITHUB_ACTIONS" to "true"))
            val fake = applied(extension(), providers, settingsDirectory = directory, parent = rootBuild())
            every { fake.gradle.owner } returns mockk<RootBuildState>()

            val failure = shouldThrow<GradleException> { fake.evaluate() }

            failure.message.orEmpty() shouldContain "refuses to build in CI, detected by GITHUB_ACTIONS"
        }

        test("leaves the CI refusal to the root build when this is an included build") {
            val directory = workspace.freshDirectory("settings")
            verificationMetadata(directory, TRUST_RULE_XML)
            val providers = fakeProviders(environment = mapOf("GITHUB_ACTIONS" to "true"))
            val fake = applied(extension(), providers, settingsDirectory = directory, parent = rootBuild())

            shouldNotThrowAny { fake.evaluate() }
        }

        test("lets a CI job regenerate the metadata, which keeps the rule") {
            val directory = workspace.freshDirectory("settings")
            verificationMetadata(directory, TRUST_RULE_XML)
            val providers = fakeProviders(environment = mapOf("GITHUB_ACTIONS" to "true"))
            val fake = applied(
                extension(),
                providers,
                settingsDirectory = directory,
                writtenVerifications = listOf("sha256")
            )

            fake.evaluate()

            beforeProjectActions(fake).filterIsInstance<LocalCiGuardAction>().size shouldBe 1
        }

        test("builds in CI once the pipeline removed the rule") {
            val directory = workspace.freshDirectory("settings")
            verificationMetadata(directory, "")
            val providers = fakeProviders(environment = mapOf("GITHUB_ACTIONS" to "true"))
            val fake = applied(extension(), providers, settingsDirectory = directory)

            shouldNotThrowAny { fake.evaluate() }
        }

        test("leaves the rule alone outside CI") {
            val directory = workspace.freshDirectory("settings")
            verificationMetadata(directory, TRUST_RULE_XML)
            val fake = applied(extension(), fakeProviders(), settingsDirectory = directory)

            shouldNotThrowAny { fake.evaluate() }
        }

        test("installs no CI guard outside CI") {
            val fake = applied(extension(), fakeProviders())

            fake.evaluate()

            beforeProjectActions(fake).filterIsInstance<LocalCiGuardAction>() shouldBe emptyList()
        }

        test("installs the local resolution with a project repository where the build allows one") {
            val repository = workspace.freshDirectory("m2")
            val configured = extension()
            configured.repositoryName.set("Sibling")
            val fake = applied(configured, publishedProviders(repository))

            fake.evaluate()

            val repositories = mockk<RepositoryHandler>()
            val declaration = slot<Action<in MavenArtifactRepository>>()
            every { repositories.maven(capture(declaration)) } returns mockk()
            val project = mockk<Project>(relaxed = true)
            every { project.repositories } returns repositories
            resolutionOf(fake).execute(project)

            val injected = mockk<MavenArtifactRepository>(relaxed = true)
            declaration.captured.execute(injected)
            verify { injected.name = "Sibling" }
            verify { injected.setUrl(repository.absoluteFile.toURI().toString()) }
        }

        test("adds no project repository once the settings script declared the local repository") {
            val created = extension()
            val providers = publishedProviders(workspace.freshDirectory())
            val fake = applied(created, providers, RepositoriesMode.FAIL_ON_PROJECT_REPOS)
            every { fake.resolutionRepositories.maven(any<Action<in MavenArtifactRepository>>()) } returns mockk()
            created.localRepository(fake.resolutionRepositories)

            fake.evaluate()

            val project = mockk<Project>(relaxed = true)
            resolutionOf(fake).execute(project)
            verify(exactly = 0) { project.repositories }
        }

        test("leaves dependency locking to each configuration") {
            val fake = applied(extension(), publishedProviders(workspace.freshDirectory()))

            fake.evaluate()

            verify(exactly = 0) { fake.lifecycle.afterProject(any<IsolatedAction<in Project>>()) }
        }
    }

    context("refusing a setup that cannot work") {

        test("fails with the snippet when project repositories are rejected and the script declares none") {
            val fake = applied(
                extension(),
                publishedProviders(workspace.freshDirectory()),
                RepositoriesMode.FAIL_ON_PROJECT_REPOS
            )

            val failure = shouldThrow<GradleException> { fake.evaluate() }

            failure.message.orEmpty() shouldContain "cannot reach the local repository"
            failure.message.orEmpty() shouldContain "FAIL_ON_PROJECT_REPOS"
            failure.message.orEmpty() shouldContain "rejects"
            failure.message.orEmpty() shouldContain "kreateSettings.localRepository(this)"
        }

        test("fails as well when project repositories are ignored") {
            val fake = applied(
                extension(),
                publishedProviders(workspace.freshDirectory()),
                RepositoriesMode.PREFER_SETTINGS
            )

            val failure = shouldThrow<GradleException> { fake.evaluate() }

            failure.message.orEmpty() shouldContain "ignores"
        }

        test("refuses to write lock files once a resolution reaches a local build") {
            val fake = applied(extension(), publishedProviders(workspace.freshDirectory()), writesLocks = true)

            shouldNotThrowAny { fake.evaluate() }
            val failure = shouldThrow<GradleException> { substitutionOf(fake).execute(requestOf("core")) }

            failure.message.orEmpty() shouldContain "Refusing --write-locks"
            failure.message.orEmpty() shouldContain "com.example:core:1.0.0-local-SNAPSHOT"
        }

        test("refuses to write verification metadata once a resolution reaches a local build") {
            val fake = applied(
                extension(),
                publishedProviders(workspace.freshDirectory()),
                writtenVerifications = listOf("sha256")
            )

            shouldNotThrowAny { fake.evaluate() }
            val failure = shouldThrow<GradleException> { substitutionOf(fake).execute(requestOf("core")) }

            failure.message.orEmpty() shouldContain "Refusing --write-verification-metadata"
        }

        test("writes lock files of every resolution that never reaches a local build") {
            val fake = applied(extension(), publishedProviders(workspace.freshDirectory()), writesLocks = true)

            fake.evaluate()

            shouldNotThrowAny { substitutionOf(fake).execute(requestOf("unrelated")) }
        }

        test("fails with the trust rule when the verification metadata lacks it") {
            val directory = workspace.freshDirectory("verified")
            verificationMetadata(directory, """<trust file=".*-sources[.]jar" regex="true"/>""")
            val providers = publishedProviders(workspace.freshDirectory())
            val fake = applied(extension(), providers, settingsDirectory = directory)

            val failure = shouldThrow<GradleException> { fake.evaluate() }

            failure.message.orEmpty() shouldContain "has no trust rule for local builds"
            failure.message.orEmpty() shouldContain TRUST_RULE_XML
        }

        test("fails when the verification metadata cannot be read") {
            val directory = workspace.freshDirectory("garbled")
            File(directory, "gradle").mkdirs()
            File(directory, "gradle/verification-metadata.xml").writeText("<verification-metadata>")
            val providers = publishedProviders(workspace.freshDirectory())
            val fake = applied(extension(), providers, settingsDirectory = directory)

            val failure = shouldThrow<GradleException> { fake.evaluate() }

            failure.message.orEmpty() shouldContain "cannot be read"
        }

        test("accepts verification metadata that carries the rule") {
            val directory = workspace.freshDirectory("admitted")
            verificationMetadata(directory, TRUST_RULE_XML)
            val providers = publishedProviders(workspace.freshDirectory())
            val fake = applied(extension(), providers, settingsDirectory = directory)

            fake.evaluate()

            resolutionOf(fake).shouldBeInstanceOf<LocalResolutionAction>()
        }

        test("leaves the trust rule to the root build when this is an included build") {
            val directory = workspace.freshDirectory("included")
            verificationMetadata(directory, "")
            val fake = applied(
                extension(),
                publishedProviders(workspace.freshDirectory()),
                settingsDirectory = directory,
                parent = rootBuild()
            )

            fake.evaluate()

            resolutionOf(fake).shouldBeInstanceOf<LocalResolutionAction>()
        }

        test("leaves the trust rule alone when dependency verification is off") {
            val directory = workspace.freshDirectory("unverified")
            verificationMetadata(directory, "")
            val fake = applied(
                extension(),
                publishedProviders(workspace.freshDirectory()),
                settingsDirectory = directory,
                verificationMode = DependencyVerificationMode.OFF
            )

            fake.evaluate()

            resolutionOf(fake).shouldBeInstanceOf<LocalResolutionAction>()
        }
    }
})
