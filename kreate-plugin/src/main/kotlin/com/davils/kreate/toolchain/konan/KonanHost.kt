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
package com.davils.kreate.toolchain.konan

import com.davils.kreate.host.Architecture
import com.davils.kreate.host.HostPlatform
import com.davils.kreate.host.OperatingSystem

internal enum class KonanHost(
    val konanName: String,
    val distributionClassifier: String,
    val archiveExtension: String,
    val configurationSuffix: String,
    private val operatingSystem: OperatingSystem,
    private val architecture: Architecture
) {
    MACOS_ARM64("macos_arm64", "macos-aarch64", "tar.gz", "MacosArm64", OperatingSystem.MACOS, Architecture.ARM64),
    LINUX_X64("linux_x64", "linux-x86_64", "tar.gz", "LinuxX64", OperatingSystem.LINUX, Architecture.X64),
    MINGW_X64("mingw_x64", "windows-x86_64", "zip", "MingwX64", OperatingSystem.WINDOWS, Architecture.X64);

    companion object {
        fun forPlatform(host: HostPlatform): KonanHost? {
            val operatingSystem = host.operatingSystemOrNull()
            val architecture = host.architectureOrNull()
            return entries.firstOrNull { konanHost ->
                konanHost.operatingSystem == operatingSystem && konanHost.architecture == architecture
            }
        }
    }
}
