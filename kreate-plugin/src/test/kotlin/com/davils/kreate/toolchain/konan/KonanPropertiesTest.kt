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

import com.davils.kreate.host.HostPlatform
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.collections.shouldNotContain
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import java.io.ByteArrayInputStream

private val ALL_TARGETS: Set<NativeTargetName> = setOf(
    NativeTargetName("linux_x64"),
    NativeTargetName("macos_arm64"),
    NativeTargetName("mingw_x64")
)

private const val GCC_TOOLCHAIN: String = "x86_64-unknown-linux-gnu-gcc-8.3.0-glibc-2.19-kernel-4.9-2"

private const val MINGW_TOOLCHAIN: String = "msys2-mingw-w64-x86_64-2"

private fun fixture(): KonanProperties {
    val stream = KonanPropertiesTest::class.java.getResourceAsStream("/toolchain/konan-2.4.21.properties")
    return stream.use { KonanProperties.read(checkNotNull(it)) }
}

private fun propertiesOf(text: String): KonanProperties = KonanProperties.read(ByteArrayInputStream(text.toByteArray()))

private fun root(name: String): ToolchainArchive = ToolchainArchive(name, directory = "")

class KonanPropertiesTest : FunSpec({
    context("the toolchain of a host") {
        test("lists the toolchain of macOS for the three targets") {
            fixture().toolchainOf(KonanHost.MACOS_ARM64, ALL_TARGETS) shouldContainExactly listOf(
                ToolchainArchive("llvm-21-aarch64-macos-essentials-97", "resources/llvm/21-aarch64-macos"),
                root("libffi-3.3-1-macos-arm64"),
                root("lldb-4-macos"),
                root(MINGW_TOOLCHAIN),
                root(GCC_TOOLCHAIN)
            ).sortedBy { it.name }
        }

        test("lists the toolchain of Linux") {
            fixture().toolchainOf(KonanHost.LINUX_X64, ALL_TARGETS) shouldContainExactly listOf(
                root("libffi-3.2.1-2-linux-x86-64"),
                ToolchainArchive("llvm-21-x86_64-linux-essentials-116", "resources/llvm/21-x86_64-linux"),
                root("lldb-4-linux"),
                root(MINGW_TOOLCHAIN),
                root(GCC_TOOLCHAIN)
            ).sortedBy { it.name }
        }

        test("lists the toolchain of Windows") {
            fixture().toolchainOf(KonanHost.MINGW_X64, ALL_TARGETS) shouldContainExactly listOf(
                root("libffi-3.3-windows-x64-1"),
                ToolchainArchive("llvm-21-x86_64-windows-essentials-150", "resources/llvm/21-x86_64-windows"),
                root("lldb-2-windows"),
                root(MINGW_TOOLCHAIN),
                root(GCC_TOOLCHAIN)
            ).sortedBy { it.name }
        }

        test("lists only what the declared targets need") {
            val archives = fixture().toolchainOf(KonanHost.MACOS_ARM64, setOf(NativeTargetName("macos_arm64")))

            archives.map { it.name } shouldNotContain GCC_TOOLCHAIN
            archives.map { it.name } shouldNotContain MINGW_TOOLCHAIN
        }

        test("lists the LLVM for users of every host, as the distribution of that host does") {
            val properties = propertiesOf(
                """
                    llvmHome.linux_x64 = ${'$'}llvm.linux_x64.user
                    llvmHome.macos_arm64 = ${'$'}llvm.macos_arm64.dev
                    llvm.linux_x64.dev = llvm-21-x86_64-linux-dev-116
                    llvm.linux_x64.user = llvm-21-x86_64-linux-essentials-116
                    llvm.macos_arm64.dev = llvm-21-aarch64-macos-dev-97
                    llvm.macos_arm64.user = llvm-21-aarch64-macos-essentials-97
                """.trimIndent()
            )

            properties.toolchainOf(KonanHost.LINUX_X64, emptySet()) shouldBe
                listOf(root("llvm-21-x86_64-linux-essentials-116"))
            properties.toolchainOf(KonanHost.MACOS_ARM64, emptySet()) shouldBe
                listOf(root("llvm-21-aarch64-macos-essentials-97"))
        }

        test("keeps the LLVM for developers when no build for users exists") {
            val properties = propertiesOf(
                """
                    llvmHome.mingw_x64 = ${'$'}llvm.mingw_x64.dev
                    llvm.mingw_x64.dev = llvm-21-x86_64-windows-dev-150
                """.trimIndent()
            )

            properties.toolchainOf(KonanHost.MINGW_X64, emptySet()) shouldBe
                listOf(root("llvm-21-x86_64-windows-dev-150"))
        }

        test("never lists Xcode content") {
            val names = KonanHost.entries.flatMap { host -> fixture().toolchainOf(host, ALL_TARGETS) }.map { it.name }

            names.filter { name -> "xcode" in name || "windows-kit" in name || "msvc" in name } shouldBe emptyList()
        }
    }

    context("references") {
        test("keeps the first path segment of a reference") {
            val properties = propertiesOf(
                "gcc.linux_x64 = toolchain-1\ndependencies.linux_x64 = ${'$'}gcc.linux_x64/x86_64-unknown-linux-gnu"
            )

            properties.toolchainOf(KonanHost.LINUX_X64, emptySet()) shouldContain root("toolchain-1")
        }

        test("drops an archive that is served only internally") {
            val properties = propertiesOf(
                "dependencies.linux_x64 = public-1 internal-1\ninternal-1.default = remote:internal"
            )

            properties.toolchainOf(KonanHost.LINUX_X64, emptySet()) shouldContainExactly listOf(root("public-1"))
        }

        test("refuses a reference that names itself") {
            val properties = propertiesOf("dependencies.linux_x64 = ${'$'}loop\nloop = ${'$'}loop")

            val failure = shouldThrow<IllegalArgumentException> {
                properties.toolchainOf(KonanHost.LINUX_X64, emptySet())
            }

            failure.message.orEmpty() shouldContain "loop"
        }

        test("refuses a reference to a missing property") {
            val properties = propertiesOf("dependencies.linux_x64 = ${'$'}missing")

            shouldThrow<IllegalArgumentException> { properties.toolchainOf(KonanHost.LINUX_X64, emptySet()) }
        }

        listOf("../escape", "name with space\\u0007", "dir/../up").forEach { directory ->
            test("refuses the unsafe archive location $directory") {
                val properties = propertiesOf("dependencies.linux_x64 = a\na.default = remote:public:$directory")

                shouldThrow<IllegalArgumentException> { properties.toolchainOf(KonanHost.LINUX_X64, emptySet()) }
            }
        }
    }

    context("the host") {
        mapOf(
            HostPlatform("Mac OS X", "aarch64") to KonanHost.MACOS_ARM64,
            HostPlatform("Linux", "amd64") to KonanHost.LINUX_X64,
            HostPlatform("Windows 11", "amd64") to KonanHost.MINGW_X64
        ).forEach { (platform, host) ->
            test("maps the host to $host") {
                KonanHost.forPlatform(platform) shouldBe host
            }
        }

        listOf(HostPlatform("Linux", "aarch64"), HostPlatform("Mac OS X", "x86_64")).forEach { platform ->
            test("knows no Kotlin/Native host for ${platform.platformId()}") {
                KonanHost.forPlatform(platform).shouldBeNull()
            }
        }
    }
})
