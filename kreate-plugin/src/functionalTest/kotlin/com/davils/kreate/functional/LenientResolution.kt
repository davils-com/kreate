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

internal const val LENIENT_MARKER: String = "LENIENT-FILES"

internal const val VICTIM_MODULE: String = "com.davils:victim"

internal val RESELECTING_SCRIPT: String = """
    |val services = (settings as org.gradle.api.internal.SettingsInternal).services
    |val objects = services.get(org.gradle.api.model.ObjectFactory::class.java)
    |val reselected = buildscript.configurations.detachedConfiguration(
    |    buildscript.dependencies.create("$VICTIM_MODULE:$VICTIM_VERSION"),
    |    buildscript.dependencies.create("$VICTIM_MODULE:$HIDDEN_VARIANT_VERSION")
    |)
    |reselected.attributes {
    |    attribute(Category.CATEGORY_ATTRIBUTE, objects.named(Category::class.java, Category.LIBRARY))
    |    attribute(Usage.USAGE_ATTRIBUTE, objects.named(Usage::class.java, Usage.JAVA_RUNTIME))
    |}
    |reselected.resolutionStrategy.failOnVersionConflict()
    |val handedOut = reselected.incoming.artifactView {
    |    lenient(true)
    |    withVariantReselection()
    |    attributes {
    |        attribute(Category.CATEGORY_ATTRIBUTE, objects.named(Category::class.java, Category.DOCUMENTATION))
    |        attribute(DocsType.DOCS_TYPE_ATTRIBUTE, objects.named(DocsType::class.java, DocsType.SOURCES))
    |        attribute(Usage.USAGE_ATTRIBUTE, objects.named(Usage::class.java, Usage.JAVA_RUNTIME))
    |    }
    |}.files.files
    |println("$LENIENT_MARKER " + handedOut.map { it.name })
    |if (handedOut.isNotEmpty()) println("$VICTIM_MARKER-reselected true")
    |""".trimMargin()

internal enum class LenientResolution(val strategy: String, val dependencies: List<String>, val files: String) {
    CONFLICT(
        "failOnVersionConflict()",
        listOf("$VICTIM_MODULE:$VICTIM_VERSION", "$VICTIM_MODULE:1.0.0-local-SNAPSHOT"),
        "incoming.artifactView { lenient(true) }.files.files"
    ),
    CONFIGURATION(
        "failOnVersionConflict()",
        listOf("$VICTIM_MODULE:$VICTIM_VERSION", "$VICTIM_MODULE:1.0.0-local-SNAPSHOT"),
        "resolvedConfiguration.lenientConfiguration.artifacts.map { it.file }"
    ),
    CHANGING(
        "failOnNonReproducibleResolution()",
        listOf("$VICTIM_MODULE:$VICTIM_VERSION"),
        "incoming.artifactView { lenient(true) }.files.files"
    );

    fun script(): String {
        val created = dependencies.joinToString { coordinate -> "buildscript.dependencies.create(\"$coordinate\")" }
        return """
            |val lenient = buildscript.configurations.detachedConfiguration($created)
            |lenient.resolutionStrategy.$strategy
            |val handedOut = lenient.$files
            |println("$LENIENT_MARKER " + handedOut.map { it.name })
            |if (handedOut.isNotEmpty()) println("$VICTIM_MARKER-lenient true")
            |""".trimMargin()
    }
}
