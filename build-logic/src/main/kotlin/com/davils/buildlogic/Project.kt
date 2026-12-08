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

package com.davils.buildlogic

object Project {
    object Identity {
        const val NAME: String = "Kreate"

        const val DESCRIPTION: String = "A helper plugin for setting up enterprise-grade Gradle Kotlin projects."

        const val GROUP: String = "com.davils"

        const val INCEPTION_YEAR: Int = 2025
    }

    object Compatibility {
        const val TARGET_JAVA_VERSION: Int = 25

        const val MIN_GRADLE_VERSION: String = "9.9.0"

        const val MIN_GRADLE_KOTLIN_VERSION: String = "2.4"
    }

    object Quality {
        const val MINIMUM_COVERAGE: Int = 80

        const val KREATE_RULES_MODULE: String = "com.davils:kreate-detekt-rules"
    }

    object Organization {
        const val NAME: String = "Davils"

        const val EMAIL: String = "development@davils.com"

        const val WEBSITE_URL: String = "https://www.davils.com"

        const val TIMEZONE: String = "Europe/Berlin"
    }

    object VersionControl {
        const val CI_SYSTEM: String = "Github Actions"

        const val CI_URL: String = "https://github.com/davils-com/kreate/actions"

        const val SCM_CONNECTION: String = "scm:git:https://github.com/davils-com/kreate.git"

        const val SCM_DEVELOPER_CONNECTION: String = "scm:git:ssh://git@github.com:davils-com/kreate.git"

        const val SCM_URL: String = "https://github.com/davils-com/kreate.git"
    }

    object Legal {
        const val LICENSE_NAME: String = "Apache 2.0"

        const val LICENSE_URL: String = "https://github.com/davils-com/kreate/blob/main/LICENSE"

        const val LICENSE_DISTRIBUTION: String = "repo"
    }

    object Repository {
        const val NAME: String = "Davils"

        const val HOST: String = "repo.davils.com"

        const val RELEASES_URL: String = "https://repo.davils.com/releases"

        const val SNAPSHOTS_URL: String = "https://repo.davils.com/snapshots"

        const val USERNAME_VARIABLE: String = "DAVILS_MAVEN_NAME"

        const val PASSWORD_VARIABLE: String = "DAVILS_MAVEN_SECRET"
    }

    object IssueManagement {
        const val SYSTEM: String = "Github Issues"

        const val URL: String = "https://github.com/davils-com/kreate/issues"
    }
}
