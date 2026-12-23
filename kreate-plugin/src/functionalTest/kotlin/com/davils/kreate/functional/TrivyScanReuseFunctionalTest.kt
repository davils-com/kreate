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

import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import org.gradle.testkit.runner.BuildResult
import org.gradle.testkit.runner.TaskOutcome
import java.io.File
import kotlin.io.path.createTempDirectory

private const val VULNERABILITY_SCAN: String = "kreateTrivyVulnerabilityScan"

private val SCANS: List<String> = listOf(VULNERABILITY_SCAN, "kreateTrivyLicenseScan", "kreateTrivySecretScan")

private const val PAST_THE_WINDOW_MILLIS: Long = 1100

private const val CRASH: Int = 2

private const val REPORT_FILE: String = "vulnerabilities.json"

private const val EXIT_CODE_FILE: String = "exit-code"

private const val CLEAN_REPORT: String = """{"SchemaVersion":2}"""

private const val VULNERABLE_REPORT: String =
    """{"Results":[{"Target":"gradle.lockfile","Vulnerabilities":[{"VulnerabilityID":"CVE-2026-1",""" +
        """"PkgName":"org.example:lib","InstalledVersion":"1.0.0","Severity":"HIGH","Title":"A flaw"}]}]}"""

private fun BuildResult.outcomeOf(task: String): TaskOutcome? = task(":$task")?.outcome

class TrivyScanReuseFunctionalTest : FunSpec({
    val workspace = kreateWorkspace()

    fun File.trivyReports(report: String) = resolve(REPORT_FILE).writeText(report)

    fun File.trivyExitsWith(exitCode: Int) = resolve(EXIT_CODE_FILE).writeText("$exitCode\n")

    fun KreateBuildFixture.installFakeTrivy(): File {
        val toolDirectory = createTempDirectory(workspace.toPath(), "tool").toFile()
        toolDirectory.trivyReports(CLEAN_REPORT)
        toolDirectory.trivyExitsWith(0)
        val trivy = toolDirectory.resolve("trivy")
        trivy.writeText(
            $$"""
            #!/bin/sh
            report='$$CLEAN_REPORT'
            case "$*" in
                *"--scanners vuln"*) report=$(cat "$${toolDirectory.resolve(REPORT_FILE).absolutePath}") ;;
            esac
            while [ $# -gt 0 ]; do
                if [ "$1" = "--output" ]; then
                    printf '%s' "$report" > "$2"
                fi
                shift
            done
            exit "$(cat "$${toolDirectory.resolve(EXIT_CODE_FILE).absolutePath}")"
            """.trimIndent() + "\n"
        )
        trivy.setExecutable(true)
        withEnvironment("PATH", "${toolDirectory.absolutePath}${File.pathSeparator}${System.getenv("PATH")}")
        return toolDirectory
    }

    fun newBuild(assuranceBlock: String): KreateBuildFixture {
        val fixture = KreateBuildFixture.createIn(workspace)
        fixture.writeSettings()
        fixture.writeBuild(
            """
            ${KreateBuildFixture.platformBlock}

            assurance { $assuranceBlock }

            trivy {
                enabled = true
                useInstalled = true
            }
            """.trimIndent()
        )
        val script = fixture.file("build.gradle.kts")
        fixture.write("build.gradle.kts", "import java.time.Duration\n\n" + script.readText())
        fixture.write("gradle.lockfile", "empty=\n")
        fixture.writeKotlin("com/example/Sample.kt", "package com.example\n\nclass Sample")
        return fixture
    }

    context("the vulnerability scan of an unchanged lock file").config(enabledOrReasonIf = requiresPosixShell) {
        test("is up to date inside the reuse window") {
            val fixture = newBuild("enabled = true")
            fixture.installFakeTrivy()
            fixture.build(VULNERABILITY_SCAN)

            val second = fixture.build(VULNERABILITY_SCAN)

            second.outcomeOf(VULNERABILITY_SCAN) shouldBe TaskOutcome.UP_TO_DATE
            second.output shouldContain "Reusing configuration cache."
        }

        test("finds an advisory published after the last run once the reuse window is over") {
            val fixture = newBuild("enabled = true; reuseVerdictFor = Duration.ofSeconds(1)")
            val trivy = fixture.installFakeTrivy()
            fixture.build("kreateAssurance")

            trivy.trivyReports(VULNERABLE_REPORT)
            Thread.sleep(PAST_THE_WINDOW_MILLIS)
            val second = fixture.buildAndFail("kreateAssurance")

            second.output shouldContain "HIGH CVE-2026-1 org.example:lib: A flaw"
            second.output shouldContain "Kreate assurance [FINDINGS]"
            second.output shouldContain "Reusing configuration cache."
        }

        test("finds it without the gate too") {
            val fixture = newBuild("reuseVerdictFor = Duration.ofSeconds(1)")
            val trivy = fixture.installFakeTrivy()
            fixture.build(VULNERABILITY_SCAN)

            trivy.trivyReports(VULNERABLE_REPORT)
            Thread.sleep(PAST_THE_WINDOW_MILLIS)
            val second = fixture.buildAndFail(VULNERABILITY_SCAN)

            second.output shouldContain "Trivy found CVEs in dependencies!"
        }
    }

    context("a scan that could not finish").config(enabledOrReasonIf = requiresPosixShell) {
        test("runs again although no input changed, and only a finished one is reused") {
            val fixture = newBuild("enabled = true")
            val trivy = fixture.installFakeTrivy()
            trivy.trivyExitsWith(CRASH)
            val crashed = fixture.buildAndFail("kreateAssurance")

            trivy.trivyExitsWith(0)
            val repaired = fixture.build("kreateAssurance", "--continue")
            val unchanged = fixture.build("kreateAssurance", "--continue")

            crashed.output shouldContain "Kreate assurance [INCOMPLETE]"
            repaired.output shouldContain "Kreate assurance [PASSED]"
            SCANS.forEach { scan ->
                crashed.outcomeOf(scan) shouldBe TaskOutcome.SUCCESS
                repaired.outcomeOf(scan) shouldBe TaskOutcome.SUCCESS
                unchanged.outcomeOf(scan) shouldBe TaskOutcome.UP_TO_DATE
            }
            unchanged.output shouldContain "Reusing configuration cache."
        }
    }
})
