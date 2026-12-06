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
package com.davils.kreate.settings.wiring

import com.davils.kreate.settings.local.freshDirectory
import io.kotest.core.spec.style.FunSpec
import io.kotest.engine.spec.tempdir
import io.kotest.matchers.shouldBe
import java.io.File

class LocalCopiesTest : FunSpec({

    val workspace = tempdir()

    fun repository(vararg contents: String): File {
        val directory = workspace.freshDirectory("module")
        contents.forEachIndexed { index, content -> File(directory, "artifact-$index.jar").writeText(content) }
        File(directory, "nested").mkdirs()
        return directory
    }

    fun cached(content: String): File {
        val file = File(workspace.freshDirectory("cache"), "artifact-metadata.jar")
        file.writeText(content)
        return file
    }

    test("finds a copy with the same content under another name") {
        hasCopyIn(repository("pom", "metadata variant"), cached("metadata variant")) shouldBe true
    }

    test("refuses content of the same size that differs") {
        hasCopyIn(repository("metadata variant"), cached("metadata VARIANT")) shouldBe false
    }

    test("refuses content of another size") {
        hasCopyIn(repository("metadata variant"), cached("metadata")) shouldBe false
    }

    test("refuses everything when the directory does not exist") {
        hasCopyIn(File(workspace, "missing"), cached("metadata variant")) shouldBe false
    }

    test("refuses a file it cannot read") {
        val missing = File(workspace.freshDirectory("cache"), "missing.jar")

        hasCopyIn(repository(""), missing) shouldBe false
    }
})
