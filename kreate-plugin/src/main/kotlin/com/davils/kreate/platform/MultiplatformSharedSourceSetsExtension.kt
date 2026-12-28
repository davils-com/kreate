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

package com.davils.kreate.platform

import org.gradle.api.model.ObjectFactory
import org.gradle.api.provider.Property
import javax.inject.Inject

/**
 * Source sets Kreate adds to the hierarchy of a Kotlin Multiplatform project, shared by several of its
 * targets.
 *
 * Kreate applies the default hierarchy template of the Kotlin plugin, extended by these groups, so
 * `commonMain`, `nativeMain`, `linuxMain`, `macosMain`, `mingwMain` and the other source sets of the
 * default hierarchy stay as they are.
 *
 * @param factory The object factory used for creating properties.
 * @since 5.10.0
 */
public abstract class MultiplatformSharedSourceSetsExtension @Inject constructor(
    factory: ObjectFactory
) {
    /**
     * Whether Kreate adds the source sets `jvmAndNativeMain` and `jvmAndNativeTest`, shared by the
     * `jvm` target and every Kotlin/Native target. Defaults to `false`.
     *
     * They sit between `commonMain` and `jvmMain`, and between `commonMain` and `nativeMain`, so code
     * that needs a file system, blocking calls or the host platform is written once for the JVM and
     * native, while JavaScript and Wasm targets never see it. Every test suite gets its own shared
     * source set as well, such as `jvmAndNativeUnitTest` beside `commonUnitTest`; the JVM target runs
     * its tests, and a suite with `nonJvmTargets = true` also runs them on every native target, but
     * not on JavaScript or Wasm.
     *
     * Takes effect only when the project declares a `jvm` target and at least one native target,
     * whether through Kreate or in `kotlin { }`; without either, Kreate adds nothing.
     *
     * @since 5.10.0
     */
    public val jvmAndNative: Property<Boolean> = factory.property(Boolean::class.java).convention(false)

    /**
     * Whether Kreate adds the source sets `posixMain` and `posixTest`, shared by every Linux and Apple
     * target. Defaults to `false`.
     *
     * They sit between `nativeMain` and `linuxMain`, and between `nativeMain` and `appleMain`, so code
     * that calls `poll`, `waitpid`, `kill`, `pipe` or `dlsym` is written once for Linux and macOS, while
     * `mingwX64` never sees it. A test suite with `nonJvmTargets = true` also runs the tests in its own
     * POSIX directory, such as `src/posixUnitTest/kotlin`, on every Linux and Apple target. The directory
     * belongs to the `test` source set of each of those targets, so there is no source set `posixUnitTest`.
     *
     * Commonization limits what `posixMain` sees of `platform.posix`: an integer type whose width
     * differs between Linux and macOS, such as `mode_t` or `nfds_t`, has no common form there, so code
     * that needs it stays in `linuxMain` or `appleMain`. Fails the configuration when the project
     * declares no Linux or Apple target.
     *
     * @since 5.12.0
     */
    public val posix: Property<Boolean> = factory.property(Boolean::class.java).convention(false)
}
