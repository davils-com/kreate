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

package com.davils.kreate.configuration.schema

import java.io.File

internal const val LOCK_FILE: String = "versions.lock"

private const val COMMENT: Char = '#'

private const val SEPARATOR: Char = ' '

private const val LOCK_FIELDS: Int = 3

private const val VERSION_FIELD: Int = 1

private const val MAX_TEXT_SIZE: Int = 4_194_304

internal fun SchemaReflection.previousIn(directory: File, catalog: Any): PreviousCatalog {
    val lock = boundedTextOf(directory.resolve(LOCK_FILE))
    val highest = highestVersionsOf(lock)
    val paths = entryIdsOf(catalog).mapNotNull { id -> highest[id]?.let { version -> schemaPathOf(id, version) } }
    val schemas = paths.mapNotNull { path -> boundedTextOf(fileIn(directory, path))?.let { text -> path to text } }
    return PreviousCatalog(lock, schemas.toMap())
}

internal fun highestVersionsOf(lock: String?): Map<String, Int> {
    val lines = lock?.lines().orEmpty()
    val locked = lines.filterNot { line -> line.startsWith(COMMENT) }.mapNotNull(::lockedVersionOf)
    val versionsById = locked.groupBy({ (id, _) -> id }, { (_, version) -> version })
    return versionsById.mapValues { (_, versions) -> versions.max() }
}

internal fun fileIn(directory: File, path: String): File {
    val root = directory.toPath().normalize()
    val file = root.resolve(path).normalize()
    require(file.startsWith(root)) { "The catalog path '$path' leaves the schema directory." }
    return file.toFile()
}

internal fun writeExport(directory: File, files: List<ExportedFile>) {
    files.forEach { exported ->
        val file = fileIn(directory, exported.path)
        file.parentFile.mkdirs()
        file.writeText(exported.text)
    }
}

internal fun unrecordedFilesIn(directory: File, files: List<ExportedFile>): List<String> {
    val differing = files.filterNot { exported -> boundedTextOf(fileIn(directory, exported.path)) == exported.text }
    return differing.map { exported -> exported.path }
}

private fun lockedVersionOf(line: String): Pair<String, Int>? {
    val fields = line.trim().split(SEPARATOR)
    val version = versionOf(fields) ?: return null
    return fields.first() to version
}

private fun versionOf(fields: List<String>): Int? {
    if (fields.size != LOCK_FIELDS) return null
    return fields[VERSION_FIELD].toIntOrNull()
}

private fun boundedTextOf(file: File): String? {
    if (!file.isFile) return null
    val bytes = file.inputStream().use { stream -> stream.readNBytes(MAX_TEXT_SIZE + 1) }
    return bytes.decodeToString()
}
