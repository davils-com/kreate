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

import com.davils.kreate.platform.wiring.SharedHierarchy
import com.davils.kreate.platform.wiring.isPosix
import com.davils.kreate.testing.TestSuiteExtension
import com.davils.kreate.testing.suite.SuitePlatform
import com.davils.kreate.testing.suite.implementationName
import com.davils.kreate.testing.suite.jvmAndNativeSourceSetName
import com.davils.kreate.testing.suite.posixSourceSetName
import com.davils.kreate.testing.suite.sharedSourceSetName
import org.gradle.api.GradleException
import org.gradle.api.Project
import org.gradle.api.Task
import org.gradle.api.tasks.TaskProvider
import org.jetbrains.kotlin.gradle.dsl.KotlinMultiplatformExtension
import org.jetbrains.kotlin.gradle.plugin.ExecutionTaskHolder
import org.jetbrains.kotlin.gradle.plugin.KotlinCompilation
import org.jetbrains.kotlin.gradle.plugin.KotlinSourceSet
import org.jetbrains.kotlin.gradle.plugin.KotlinTarget
import org.jetbrains.kotlin.gradle.plugin.KotlinTargetWithTests
import org.jetbrains.kotlin.gradle.plugin.mpp.KotlinNativeTarget
import org.jetbrains.kotlin.gradle.targets.js.testing.KotlinJsTest
import org.jetbrains.kotlin.gradle.targets.jvm.KotlinJvmTarget

private const val REDUNDANT_VISIBILITY_ACCEPTED: String = "-Xwarning-level=REDUNDANT_VISIBILITY_MODIFIER:disabled"

internal fun Project.shareSuiteWithNonJvmTargets(
    suites: List<TestSuiteExtension>,
    kotlin: KotlinMultiplatformExtension,
    tasksBySuite: Map<String, TaskProvider<Task>>,
    shared: SharedHierarchy
) {
    val sharing = suites.filter { suite -> suite.nonJvmTargets.get() }
    if (sharing.size > 1) throw tooManySharingSuites(sharing)
    val suite = sharing.singleOrNull() ?: return

    val sharedName = sharedSourceSetName(suite.sourceSetName.get())
    val commonSourceSet = kotlin.sourceSets.getByName(sharedName)
    val common = commonSourceSet.sources()
    val native = nativeSourcesOf(suite, kotlin, shared)
    val targets = nonJvmTargetsWithTests(kotlin)
    targets.forEach { target -> shareWith(target, suite, target.sharedSources(common, native)) }

    val testRuns = targets.flatMap { target -> target.testRuns.filterIsInstance<ExecutionTaskHolder<*>>() }
    val testTasks = testRuns.map { run -> run.executionTask }
    tasksBySuite[suite.name]?.configure { dependsOn(testTasks) }
    passNodeJsArgs(suite)
}

private fun Project.passNodeJsArgs(suite: TestSuiteExtension) {
    val nodeTests = tasks.withType(KotlinJsTest::class.java)
    nodeTests.configureEach { nodeJsArgs.addAll(suite.nodeJsArgs.get()) }
}

internal fun nonJvmTestNamesTakenOver(
    suites: List<TestSuiteExtension>,
    kotlin: KotlinMultiplatformExtension
): Set<String> {
    val isSharing = suites.any { suite -> suite.nonJvmTargets.get() }
    if (!isSharing) return emptySet()

    val targets = nonJvmTargetsWithTests(kotlin)
    return targets.map { target -> testSourceSetOf(target).name }.toSet()
}

private fun nonJvmTargetsWithTests(kotlin: KotlinMultiplatformExtension): List<KotlinTargetWithTests<*, *>> =
    kotlin.targets.filterIsInstance<KotlinTargetWithTests<*, *>>().filterNot { it.isJvm() }

private fun testSourceSetOf(target: KotlinTarget): KotlinSourceSet {
    val test = target.compilations.getByName(KotlinCompilation.TEST_COMPILATION_NAME)
    return test.defaultSourceSet
}

private fun KotlinTarget.isJvm(): Boolean = this is KotlinJvmTarget

private fun Project.nativeSourcesOf(
    suite: TestSuiteExtension,
    kotlin: KotlinMultiplatformExtension,
    shared: SharedHierarchy
): NativeSuiteSources {
    val sourceSetName = suite.sourceSetName.get()
    val jvmAndNative = jvmAndNativeSourceSetName(sourceSetName).takeIf { shared.jvmAndNative }
    val posix = posixSourceSetName(sourceSetName).takeIf { shared.posix }
    return NativeSuiteSources(
        jvmAndNative = jvmAndNative?.let { name -> sourcesNamed(name, kotlin) },
        posix = posix?.let { name -> sourcesNamed(name, kotlin) }
    )
}

private fun Project.sourcesNamed(name: String, kotlin: KotlinMultiplatformExtension): SuiteSources {
    val declared = kotlin.sourceSets.findByName(name)
    return declared?.sources() ?: conventionalSources(name)
}

private fun Project.conventionalSources(name: String): SuiteSources =
    SuiteSources(kotlin = setOf(file("src/$name/kotlin")), resources = setOf(file("src/$name/resources")))

private fun KotlinSourceSet.sources(): SuiteSources =
    SuiteSources(kotlin = kotlin.srcDirs, resources = resources.srcDirs)

private fun KotlinTarget.sharedSources(common: SuiteSources, native: NativeSuiteSources): List<SuiteSources> {
    if (this !is KotlinNativeTarget) return listOf(common)
    val posix = native.posix.takeIf { konanTarget.family.isPosix() }
    return listOfNotNull(common, native.jvmAndNative, posix)
}

private fun Project.shareWith(
    target: KotlinTarget,
    suite: TestSuiteExtension,
    sharedSources: List<SuiteSources>
) {
    val testSourceSet = testSourceSetOf(target)
    sharedSources.forEach { shared ->
        testSourceSet.kotlin.srcDirs(shared.kotlin)
        testSourceSet.resources.srcDirs(shared.resources)
    }

    addSuiteDependencies(suite, testSourceSet.name)
    addKotestBundle(suite, implementationName(testSourceSet.name), SuitePlatform.NON_JVM)
    if (suite.kotest.enabled.get()) acceptGeneratedKotestEntry(target)
    if (suite.kotest.enabled.get()) feedSymbolProcessorsOfTests(target)
    if (suite.kotest.enabled.get()) declareKotestProcessorOfTests(target, suite.kotest.version.get())
    if (suite.failOnNoDiscoveredTests.get()) refuseEmptyNativeRuns(target, testSourceSet.kotlin)
}

private fun acceptGeneratedKotestEntry(target: KotlinTarget) {
    val test = target.compilations.getByName(KotlinCompilation.TEST_COMPILATION_NAME)
    test.compileTaskProvider.configure { compilerOptions.freeCompilerArgs.add(REDUNDANT_VISIBILITY_ACCEPTED) }
}

private fun Project.tooManySharingSuites(sharing: List<TestSuiteExtension>): GradleException {
    val names = sharing.joinToString { suite -> suite.name }
    return GradleException(
        """
            The test suites $names of project '$path' all set nonJvmTargets = true.

            A JavaScript, Wasm or Native target runs its tests from a single compilation called
            'test', so only one suite can share its tests with those targets. Keep it on the suite
            whose tests should run there, usually unitTest.
        """.trimIndent()
    )
}
