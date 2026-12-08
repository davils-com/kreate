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

import com.davils.kreate.archive.gzip
import com.davils.kreate.archive.tarArchive
import com.davils.kreate.archive.tarFile
import com.davils.kreate.archive.zipOf
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.engine.spec.tempdir
import io.kotest.matchers.collections.shouldContain
import java.nio.file.Files
import java.nio.file.Path
import kotlin.io.path.writeBytes

private val MACOS_TARGET: Set<NativeTargetName> = setOf(NativeTargetName("macos_arm64"))

private fun fixtureBytes(): ByteArray {
    val stream = KonanDistributionTest::class.java.getResourceAsStream("/toolchain/konan-2.4.21.properties")
    return stream.use { checkNotNull(it).readBytes() }
}

class KonanDistributionTest : FunSpec({
    lateinit var workspace: Path

    beforeTest { workspace = tempdir().toPath() }

    fun distribution(suffix: String, bytes: ByteArray): Path {
        val file = Files.createTempFile(workspace, "kotlin-native-prebuilt", suffix)
        file.writeBytes(bytes)
        return file
    }

    test("reads konan.properties from a distribution packed as tar.gz") {
        val archive = gzip(
            tarArchive(
                tarFile("kotlin-native-prebuilt-2.4.21/bin/konanc", "x".toByteArray()),
                tarFile("kotlin-native-prebuilt-2.4.21/konan/konan.properties", fixtureBytes())
            )
        )

        val properties = KonanDistribution.propertiesOf(distribution(".tar.gz", archive))

        properties.toolchainOf(KonanHost.MACOS_ARM64, MACOS_TARGET) shouldContain ToolchainArchive("lldb-4-macos", "")
    }

    test("reads konan.properties from a distribution packed as ZIP, as Windows receives it") {
        val archive = zipOf("kotlin-native-prebuilt-2.4.21/konan/konan.properties" to fixtureBytes())

        val properties = KonanDistribution.propertiesOf(distribution(".zip", archive))

        properties.toolchainOf(KonanHost.MINGW_X64, emptySet()) shouldContain ToolchainArchive("lldb-2-windows", "")
    }

    test("ignores a konan.properties at another depth") {
        val archive = gzip(tarArchive(tarFile("a/b/konan/konan.properties", fixtureBytes())))

        shouldThrow<IllegalArgumentException> { KonanDistribution.propertiesOf(distribution(".tar.gz", archive)) }
    }

    test("refuses a distribution without konan.properties") {
        val archive = zipOf("kotlin-native-prebuilt-2.4.21/bin/konanc" to ByteArray(1))

        shouldThrow<IllegalArgumentException> { KonanDistribution.propertiesOf(distribution(".zip", archive)) }
    }
})
