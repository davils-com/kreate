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

import com.davils.kreate.toolchain.konan.isSafeArchiveSegment
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.Path
import java.nio.file.StandardCopyOption

internal const val EXTRACTED_LIST: String = ".extracted"

internal const val INSTALLED_MARKER: String = ".kreate-installed"

private const val FIELD_SEPARATOR: Char = ' '

private const val WRITING_SUFFIX: String = ".writing"

internal class InstalledToolchain private constructor(private val checksums: Map<String, String>) {
    val names: List<String>
        get() = checksums.keys.sorted()

    fun matches(archive: ResolvedArchive): Boolean = checksums[archive.name] == archive.sha256

    fun with(archive: ResolvedArchive): InstalledToolchain {
        val checksum = archive.name to archive.sha256
        return InstalledToolchain(checksums + checksum)
    }

    fun presentIn(dependencies: Path): InstalledToolchain {
        val present = checksums.filterKeys { name ->
            Files.isDirectory(dependencies.resolve(name), LinkOption.NOFOLLOW_LINKS)
        }
        return InstalledToolchain(present)
    }

    fun write(dependencies: Path) {
        val lines = names.map { name -> "$name$FIELD_SEPARATOR${checksums.getValue(name)}" }
        replaceLines(dependencies.resolve(INSTALLED_MARKER), lines)
        replaceLines(dependencies.resolve(EXTRACTED_LIST), names)
    }

    private fun replaceLines(file: Path, lines: List<String>) {
        val writing = file.resolveSibling(file.fileName.toString() + WRITING_SUFFIX)
        Files.write(writing, lines)
        Files.move(writing, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
    }

    companion object {
        fun read(dependencies: Path): InstalledToolchain {
            val lines = linesOf(dependencies.resolve(INSTALLED_MARKER))
            val fields = lines.map { line -> line.split(FIELD_SEPARATOR) }
            val entries = fields.filter { field -> field.size == 2 && isSafeArchiveSegment(field[0]) }
            return InstalledToolchain(entries.associate { field -> field[0] to field[1] })
        }

        fun linesOf(file: Path): List<String> {
            if (!Files.isRegularFile(file)) return emptyList()
            val lines = Files.readAllLines(file)
            return lines.map(String::trim).filter(String::isNotEmpty)
        }
    }
}
