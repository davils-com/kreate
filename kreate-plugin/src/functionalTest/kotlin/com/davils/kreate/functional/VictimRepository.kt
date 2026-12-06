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
package com.davils.kreate.functional

import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

internal const val VICTIM_MARKER: String = "VICTIM-LOADED-IN"

internal const val VICTIM_VERSION: String = "1.1.0-local-SNAPSHOT"

internal const val VICTIM_NOT_FOUND: String = "Could not find com.davils:victim:$VICTIM_VERSION"

internal const val NOT_SERVED_LOCALLY: String =
    "Kreate refuses a local build that it did not install into the local repository"

internal fun writeVictimRepository(repository: File): File {
    val module = File(repository, "com/davils/victim")
    val directory = File(module, VICTIM_VERSION)
    directory.mkdirs()
    File(module, "maven-metadata.xml").writeText(
        """
        <metadata>
          <groupId>com.davils</groupId>
          <artifactId>victim</artifactId>
          <versioning>
            <latest>$VICTIM_VERSION</latest>
            <versions><version>$VICTIM_VERSION</version></versions>
          </versioning>
        </metadata>
        """.trimIndent()
    )
    File(directory, "victim-$VICTIM_VERSION.pom").writeText(
        """
        <project xmlns="http://maven.apache.org/POM/4.0.0">
          <modelVersion>4.0.0</modelVersion>
          <groupId>com.davils</groupId>
          <artifactId>victim</artifactId>
          <version>$VICTIM_VERSION</version>
        </project>
        """.trimIndent()
    )
    ZipOutputStream(File(directory, "victim-$VICTIM_VERSION.jar").outputStream()).use { jar ->
        jar.putNextEntry(ZipEntry("victim.txt"))
        jar.write("loaded from a remote that posed as a local build".toByteArray())
        jar.closeEntry()
    }
    return repository
}

internal const val HARMLESS_MODULE: String = "com.example:harmless:1.0.0"

internal fun writeHarmlessModule(repository: File): File {
    val directory = File(repository, "com/example/harmless/1.0.0")
    directory.mkdirs()
    File(directory, "harmless-1.0.0.pom").writeText(
        """
        <project xmlns="http://maven.apache.org/POM/4.0.0">
          <modelVersion>4.0.0</modelVersion>
          <groupId>com.example</groupId>
          <artifactId>harmless</artifactId>
          <version>1.0.0</version>
        </project>
        """.trimIndent()
    )
    ZipOutputStream(File(directory, "harmless-1.0.0.jar").outputStream()).use { jar ->
        jar.putNextEntry(ZipEntry("harmless.txt"))
        jar.write("a release the build resolves before Kreate applies".toByteArray())
        jar.closeEntry()
    }
    return repository
}

internal fun victimScriptPlugin(repository: File, name: String, version: String = VICTIM_VERSION): String =
    """
    buildscript {
        repositories { maven("${repository.toURI()}") }
        dependencies { classpath("com.davils:victim:$version") }
    }
    println("$VICTIM_MARKER-$name " + (buildscript.classLoader.getResource("victim.txt") != null))
    """.trimIndent()

internal const val HIDDEN_VARIANT_VERSION: String = "1.0.0-local-SNAPSHOT"

internal fun writeHiddenVariantVictims(repository: File): File {
    listOf(VICTIM_VERSION, HIDDEN_VARIANT_VERSION).forEach { version -> writeHiddenVariantVictim(repository, version) }
    return repository
}

private fun writeHiddenVariantVictim(repository: File, version: String) {
    val directory = File(repository, "com/davils/victim/$version")
    directory.mkdirs()
    File(directory, "victim-$version.pom").writeText(
        """
        <project xmlns="http://maven.apache.org/POM/4.0.0">
          <!-- do_not_remove: published-with-gradle-metadata -->
          <modelVersion>4.0.0</modelVersion>
          <groupId>com.davils</groupId>
          <artifactId>victim</artifactId>
          <version>$version</version>
        </project>
        """.trimIndent()
    )
    File(directory, "victim-$version.module").writeText(
        """
        {
          "formatVersion": "1.1",
          "component": { "group": "com.davils", "module": "victim", "version": "$version" },
          "variants": [
            {
              "name": "runtime",
              "attributes": { "org.gradle.category": "library", "org.gradle.usage": "java-runtime" },
              "files": []
            },
            {
              "name": "hiddenSources",
              "attributes": {
                "org.gradle.category": "documentation",
                "org.gradle.docstype": "sources",
                "org.gradle.usage": "java-runtime"
              },
              "files": [ { "name": "victim-$version-hidden.jar", "url": "victim-$version-hidden.jar" } ]
            }
          ]
        }
        """.trimIndent()
    )
    ZipOutputStream(File(directory, "victim-$version-hidden.jar").outputStream()).use { jar ->
        jar.putNextEntry(ZipEntry("victim.txt"))
        jar.write("loaded from a variant a failed resolution hid".toByteArray())
        jar.closeEntry()
    }
}
