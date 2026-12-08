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
package com.davils.kreate.toolchain.wiring

import com.davils.kreate.host.HostPlatform
import com.davils.kreate.settings.NativeToolchainNames
import com.davils.kreate.toolchain.ToolchainTaskNames
import com.davils.kreate.toolchain.konan.KonanHost
import com.davils.kreate.toolchain.task.NativeToolchainGuard
import com.davils.kreate.toolchain.task.NativeToolchainInstall
import org.gradle.api.Project
import org.gradle.api.artifacts.component.ModuleComponentIdentifier
import org.gradle.api.artifacts.result.ResolvedArtifactResult
import org.gradle.api.tasks.TaskProvider
import org.jetbrains.kotlin.gradle.plugin.getKotlinPluginVersion
import org.jetbrains.kotlin.gradle.tasks.CInteropProcess
import org.jetbrains.kotlin.gradle.tasks.KotlinNativeCompile
import org.jetbrains.kotlin.gradle.tasks.KotlinNativeLink

private const val DOWNLOAD_DISTRIBUTION_TASK: String = "downloadKotlinNativeDistribution"

private const val INSTALLATION_SERVICE: String = "kreateNativeToolchainInstallation"

private const val AIRPLANE_MODE: String = "-Xoverride-konan-properties=airplaneMode=true"

private const val DECLARED: String = "true"

internal fun Project.installNativeToolchain(currentHost: KonanHost? = KonanHost.forPlatform(HostPlatform.current())) {
    val targets = nativeTargetNames()
    if (targets.isEmpty()) return

    val repositoryMissing = isToolchainRepositoryMissing()
    val request = ToolchainRequest(
        kotlinVersion = getKotlinPluginVersion(),
        targets = targets,
        readingHost = currentHost ?: KonanHost.LINUX_X64,
        repositoryMissing = repositoryMissing
    )
    registerToolchainSources(request)

    val install = registerInstall(currentHost, repositoryMissing)
    val guard = registerGuard(install)
    val audit = registerAudit()
    runBeforeNativeTools(install, guard)
    auditAfterNativeTools(audit)
}

private fun Project.isToolchainRepositoryMissing(): Boolean {
    val settingsDeclaration = extensions.extraProperties.properties[NativeToolchainNames.SETTINGS_DECLARATION_PROPERTY]
    if (settingsDeclaration == null) return true

    val declaredInSettings = settingsDeclaration.toString() == DECLARED
    val declaredInProject = repositories.findByName(NativeToolchainNames.REPOSITORY_NAME) != null
    return !declaredInSettings && !declaredInProject
}

private fun Project.registerInstall(
    host: KonanHost?,
    repositoryMissing: Boolean
): TaskProvider<NativeToolchainInstall> {
    val installation = gradle.sharedServices.registerIfAbsent(INSTALLATION_SERVICE, ToolchainInstallation::class.java) {
        maxParallelUsages.set(1)
    }
    val dependenciesDirectory = konanDependenciesDirectory()

    return tasks.register(ToolchainTaskNames.INSTALL, NativeToolchainInstall::class.java) {
        this.repositoryMissing.set(repositoryMissing)
        hostSupported.set(host != null)
        host?.let { supported -> installsFrom(toolchainConfigurationName(supported)) }
        this.dependenciesDirectory.set(dependenciesDirectory)
        usesService(installation)
    }
}

private fun NativeToolchainInstall.installsFrom(configurationName: String) {
    val toolchain = project.configurations.named(configurationName)
    val artifacts = toolchain.flatMap { configuration -> configuration.incoming.artifacts.resolvedArtifacts }
    archiveNames.set(artifacts.map { resolved -> resolved.map(::archiveNameOf) })
    archiveFiles.set(artifacts.map { resolved -> resolved.map { artifact -> artifact.file } })
}

private fun Project.registerGuard(install: TaskProvider<NativeToolchainInstall>): TaskProvider<NativeToolchainGuard> {
    val dependenciesDirectory = konanDependenciesDirectory()
    return tasks.register(ToolchainTaskNames.GUARD, NativeToolchainGuard::class.java) {
        this.dependenciesDirectory.set(dependenciesDirectory)
        dependsOn(install)
        mustRunAfter(tasks.matching { task -> task.name == DOWNLOAD_DISTRIBUTION_TASK })
    }
}

private fun Project.registerAudit(): TaskProvider<NativeToolchainGuard> {
    val dependenciesDirectory = konanDependenciesDirectory()
    return tasks.register(ToolchainTaskNames.AUDIT, NativeToolchainGuard::class.java) {
        this.dependenciesDirectory.set(dependenciesDirectory)
        mustRunAfter(tasks.withType(CInteropProcess::class.java))
        mustRunAfter(tasks.withType(KotlinNativeCompile::class.java))
        mustRunAfter(tasks.withType(KotlinNativeLink::class.java))
    }
}

private fun Project.auditAfterNativeTools(audit: TaskProvider<NativeToolchainGuard>) {
    tasks.withType(CInteropProcess::class.java).configureEach { finalizedBy(audit) }
    tasks.withType(KotlinNativeCompile::class.java).configureEach { finalizedBy(audit) }
    tasks.withType(KotlinNativeLink::class.java).configureEach { finalizedBy(audit) }
}

private fun archiveNameOf(artifact: ResolvedArtifactResult): String {
    val component = artifact.id.componentIdentifier
    return (component as ModuleComponentIdentifier).module
}

private fun Project.runBeforeNativeTools(
    install: TaskProvider<NativeToolchainInstall>,
    guard: TaskProvider<NativeToolchainGuard>
) {
    tasks.matching { task -> task.name == DOWNLOAD_DISTRIBUTION_TASK }.configureEach { dependsOn(install) }
    tasks.withType(CInteropProcess::class.java).configureEach { dependsOn(guard) }
    tasks.withType(KotlinNativeCompile::class.java).configureEach {
        dependsOn(guard)
        compilerOptions.freeCompilerArgs.add(AIRPLANE_MODE)
    }
    tasks.withType(KotlinNativeLink::class.java).configureEach {
        dependsOn(guard)
        toolOptions.freeCompilerArgs.add(AIRPLANE_MODE)
    }
}
