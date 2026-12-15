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

package com.davils.kreate.testing

import org.gradle.api.Action
import org.gradle.api.NamedDomainObjectContainer
import org.gradle.api.model.ObjectFactory
import org.gradle.api.provider.Property
import org.gradle.api.tasks.Nested
import javax.inject.Inject

/**
 * Extension for configuring testing settings in Kreate.
 *
 * This extension provides properties for test execution control, such as
 * parallelism, timeouts, and failure handling, as well as nested
 * configurations for logging and reporting.
 *
 * @param factory The object factory used for creating properties.
 * @since 1.0.0
 */
public abstract class TestsExtension @Inject constructor(
    /**
     * The object factory instance.
     * @since 1.0.0
     */
    factory: ObjectFactory
) {
    /**
     * Whether testing is enabled.
     * Defaults to `false`.
     * @since 1.0.0
     */
    public val enabled: Property<Boolean> = factory.property(Boolean::class.java).convention(false)

    /**
     * The maximum number of parallel forks for test execution.
     * Defaults to half of the available processors.
     * @since 1.0.0
     */
    public val maxParallelForks: Property<Int> = factory.property(
        Int::class.java
    ).convention(Runtime.getRuntime().availableProcessors() / PROCESSORS_PER_FORK)

    /**
     * The timeout for test execution in minutes.
     * Defaults to 10 minutes.
     * @since 1.0.0
     */
    public val timeoutMinutes: Property<Long> =
        factory.property(Long::class.java).convention(DEFAULT_TIMEOUT_MINUTES)

    /**
     * Whether to ignore test failures and continue the build.
     * Defaults to `false`.
     * @since 1.0.0
     */
    public val ignoreFailures: Property<Boolean> = factory.property(
        Boolean::class.java
    ).convention(false)

    /**
     * Whether tests should always run, even if they are up-to-date.
     * Defaults to `false`.
     * @since 1.0.0
     */
    public val alwaysRunTests: Property<Boolean> = factory.property(
        Boolean::class.java
    ).convention(false)

    /**
     * Whether to fail the build if no tests are discovered.
     * Defaults to `false`.
     * @since 1.0.0
     */
    public val failOnNoDiscoveredTests: Property<Boolean> = factory.property(
        Boolean::class.java
    ).convention(false)

    /**
     * Configuration for test logging.
     * @since 1.0.0
     */
    @get:Nested
    public abstract val logging: TestsLoggingExtension

    /**
     * Configuration for test reporting.
     * @since 1.0.0
     */
    @get:Nested
    public abstract val report: TestsReportExtension

    /**
     * What happens to the conventional `test` source set once the suites take over.
     *
     * Defaults to [LegacyTestPolicy.DISABLE]. Set it to [LegacyTestPolicy.FAIL] while
     * migrating: it turns tests that would silently stop running into a build error naming
     * the directories still to be moved.
     *
     * @since 3.0.0
     */
    public val legacyTestSourceSet: Property<LegacyTestPolicy> = factory.property(
        LegacyTestPolicy::class.java
    ).convention(LegacyTestPolicy.DISABLE)

    /**
     * What happens to the source directories of the conventional `test` source set.
     *
     * Derived from [legacyTestSourceSet] unless set: [LegacyTestPolicy.ALIAS] adopts the
     * directories into the unit suite so an unmoved tree keeps running, [LegacyTestPolicy.KEEP]
     * leaves them alone, and the remaining policies clear them.
     *
     * @since 3.0.0
     */
    public val legacySourceDirectories: Property<LegacySourceDirectories> = factory.property(
        LegacySourceDirectories::class.java
    ).convention(legacyTestSourceSet.map { it.defaultSourceDirectories() })

    /**
     * Whether the suites' source sets are kept out of the coverage measurement.
     *
     * Defaults to `true`. The coverage engine excludes a source set called `test` by name and
     * knows nothing about `unitTest`, so without this the suites' own code would be counted as
     * production code in the denominator - a number that stays green while measuring the wrong
     * thing.
     *
     * @since 3.0.0
     */
    public val excludeSuitesFromCoverage: Property<Boolean> =
        factory.property(Boolean::class.java).convention(true)

    /**
     * Whether the native tests of a target this machine cannot run are skipped before they are
     * built.
     *
     * Defaults to `true`. The Kotlin plugin skips the test run of a `mingw` target on a Linux or
     * macOS machine, of a `linux` target on a Windows or macOS machine and of a `macos` target on
     * a Linux or Windows machine, but still builds its test binary first, so `check` spends time
     * on tests that never run and fails when that binary links a library that exists only on the
     * other platform. With this on, Kreate disables every task of the test compilations of those
     * targets: the compilation, its KSP and cinterop tasks, the link of each test binary and the
     * test run. Gradle runs the dependencies of a disabled task, which is why the whole chain is
     * disabled and not only its end. The main compilations of every target are still built and
     * published. Set it to `false` to build and link every test binary on every machine.
     *
     * @since 5.11.0
     */
    public val skipNativeTestsOfOtherHosts: Property<Boolean> =
        factory.property(Boolean::class.java).convention(true)

    /**
     * Whether the test sources of a native target this machine cannot run are still compiled
     * while [skipNativeTestsOfOtherHosts] is on.
     *
     * Defaults to `false`. Set it to `true` to have a test source that does not compile for a
     * foreign target fail on this machine already; the test binaries of those targets are still
     * neither linked nor run.
     *
     * @since 5.12.0
     */
    public val compileNativeTestsOfOtherHosts: Property<Boolean> =
        factory.property(Boolean::class.java).convention(false)

    /**
     * The default Kotest bundle, inherited by every suite.
     *
     * @since 3.0.0
     */
    @get:Nested
    public abstract val kotest: TestSuiteKotestExtension

    /**
     * The test suites of this project.
     *
     * Pre-registered with `unitTest` and `integrationTest`, so `named("unitTest") { }` works
     * without registering anything first. `integrationTest` is registered off `check` and
     * ordered after `unitTest`, which is the whole point of separating them: a build that runs
     * both reports the cheap failures before it starts a container.
     *
     * Registering further suites is supported and works the same way.
     *
     * @since 3.0.0
     */
    public val suites: NamedDomainObjectContainer<TestSuiteExtension> = suiteContainer(factory)

    /**
     * Configures the [TestsLoggingExtension] using the provided action.
     *
     * @param action The configuration action.
     * @since 1.0.0
     */
    public fun logging(action: Action<TestsLoggingExtension>) {
        action.execute(logging)
    }

    /**
     * Configures the [TestsReportExtension] using the provided action.
     *
     * @param action The configuration action.
     * @since 1.0.0
     */
    public fun report(action: Action<TestsReportExtension>) {
        action.execute(report)
    }

    /**
     * Configures the [TestSuiteKotestExtension] using the provided action.
     *
     * @param action The configuration action.
     * @since 3.0.0
     */
    public fun kotest(action: Action<TestSuiteKotestExtension>) {
        action.execute(kotest)
    }

    /**
     * Configures the test suites using the provided action.
     *
     * @param action The configuration action.
     * @since 3.0.0
     */
    public fun suites(action: Action<NamedDomainObjectContainer<TestSuiteExtension>>) {
        action.execute(suites)
    }

    private fun suiteContainer(factory: ObjectFactory): NamedDomainObjectContainer<TestSuiteExtension> {
        val container = factory.domainObjectContainer(TestSuiteExtension::class.java) { suiteName ->
            factory.newInstance(TestSuiteExtension::class.java, suiteName, this)
        }
        container.realizeEveryElement()
        registerDefaultSuites(container)
        return container
    }

    private fun NamedDomainObjectContainer<TestSuiteExtension>.realizeEveryElement() {
        all { }
    }

    private fun registerDefaultSuites(container: NamedDomainObjectContainer<TestSuiteExtension>) {
        container.create(TestSuiteNames.UNIT)

        val integration = container.create(TestSuiteNames.INTEGRATION)
        integration.runOnCheck.set(false)
        integration.mustRunAfterSuites.set(listOf(TestSuiteNames.UNIT))
        integration.description.set(INTEGRATION_SUITE_DESCRIPTION)
    }

    private companion object {
        const val PROCESSORS_PER_FORK: Int = 2

        const val DEFAULT_TIMEOUT_MINUTES: Long = 10L

        const val INTEGRATION_SUITE_DESCRIPTION: String =
            "Runs the integration suite, which may start containers and reach external services."
    }
}
