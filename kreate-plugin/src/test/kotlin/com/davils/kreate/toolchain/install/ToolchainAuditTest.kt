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

import io.kotest.core.spec.style.FunSpec
import io.kotest.engine.spec.tempdir
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContainExactly
import java.nio.file.Path
import kotlin.io.path.createDirectories
import kotlin.io.path.writeText

class ToolchainAuditTest : FunSpec({
    fun emptyDependencies(): Path {
        val directory = tempdir().toPath()
        return directory.resolve("dependencies")
    }

    fun installedDependencies(): Path {
        val dependencies = emptyDependencies()
        dependencies.resolve("llvm-19").createDirectories()
        dependencies.resolve(INSTALLED_MARKER).writeText("llvm-19 abc\n")
        dependencies.resolve(EXTRACTED_LIST).writeText("llvm-19\n")
        return dependencies
    }

    context("foreignEntries") {
        test("finds nothing in an installation of Kreate") {
            val dependencies = installedDependencies()

            ToolchainAudit.foreignEntries(dependencies).shouldBeEmpty()
        }

        test("finds nothing in a directory nobody installed into") {
            val dependencies = emptyDependencies()

            ToolchainAudit.foreignEntries(dependencies).shouldBeEmpty()
        }

        test("names an archive the compiler listed itself") {
            val dependencies = installedDependencies()
            dependencies.resolve(EXTRACTED_LIST).writeText("llvm-19\nlibffi-3.3\n")

            ToolchainAudit.foreignEntries(dependencies) shouldContainExactly listOf("libffi-3.3")
        }

        test("ignores the lock file the compiler keeps in the download cache") {
            val dependencies = installedDependencies()
            val cache = dependencies.resolve("cache").createDirectories()
            cache.resolve(".lock").writeText("")

            ToolchainAudit.foreignEntries(dependencies).shouldBeEmpty()
        }

        test("names a file in the download cache") {
            val dependencies = installedDependencies()
            val cache = dependencies.resolve("cache").createDirectories()
            cache.resolve("lldb-4.tar.gz").writeText("partial")

            ToolchainAudit.foreignEntries(dependencies) shouldContainExactly listOf("cache/lldb-4.tar.gz")
        }
    }
})
