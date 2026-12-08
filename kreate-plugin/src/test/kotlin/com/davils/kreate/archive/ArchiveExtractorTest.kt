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

package com.davils.kreate.archive

import com.davils.kreate.digest.Sha256
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.engine.spec.tempdir
import io.kotest.matchers.booleans.shouldBeFalse
import io.kotest.matchers.booleans.shouldBeTrue
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.shouldBe
import java.io.ByteArrayInputStream
import java.nio.file.Files
import java.nio.file.Path
import kotlin.io.path.createDirectories
import kotlin.io.path.exists
import kotlin.io.path.isDirectory
import kotlin.io.path.listDirectoryEntries
import kotlin.io.path.name
import kotlin.io.path.readText
import kotlin.io.path.writeBytes
import kotlin.io.path.writeText
import kotlin.random.Random

private const val KIB: Int = 1024

private const val MIB: Int = 1024 * KIB

private const val EXECUTABLE: Int = 0x1ED

private const val READABLE: Int = 0x1A4

private const val NAME_FIELD: Int = 100

private const val CENTRAL_SIZE: Int = 24

private const val CENTRAL_NAME: Int = 46

private fun directory(name: String): ByteArray = tarBlock(name, type = '5')

private fun resolvesLinksBeforeParents(directory: Path): Boolean {
    val probe = Files.createTempFile(directory, "probe", ".txt")
    val upperCase = probe.resolveSibling(probe.name.uppercase())
    return upperCase.exists() && hasPosixModes(directory)
}

private fun hasPosixModes(directory: Path): Boolean = "posix" in directory.fileSystem.supportedFileAttributeViews()

private fun linkTargetOf(link: Path): String {
    val target = Files.readSymbolicLink(link)
    return target.joinToString("/")
}

private fun symbolicLink(name: String, target: String): ByteArray = tarBlock(name, type = '2', linkName = target)

private fun hardLink(name: String, target: String): ByteArray = tarBlock(name, type = '1', linkName = target)

class ArchiveExtractorTest : FunSpec({
    lateinit var workspace: Path

    beforeTest { workspace = tempdir().toPath() }

    fun archiveOf(vararg parts: ByteArray): Path {
        val archives = workspace.resolve("archives").createDirectories()
        val archive = Files.createTempFile(archives, "archive", ".tar.gz")
        archive.writeBytes(gzip(tarArchive(*parts)))
        return archive
    }

    fun zipArchiveOf(bytes: ByteArray): Path {
        val archives = workspace.resolve("archives").createDirectories()
        val archive = Files.createTempFile(archives, "archive", ".zip")
        archive.writeBytes(bytes)
        return archive
    }

    fun extractZip(archive: Path, target: Path, limits: ArchiveLimits = ArchiveLimits()): ArchiveExtraction =
        ArchiveExtractor(limits).extractZip(archive, target)

    fun targetDirectory(): Path {
        val output = workspace.resolve("output").createDirectories()
        return output.resolve("target")
    }

    fun extract(archive: Path, target: Path, limits: ArchiveLimits = ArchiveLimits()): ArchiveExtraction =
        ArchiveExtractor(limits).extractTarGz(archive, target)

    fun outputLeftOver(): List<String> {
        val entries = workspace.resolve("output").listDirectoryEntries()
        return entries.map { it.name }
    }

    context("files and directories") {
        test("extracts files, directories and the executable bit") {
            val archive = archiveOf(
                directory("bin/"),
                tarFile("bin/tool", "run".toByteArray(), mode = EXECUTABLE),
                tarFile("README", "read".toByteArray(), mode = READABLE)
            )
            val target = targetDirectory()

            val extraction = extract(archive, target)

            target.resolve("bin").isDirectory() shouldBe true
            target.resolve("bin/tool").readText() shouldBe "run"
            target.resolve("README").readText() shouldBe "read"
            Files.isExecutable(target.resolve("bin/tool")).shouldBeTrue()
            if (hasPosixModes(target)) Files.isExecutable(target.resolve("README")).shouldBeFalse()
            extraction.entries shouldBe 3
            extraction.bytes shouldBe 7L
        }

        test("reads a GNU long name and a GNU long link name") {
            val longName = "deep/" + "n".repeat(150)
            val longTarget = "deep/" + "t".repeat(150)
            val archive = archiveOf(
                gnuLongName('L', longName),
                tarFile(longName.take(NAME_FIELD), "long".toByteArray()),
                gnuLongName('K', longTarget),
                symbolicLink("link", longTarget.take(NAME_FIELD))
            )
            val target = targetDirectory()

            extract(archive, target)

            target.resolve(longName).readText() shouldBe "long"
            linkTargetOf(target.resolve("link")) shouldBe longTarget
        }

        test("reads the path and the link path of a PAX header") {
            val archive = archiveOf(
                paxHeader("path" to "pax/named/file", "mtime" to "1700000000.5"),
                tarFile("short", "pax".toByteArray()),
                paxHeader("path" to "links/pax", "linkpath" to "../pax/named/file"),
                symbolicLink("other", "ignored")
            )
            val target = targetDirectory()

            extract(archive, target)

            target.resolve("pax/named/file").readText() shouldBe "pax"
            target.resolve("links/pax").readText() shouldBe "pax"
            target.resolve("short").exists() shouldBe false
        }

        test("refuses an entry name that leaves the target") {
            val archive = archiveOf(tarFile("../evil", "x".toByteArray()))

            shouldThrow<ArchiveException.Malformed> { extract(archive, targetDirectory()) }

            outputLeftOver() shouldBe emptyList()
        }
    }

    context("symbolic links") {
        test("creates a relative symbolic link that stays inside the archive") {
            val archive = archiveOf(
                directory("a/b/"),
                tarFile("a/c/file", "inside".toByteArray()),
                symbolicLink("a/b/link", "../c/file")
            )
            val target = targetDirectory()

            extract(archive, target)

            linkTargetOf(target.resolve("a/b/link")) shouldBe "../c/file"
            target.resolve("a/b/link").readText() shouldBe "inside"
        }

        test("refuses a symbolic link that resolves outside the target") {
            val archive = archiveOf(directory("a/"), symbolicLink("a/link", "../../x"))

            shouldThrow<ArchiveException.Malformed> { extract(archive, targetDirectory()) }

            outputLeftOver() shouldBe emptyList()
        }

        test("refuses a symbolic link that leaves the target through another link") {
            val archive = archiveOf(
                directory("a/"),
                symbolicLink("a/up2", "up/.."),
                symbolicLink("a/up", "..")
            )

            shouldThrow<ArchiveException.Malformed> { extract(archive, targetDirectory()) }

            outputLeftOver() shouldBe emptyList()
        }

        test("refuses a symbolic link that leaves the target through a link named in another case")
            .config(enabledIf = { resolvesLinksBeforeParents(tempdir().toPath()) }) {
                val archive = archiveOf(
                    directory("a/"),
                    symbolicLink("a/L", ".."),
                    symbolicLink("b", "a/l/..")
                )

                shouldThrow<ArchiveException.Malformed> { extract(archive, targetDirectory()) }

                outputLeftOver() shouldBe emptyList()
            }

        test("keeps a dangling symbolic link that points inside the target") {
            val archive = archiveOf(directory("a/"), symbolicLink("a/link", "../missing"))
            val target = targetDirectory()

            extract(archive, target)

            linkTargetOf(target.resolve("a/link")) shouldBe "../missing"
        }

        test("refuses an absolute symbolic link") {
            val archive = archiveOf(symbolicLink("link", "/etc/passwd"))

            shouldThrow<ArchiveException.Malformed> { extract(archive, targetDirectory()) }
        }

        test("refuses an entry below a symbolic link") {
            val archive = archiveOf(
                directory("inside/"),
                symbolicLink("link", "inside"),
                symbolicLink("link/nested", "x")
            )

            shouldThrow<ArchiveException.Malformed> { extract(archive, targetDirectory()) }
        }
    }

    context("hard links") {
        test("creates a hard link to an entry extracted before it") {
            val archive = archiveOf(tarFile("original", "same".toByteArray()), hardLink("copy", "original"))
            val target = targetDirectory()

            extract(archive, target)

            target.resolve("copy").readText() shouldBe "same"
            Files.isSameFile(target.resolve("copy"), target.resolve("original")).shouldBeTrue()
        }

        listOf("../outside", "/etc/passwd", "missing").forEach { linkTarget ->
            test("refuses a hard link to $linkTarget") {
                val archive = archiveOf(hardLink("copy", linkTarget))

                shouldThrow<ArchiveException.Malformed> { extract(archive, targetDirectory()) }

                outputLeftOver() shouldBe emptyList()
            }
        }
    }

    context("limits") {
        test("stops at the extracted byte limit") {
            val archive = archiveOf(tarFile("big", ByteArray(8 * KIB)))

            shouldThrow<ArchiveException.LimitExceeded> {
                extract(archive, targetDirectory(), ArchiveLimits(maxExtractedBytes = 4L * KIB))
            }

            outputLeftOver() shouldBe emptyList()
        }

        test("stops at the entry limit") {
            val archive = archiveOf(tarFile("a", ByteArray(1)), tarFile("b", ByteArray(1)))

            shouldThrow<ArchiveException.LimitExceeded> {
                extract(archive, targetDirectory(), ArchiveLimits(maxEntries = 1))
            }
        }

        test("streams an entry larger than the in-memory reader allows") {
            val content = Random(seed = 7).nextBytes(MIB)
            val archive = archiveOf(tarFile("large", content))
            val limits = ArchiveLimits(maxBufferedBytes = 64 * KIB)
            val target = targetDirectory()

            extract(archive, target, limits)

            Sha256.hexOf(target.resolve("large")) shouldBe Sha256.hexOf(content)
            shouldThrow<ArchiveException.LimitExceeded> {
                TarArchiveReader(ArchiveBudget(limits)).readAll(ByteArrayInputStream(tarArchive(tarFile("l", content))))
            }
        }
    }

    context("ZIP archives") {
        test("extracts a ZIP archive") {
            val archive = zipArchiveOf(
                zipOf("lib/" to ByteArray(0), "bin/tool.exe" to "x".toByteArray(), "README" to "yz".toByteArray())
            )
            val target = targetDirectory()

            val extraction = extractZip(archive, target)

            target.resolve("lib").isDirectory() shouldBe true
            target.resolve("bin/tool.exe").readText() shouldBe "x"
            target.resolve("README").readText() shouldBe "yz"
            extraction.entries shouldBe 3
            extraction.bytes shouldBe 3L
        }

        listOf("../evil", "/etc/evil").forEach { name ->
            test("refuses the ZIP entry $name, which leaves the target") {
                val archive = zipArchiveOf(zipOf(name to "x".toByteArray()))

                shouldThrow<ArchiveException.Malformed> { extractZip(archive, targetDirectory()) }

                outputLeftOver() shouldBe emptyList()
            }
        }

        test("stops a ZIP archive at the byte limit") {
            val archive = zipArchiveOf(zipOf("big" to ByteArray(8 * KIB)))

            shouldThrow<ArchiveException.LimitExceeded> {
                extractZip(archive, targetDirectory(), ArchiveLimits(maxExtractedBytes = 4L * KIB))
            }

            outputLeftOver() shouldBe emptyList()
        }

        test("stops a ZIP archive at the entry limit") {
            val archive = zipArchiveOf(zipOf("a" to ByteArray(1), "b" to ByteArray(1)))

            shouldThrow<ArchiveException.LimitExceeded> {
                extractZip(archive, targetDirectory(), ArchiveLimits(maxEntries = 1))
            }
        }

        mapOf("smaller" to 2, "larger" to 4 * KIB).forEach { (comparison, declaredSize) ->
            test("refuses a ZIP whose entry size is $comparison than its content") {
                val bytes = zipOf("lying" to ByteArray(KIB) { index -> index.toByte() })
                val archive = zipArchiveOf(bytes.withInt(bytes.centralHeader() + CENTRAL_SIZE, declaredSize))

                shouldThrow<ArchiveException.Malformed> { extractZip(archive, targetDirectory()) }

                outputLeftOver() shouldBe emptyList()
            }
        }

        test("refuses a ZIP that names an entry twice") {
            val bytes = zipOf("a" to byteArrayOf(1), "b" to byteArrayOf(2))
            val archive = zipArchiveOf(bytes.withByte(bytes.centralHeader(1) + CENTRAL_NAME, 'a'.code))

            shouldThrow<ArchiveException.Malformed> { extractZip(archive, targetDirectory()) }
        }

        test("refuses bytes that are not a ZIP archive") {
            val archive = zipArchiveOf("not a zip".toByteArray())

            shouldThrow<ArchiveException.Malformed> { extractZip(archive, targetDirectory()) }
        }
    }

    context("the target directory") {
        test("replaces an existing target once the archive is extracted") {
            val target = targetDirectory().createDirectories()
            target.resolve("stale").writeText("old")

            extract(archiveOf(tarFile("fresh", "new".toByteArray())), target)

            target.listDirectoryEntries().map { it.name } shouldContainExactly listOf("fresh")
            outputLeftOver() shouldContainExactly listOf("target")
        }

        test("keeps an existing target when the archive fails") {
            val target = targetDirectory().createDirectories()
            target.resolve("previous").writeText("kept")

            shouldThrow<ArchiveException.Malformed> {
                extract(archiveOf(tarFile("fresh", "x".toByteArray()), symbolicLink("bad", "/etc")), target)
            }

            target.resolve("previous").readText() shouldBe "kept"
            target.resolve("fresh").exists() shouldBe false
            outputLeftOver() shouldContainExactly listOf("target")
        }
    }
})
