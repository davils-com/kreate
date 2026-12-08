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

import com.davils.buildlogic.Project
import org.gradle.api.artifacts.dsl.LockMode
import org.gradle.api.tasks.testing.logging.TestExceptionFormat
import org.gradle.api.tasks.testing.logging.TestLogEvent
import org.jetbrains.kotlin.gradle.dsl.KotlinJvmProjectExtension
import org.jetbrains.kotlin.gradle.dsl.KotlinVersion
import org.jetbrains.kotlin.gradle.tasks.KotlinCompile

plugins {
    java
}

java {
    val target = JavaVersion.toVersion(Project.Compatibility.TARGET_JAVA_VERSION)
    sourceCompatibility = target
    targetCompatibility = target
}

plugins.withId("org.jetbrains.kotlin.jvm") {
    extensions.configure<KotlinJvmProjectExtension> {
        explicitApi()
        jvmToolchain(Project.Compatibility.TARGET_JAVA_VERSION)

        compilerOptions {
            allWarningsAsErrors = true
        }
    }
}

plugins.withId("org.gradle.kotlin.kotlin-dsl") {
    val gradleKotlin = KotlinVersion.fromVersion(Project.Compatibility.MIN_GRADLE_KOTLIN_VERSION)

    tasks.withType<KotlinCompile>().configureEach {
        compilerOptions {
            apiVersion = gradleKotlin
            languageVersion = gradleKotlin
        }
    }
}

dependencyLocking {
    lockMode = LockMode.STRICT
}

configurations.matching { it.name == JavaPlugin.RUNTIME_CLASSPATH_CONFIGURATION_NAME }.configureEach {
    resolutionStrategy.activateDependencyLocking()
}

val libs = extensions.getByType<VersionCatalogsExtension>().named("libs")
val bouncyCastleFloor = libs.findVersion("tooling-bouncycastle").get().requiredVersion
val bouncyCastleModules = listOf("bcprov-jdk18on", "bcpg-jdk18on", "bcpkix-jdk18on", "bcutil-jdk18on")

configurations.matching { it.name == "kotlinBouncyCastleConfiguration" }.configureEach {
    val bouncyCastleConfiguration = name
    val constraintHandler = project.dependencies.constraints
    bouncyCastleModules.forEach { module ->
        constraintHandler.add(bouncyCastleConfiguration, "org.bouncycastle:$module:$bouncyCastleFloor") {
            because("CVE-2026-8763 and CVE-2026-13506")
        }
    }
}

tasks.withType<ValidatePlugins>().configureEach {
    failOnWarning = true
    enableStricterValidation = true
}

tasks.withType<AbstractArchiveTask>().configureEach {
    isPreserveFileTimestamps = false
    isReproducibleFileOrder = true
    dirPermissions { unix("rwxr-xr-x") }
    filePermissions { unix("rw-r--r--") }
}

val manifestVersion = provider { project.version.toString() }
val manifestTitle = Project.Identity.NAME

tasks.withType<Jar>().configureEach {
    manifest {
        attributes(
            "Implementation-Title" to manifestTitle,
            "Implementation-Version" to manifestVersion
        )
    }
}

tasks.withType<Test>().configureEach {
    useJUnitPlatform()

    testLogging {
        events(TestLogEvent.FAILED, TestLogEvent.SKIPPED)
        exceptionFormat = TestExceptionFormat.FULL
    }
}
