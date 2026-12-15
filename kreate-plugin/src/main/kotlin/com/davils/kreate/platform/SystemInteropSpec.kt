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

import org.gradle.api.Named
import org.gradle.api.provider.ListProperty
import org.gradle.api.provider.Property
import org.gradle.api.provider.SetProperty

/**
 * A cinterop definition that binds C functions of the operating system from its own headers.
 *
 * The prebuilt platform libraries of Kotlin/Native leave out parts of the C library of a target,
 * such as `spawn.h` on macOS or `shadow.h` on Linux. A system interop names the headers that
 * declare them, and Kreate writes the definition file and registers the cinterop on the main
 * compilation of every chosen target. Nothing is linked: the functions live in the C library every
 * native binary links against already, so the definition carries neither `linkerOpts` nor
 * libraries, and no native toolchain step runs beyond the one Kotlin/Native ships. A declaration a
 * platform library binds already, such as `posix_spawn` of `platform.linux` on Linux, is left out
 * of the bindings, as cinterop does for every dependency.
 *
 * ```kotlin
 * kreate {
 *     platform {
 *         multiplatform {
 *             systemInterops {
 *                 register("spawn") {
 *                     headers.add("spawn.h")
 *                 }
 *             }
 *         }
 *     }
 * }
 * ```
 *
 * The task `kreateSystemInterop<Name>` writes the definition to
 * `build/kreate/system-interop/<name>.def`. When the interop spans several targets of a shared
 * source set such as `posixMain`, the Kotlin plugin has to commonize it, which needs
 * `kotlin.mpp.enableCInteropCommonization=true` in `gradle.properties`; Kreate fails the
 * configuration with that instruction otherwise. Commonization has a limit Kreate cannot lift: an
 * integer type whose width differs between the targets, such as `mode_t` or `nfds_t`, has no common
 * form, so code that uses it stays in the source set of each target.
 *
 * @since 5.12.0
 */
public interface SystemInteropSpec : Named {
    /**
     * The system headers to bind, such as `spawn.h`. Required.
     *
     * @since 5.12.0
     */
    public val headers: ListProperty<String>

    /**
     * The headers whose declarations become Kotlin bindings. Defaults to [headers], so a header they
     * include, such as `sys/types.h`, is read but bound only where the platform libraries bind it.
     *
     * @since 5.12.0
     */
    public val headerFilter: ListProperty<String>

    /**
     * The targets the interop is bound for. Defaults to every declared Linux and Apple target.
     *
     * @since 5.12.0
     */
    public val targets: SetProperty<NativeTarget>

    /**
     * The Kotlin package of the bindings. Defaults to `<group>.interop.<name>`.
     *
     * @since 5.12.0
     */
    public val packageName: Property<String>

    /**
     * Options handed to the C compiler that reads the headers, such as `-D_GNU_SOURCE`. Empty by
     * default.
     *
     * @since 5.12.0
     */
    public val compilerOptions: ListProperty<String>
}
