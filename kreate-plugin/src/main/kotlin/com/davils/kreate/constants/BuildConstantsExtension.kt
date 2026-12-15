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

package com.davils.kreate.constants

import org.gradle.api.model.ObjectFactory
import org.gradle.api.plugins.ExtensionAware
import org.gradle.api.provider.MapProperty
import org.gradle.api.provider.Property
import org.gradle.api.provider.Provider
import javax.inject.Inject

/**
 * Extension for configuring build constants generation in Kreate.
 *
 * This extension allows defining key-value pairs that will be generated as a
 * Kotlin object (named `BuildConstants` by default) available at compile time.
 *
 * @param factory The object factory used for creating properties.
 * @since 1.0.0
 */
public abstract class BuildConstantsExtension @Inject constructor(
    factory: ObjectFactory
) {
    private val properties: MapProperty<String, String> = factory.mapProperty(
        String::class.java, String::class.java
    ).convention(emptyMap())

    /**
     * Whether build constants generation is enabled.
     * Defaults to `false`.
     * @since 1.0.0
     */
    public val enabled: Property<Boolean> = factory.property(Boolean::class.java).convention(false)

    /**
     * Optional override for the package name of the generated class.
     * @since 1.0.0
     */
    public val packageNameOverride: Property<String> = factory.property(String::class.java)

    /**
     * The name of the generated Kotlin object.
     * Defaults to "BuildConstants".
     * @since 1.0.0
     */
    public val className: Property<String> = factory.property(
        String::class.java
    ).convention("BuildConstants")

    /**
     * The output path for the generated source file.
     * Defaults to "generated/compile".
     * @since 1.0.0
     */
    public val path: Property<String> = factory.property(
        String::class.java
    ).convention("generated/compile")

    /**
     * Whether the generated class holds the constant `VERSION`, the version Kreate publishes this
     * project under, including a `-SNAPSHOT` or `-local-SNAPSHOT` suffix.
     *
     * Defaults to `false`. The version is read when the class is generated, after Kreate has set
     * it, so it matches the published artifact.
     *
     * @since 5.12.0
     */
    public val includeVersion: Property<Boolean> = factory.property(Boolean::class.java).convention(false)

    internal val declared: Provider<Map<String, String>>
        get() = properties

    /**
     * Adds a constant to the generated class.
     *
     * The value is compiled into the artifact, where anyone holding it can read it, so a constant
     * must never carry a secret.
     *
     * @param key The name of the constant. Must not be blank.
     * @param value The value of the constant.
     * @throws IllegalArgumentException If the key is blank.
     * @since 1.0.0
     */
    public fun constant(key: String, value: String) {
        require(key.isNotBlank()) { "Key must not be blank" }
        properties.put(key, value)
    }

    /**
     * Adds a constant to the generated class whose value is read when the class is generated.
     *
     * Use it for a value that is only known late in the configuration of the build, such as
     * `providers.gradleProperty("channel")`. The value is compiled into the artifact, where anyone
     * holding it can read it, so a constant must never carry a secret.
     *
     * @param key The name of the constant. Must not be blank.
     * @param value The provider of the value of the constant.
     * @throws IllegalArgumentException If the key is blank.
     * @since 5.12.0
     */
    public fun constant(key: String, value: Provider<String>) {
        require(key.isNotBlank()) { "Key must not be blank" }
        properties.put(key, value)
    }

    /**
     * Adds a constant to the generated class, converting the value to a string at once.
     *
     * Deprecated, because the value is converted when the build script runs: `project.version`
     * misses the suffix Kreate adds later, and inside the `kreate` block it names Kreate's own
     * version extension instead. Pass a [String], a [Provider] or use [includeVersion].
     *
     * @param key The name of the constant. Must not be blank.
     * @param value The value of the constant; neither a [Provider] nor a Gradle extension.
     * @throws IllegalArgumentException If the key is blank, or the value is a [Provider] or a Gradle
     *   extension, whose string form is not its value.
     * @since 1.0.0
     */
    @Deprecated(
        message = "Converts the value too early. Pass a String or a Provider<String>, or use includeVersion.",
        replaceWith = ReplaceWith("constant(key, value.toString())")
    )
    public fun constant(key: String, value: Any) {
        require(value !is Provider<*>) {
            "The constant '$key' is a Provider. Pass a Provider<String> to constant(key, value), which reads it " +
                "when the constants are generated."
        }
        require(value !is ExtensionAware) {
            "The constant '$key' is the Gradle extension ${value.javaClass.simpleName}, not a value. For the " +
                "project version set includeVersion = true."
        }
        constant(key, value.toString())
    }

    /**
     * Retrieves the map of all defined constants.
     *
     * @return A map of constant names to their values.
     * @since 1.0.0
     */
    public fun getConstants(): Map<String, String> = properties.get().toMap()
}
