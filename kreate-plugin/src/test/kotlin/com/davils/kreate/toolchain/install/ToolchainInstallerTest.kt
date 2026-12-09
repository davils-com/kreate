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
package com.davils.kreate.toolchain.install

import com.davils.kreate.archive.ArchiveException
import com.davils.kreate.archive.ArchiveExtractor
import com.davils.kreate.archive.ArchiveLimits
import com.davils.kreate.archive.gzip
import com.davils.kreate.archive.tarArchive
import com.davils.kreate.archive.tarBlock
import com.davils.kreate.archive.tarFile
import com.davils.kreate.archive.zipOf
import com.davils.kreate.digest.Sha256
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.engine.spec.tempdir
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.runInterruptible
import java.nio.channels.FileChannel
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardOpenOption
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.io.path.createDirectories
import kotlin.io.path.exists
import kotlin.io.path.readLines
import kotlin.io.path.readText
import kotlin.io.path.writeBytes
import kotlin.io.path.writeText

private const val LOCK_WAIT_PROBE_MILLIS: Long = 300

private const val INSTALL_TIMEOUT_SECONDS: Long = 30

class ToolchainInstallerTest : FunSpec({
    lateinit var workspace: Path
    lateinit var dependencies: Path

    beforeTest {
        workspace = tempdir().toPath()
        dependencies = workspace.resolve("konan/dependencies")
    }

    fun archive(name: String, content: String, extension: String = "tar.gz"): ResolvedArchive {
        val file = Files.createTempFile(workspace, name, ".$extension")
        val zip = zipOf("$name/" to ByteArray(0), "$name/bin/tool" to content.toByteArray())
        val tar = gzip(tarArchive(tarBlock("$name/", type = '5'), tarFile("$name/bin/tool", content.toByteArray())))
        val formats = mapOf("zip" to zip, "tar.gz" to tar)
        file.writeBytes(formats.getValue(extension))
        return ResolvedArchive(name, file, Sha256.hexOf(file))
    }

    fun malformedArchive(name: String): ResolvedArchive {
        val file = Files.createTempFile(workspace, name, ".tar.gz")
        val escapingLink = tarBlock("$name/l", type = '2', linkName = "/etc")
        file.writeBytes(gzip(tarArchive(tarFile("$name/new", "x".toByteArray()), escapingLink)))
        return ResolvedArchive(name, file, Sha256.hexOf(file))
    }

    fun installer(): ToolchainInstaller = ToolchainInstaller(dependencies, ArchiveExtractor(ArchiveLimits()))

    fun tool(name: String): String = dependencies.resolve("$name/bin/tool").readText()

    fun extracted(): List<String> = dependencies.resolve(".extracted").readLines()

    fun marker(): List<String> = dependencies.resolve(".kreate-installed").readLines()

    test("extracts every archive and lists it in .extracted") {
        val first = archive("llvm-1", "clang")
        val second = archive("lldb-1", "lldb")

        installer().install(listOf(first, second))

        tool("llvm-1") shouldBe "clang"
        tool("lldb-1") shouldBe "lldb"
        extracted() shouldContainExactly listOf("lldb-1", "llvm-1")
        marker() shouldContainExactly listOf("lldb-1 ${second.sha256}", "llvm-1 ${first.sha256}")
    }

    test("installs a ZIP archive, as the Windows host receives them") {
        installer().install(listOf(archive("msys2-1", "gcc", extension = "zip")))

        tool("msys2-1") shouldBe "gcc"
    }

    test("leaves a directory whose marker matches the archives alone") {
        val archive = archive("llvm-1", "clang")
        installer().install(listOf(archive))
        val sentinel = dependencies.resolve("llvm-1/sentinel")
        sentinel.writeText("kept")

        installer().install(listOf(archive))

        sentinel.exists() shouldBe true
    }

    test("extracts an archive again whose marker names another checksum") {
        installer().install(listOf(archive("llvm-1", "old")))
        val changed = archive("llvm-1", "new")

        installer().install(listOf(changed))

        tool("llvm-1") shouldBe "new"
        marker() shouldContainExactly listOf("llvm-1 ${changed.sha256}")
    }

    test("extracts an archive again whose directory is gone") {
        val archive = archive("llvm-1", "clang")
        installer().install(listOf(archive))
        runInterruptible {
            listOf("llvm-1/bin/tool", "llvm-1/bin", "llvm-1").forEach { path ->
                Files.delete(dependencies.resolve(path))
            }
        }

        installer().install(listOf(archive))

        tool("llvm-1") shouldBe "clang"
    }

    test("removes an archive directory that .extracted lists but Kreate did not install") {
        dependencies.resolve("foreign-1/bin").createDirectories()
        dependencies.resolve(".extracted").writeText("foreign-1\n")

        val removed = installer().install(listOf(archive("llvm-1", "clang")))

        removed shouldContainExactly listOf("foreign-1")
        dependencies.resolve("foreign-1").exists() shouldBe false
        extracted() shouldContainExactly listOf("llvm-1")
    }

    test("waits for an installation of the same JVM that holds the lock") {
        dependencies.createDirectories()
        val lockFile = dependencies.resolve(".kreate-install.lock")
        val finishedWhileLocked = runInterruptible {
            val channel = FileChannel.open(lockFile, StandardOpenOption.CREATE, StandardOpenOption.WRITE)
            val held = channel.lock()
            val waiting = Executors.newSingleThreadExecutor()
            val installation = waiting.submit { installer().install(listOf(archive("llvm-1", "clang"))) }

            Thread.sleep(LOCK_WAIT_PROBE_MILLIS)
            val finished = installation.isDone
            held.release()
            channel.close()
            installation.get(INSTALL_TIMEOUT_SECONDS, TimeUnit.SECONDS)
            waiting.shutdown()
            finished
        }

        finishedWhileLocked shouldBe false
        tool("llvm-1") shouldBe "clang"
    }

    test("never deletes outside the dependencies directory for a hostile .extracted") {
        val outside = workspace.resolve("konan/precious").createDirectories()
        dependencies.createDirectories()
        dependencies.resolve(".extracted").writeText("../precious\n..\n")

        installer().install(listOf(archive("llvm-1", "clang")))

        outside.exists() shouldBe true
        extracted() shouldContainExactly listOf("llvm-1")
    }

    test("keeps the archives another project installed") {
        installer().install(listOf(archive("llvm-1", "clang")))

        installer().install(listOf(archive("lldb-1", "lldb")))

        extracted() shouldContainExactly listOf("lldb-1", "llvm-1")
    }

    test("keeps the previous installation when an archive fails to extract") {
        val previous = archive("llvm-1", "old")
        installer().install(listOf(previous))

        shouldThrow<ArchiveException.Malformed> { installer().install(listOf(malformedArchive("llvm-1"))) }

        tool("llvm-1") shouldBe "old"
        marker() shouldContainExactly listOf("llvm-1 ${previous.sha256}")
    }

    test("refuses an archive that does not hold the directory of its name") {
        val file = runInterruptible { Files.createTempFile(workspace, "llvm", ".tar.gz") }
        file.writeBytes(gzip(tarArchive(tarFile("other/tool", "x".toByteArray()))))

        shouldThrow<ArchiveException.Malformed> {
            installer().install(listOf(ResolvedArchive("llvm-1", file, Sha256.hexOf(file))))
        }

        dependencies.resolve("llvm-1").exists() shouldBe false
    }
})
