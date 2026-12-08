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

import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.Path
import kotlin.io.path.name

private const val DOWNLOAD_CACHE: String = "cache"

private const val CACHE_LOCK: String = ".lock"

internal object ToolchainAudit {
    fun foreignEntries(dependencies: Path): List<String> {
        val installed = InstalledToolchain.read(dependencies).names.toSet()
        val extracted = InstalledToolchain.linesOf(dependencies.resolve(EXTRACTED_LIST))
        val listedByCompiler = extracted.filterNot { name -> name in installed }
        return (listedByCompiler + cachedDownloads(dependencies)).sorted()
    }

    private fun cachedDownloads(dependencies: Path): List<String> {
        val cache = dependencies.resolve(DOWNLOAD_CACHE)
        if (!Files.isDirectory(cache, LinkOption.NOFOLLOW_LINKS)) return emptyList()
        val entries = Files.list(cache).use { stream -> stream.map { entry -> entry.name }.toList() }
        val downloads = entries.filterNot { name -> name == CACHE_LOCK }
        return downloads.map { name -> "$DOWNLOAD_CACHE/$name" }
    }
}
