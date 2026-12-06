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

package com.davils.kreate.local

import com.davils.kreate.settings.local.DEFAULT_CI_VARIABLES
import org.gradle.api.Action
import org.gradle.api.model.ObjectFactory
import org.gradle.api.provider.ListProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.Nested
import javax.inject.Inject

private const val DAVILS_SIGNING_KEY_FINGERPRINT: String = "36F578E8AD2D4391E0FA6C18154C625FAD370063"

/**
 * Extension for the local development workflow.
 *
 * When a codebase is split across several repositories, a fix in one of them can only be tried in
 * another once it exists somewhere both builds can resolve. Without this, that means tagging a
 * release and waiting for a pipeline to push it to a registry — which makes testing a one line
 * change cost the same as shipping one. This feature closes that loop: a producer installs itself
 * into the local Maven repository at a snapshot version, and consumers substitute it in without a
 * single file in either repository being edited.
 *
 * The feature has two halves and needs both. This extension owns the producer half — publishing
 * and the tasks that manage it. Resolution is owned by the separate `com.davils.kreate.settings`
 * plugin, because substitution has to be installed before any configuration resolves and has to
 * reach `build-logic`, which does not apply this plugin.
 *
 * Enabling it registers tasks; it does not by itself change how anything resolves. What switches
 * resolution over is the act of publishing, which is the only sequence that cannot be got wrong
 * by forgetting a flag.
 *
 * @param factory The object factory used for creating properties.
 * @since 3.2.0
 */
public abstract class LocalExtension @Inject constructor(
    /**
     * The object factory instance.
     * @since 3.2.0
     */
    factory: ObjectFactory
) {
    /**
     * Whether the local development tasks are registered for this project.
     *
     * Defaults to `true`. Unlike most Kreate features this one is on by default, because the
     * tasks it adds are inert: they do nothing until a developer runs one by name, and they
     * refuse to run in CI at all. An opt-in switch would mostly serve to make the feature
     * undiscoverable in the repositories that need it.
     *
     * @since 3.2.0
     */
    public val enabled: Property<Boolean> = factory.property(Boolean::class.java).convention(true)

    /**
     * The environment variables whose presence means the build is running in CI.
     *
     * `CI`, `GITLAB_CI`, `GITHUB_ACTIONS`, `CI_PIPELINE_ID`, `JENKINS_URL`, `TEAMCITY_VERSION` and
     * `TF_BUILD` always count, whatever this list holds: it can only add variables, never remove one.
     * Local mode is always off when one of them is set to anything but a blank value, `false` or `0`,
     * and a runner that additionally carries local state fails the build rather than resolving from
     * it.
     *
     * @since 3.2.0
     */
    public val ciEnvironmentVariables: ListProperty<String> = factory
        .listProperty(String::class.java)
        .convention(DEFAULT_CI_VARIABLES)

    /**
     * The fingerprint of the key that signs every released `com.davils` artifact.
     *
     * Defaults to `36F578E8AD2D4391E0FA6C18154C625FAD370063`, the Davils release key. In a build that
     * admits local builds, `kreateLocalTrustCheck` fails when a `<trusted-key>` of
     * `gradle/verification-metadata.xml` that can cover a `com.davils` artifact names any other key,
     * so that the exception for local builds is the only way an unsigned or foreign-signed
     * `com.davils` artifact gets in. The check also refuses an `<ignored-key>` naming this key, and
     * a `<trusted-key>` naming it by its 16-character long id rather than its fingerprint. The value
     * has to be the full fingerprint, 40 hexadecimal characters, compared ignoring case; anything
     * else fails the check. The check runs even when [enabled] is `false`.
     *
     * @since 5.7.0
     */
    public val signingKeyFingerprint: Property<String> = factory
        .property(String::class.java)
        .convention(DAVILS_SIGNING_KEY_FINGERPRINT)

    /**
     * Configuration for orchestrating local publishes across several repositories.
     *
     * @since 3.2.0
     */
    @get:Nested
    public abstract val workspace: LocalWorkspaceExtension

    /**
     * Configures the [LocalWorkspaceExtension] using the provided action.
     *
     * @param action The configuration action.
     * @since 3.2.0
     */
    public fun workspace(action: Action<LocalWorkspaceExtension>) {
        action.execute(workspace)
    }
}
