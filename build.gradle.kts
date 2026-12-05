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

private val includedBuilds: List<String> = listOf("kreate-plugin", "kreate-settings", "kreate-detekt-rules")

tasks.register("verify") {
    group = "verification"
    description = "Runs every check of every included build and of the example project."

    includedBuilds.forEach { name ->
        val includedBuild = gradle.includedBuild(name)
        dependsOn(includedBuild.task(":check"))
    }
    dependsOn(":example:check")
}

tasks.register("kreateLocalPublish") {
    group = "kreate local"
    description = "Installs the plugin, the settings plugin and the Detekt rule set into the local Maven repository."

    includedBuilds.forEach { name ->
        val includedBuild = gradle.includedBuild(name)
        dependsOn(includedBuild.task(":kreateLocalPublish"))
    }
}
