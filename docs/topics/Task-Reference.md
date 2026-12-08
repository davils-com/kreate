# Task reference

<link-summary>
Every task %product% registers: what enables it, what it consumes, and what it produces.
</link-summary>

<card-summary>
A complete index of %product%'s tasks, their inputs and outputs, and their caching behaviour.
</card-summary>

Task names are part of %product%'s public contract. They all follow one scheme: the `kreate`
prefix, then the feature, then the action, in camel case. The test suites are the one exception,
and deliberately so — see below.

<tip>
List what is actually registered in your project with
<code>./gradlew tasks --group kreate</code>. A task you do not see is a feature you have not
enabled — nothing is registered speculatively.
</tip>

## JNI

Registered when `platform.jvm.jni.enabled` is `true`. See [JNI build pipeline](JNI-Build-Pipeline.md)
for how they fit together.

<table>
    <tr>
        <td>Task</td>
        <td>Purpose</td>
        <td>Inputs</td>
        <td>Outputs</td>
    </tr>
    <tr>
        <td><code>kreateJniInitialize</code></td>
        <td>Scaffolds the native project on first run.</td>
        <td>Project name</td>
        <td><code>jni/&lt;name&gt;/</code></td>
    </tr>
    <tr>
        <td><code>kreateJniHeaders</code></td>
        <td>Generates JNI declarations from compiled <code>native</code> methods.</td>
        <td>Compiled main classes</td>
        <td><code>build/generated/jni/include/</code></td>
    </tr>
    <tr>
        <td><code>kreateJniConfigure</code></td>
        <td>Runs the CMake configure step.</td>
        <td><code>CMakeLists.txt</code>, include paths, JDK, absolute paths</td>
        <td><code>build/jni/&lt;os&gt;-&lt;arch&gt;/cmake/CMakeCache.txt</code></td>
    </tr>
    <tr>
        <td><code>kreateJniBuild</code></td>
        <td>Compiles and links the shared library.</td>
        <td>Native sources, generated headers, CMake cache</td>
        <td><code>build/jni/&lt;os&gt;-&lt;arch&gt;/lib/</code></td>
    </tr>
    <tr>
        <td><code>kreateJniLoader</code></td>
        <td>Generates the runtime loader for packaged natives.</td>
        <td>Package name, resource path</td>
        <td><code>build/generated/jni/kotlin/</code></td>
    </tr>
    <tr>
        <td><code>kreateJniStage</code></td>
        <td>
            Stages the host library with a <code>native.properties</code> for a publishing build
            on another machine. Registered only with
            <a href="JNI-Publishing.md">per-platform publishing</a>.
        </td>
        <td>Built library, group, artifact, version, Git commit</td>
        <td><code>build/kreate/jni-stage/&lt;artifact&gt;/&lt;os&gt;-&lt;arch&gt;/</code> of the root project</td>
    </tr>
    <tr>
        <td><code>kreateJniVerifyPlatforms</code></td>
        <td>
            Fails when a platform selected for publishing has no binary, when a staged library
            does not match its <code>native.properties</code>, or when the project publishes no
            library next to its platform artifacts. Registered only with
            <a href="JNI-Publishing.md">per-platform publishing</a>.
        </td>
        <td>Selected platforms, staged and built libraries</td>
        <td>—</td>
    </tr>
    <tr>
        <td><code>kreateJniNativeJar&lt;Platform&gt;</code></td>
        <td>
            Packages one platform's library, for example <code>kreateJniNativeJarLinuxX64</code>.
            One task per selected platform.
        </td>
        <td>Staged or built library for that platform</td>
        <td><code>build/libs/&lt;name&gt;-&lt;platform&gt;.jar</code></td>
    </tr>
    <tr>
        <td><code>kreateJniNativeJars</code></td>
        <td>Lifecycle task over every selected platform.</td>
        <td>—</td>
        <td>—</td>
    </tr>
</table>

<note>
The JNI pipeline runs <b>after</b> Kotlin compilation, not before it. The headers are derived
from the compiled <code>external</code> declarations, so the ordering is a requirement rather
than a preference — and it keeps a native build off the critical path of every Kotlin compile.
Test and run tasks depend on <code>kreateJniBuild</code>, which is where the library is actually
needed.
</note>

## C-interop

Registered when `platform.multiplatform.cInterop.enabled` is `true`. Which tasks exist depends on
the configured `language`.

<table>
    <tr>
        <td>Task</td>
        <td>Languages</td>
        <td>Purpose</td>
    </tr>
    <tr>
        <td><code>kreateCInteropInitialize</code></td>
        <td>All</td>
        <td>Scaffolds the Cargo or CMake project.</td>
    </tr>
    <tr>
        <td><code>kreateCInteropDependencies</code></td>
        <td>Rust</td>
        <td>Adds the required crates to <code>Cargo.toml</code>.</td>
    </tr>
    <tr>
        <td><code>kreateCInteropConfigure</code></td>
        <td>Rust</td>
        <td>Configures the Cargo build for the target list.</td>
    </tr>
    <tr>
        <td><code>kreateCInteropScript</code></td>
        <td>Rust</td>
        <td>Generates <code>build.rs</code> for header generation.</td>
    </tr>
    <tr>
        <td><code>kreateCInteropCompile</code></td>
        <td>All</td>
        <td>Builds the native library for every configured target.</td>
    </tr>
    <tr>
        <td><code>kreateCInteropDefinitions</code></td>
        <td>All</td>
        <td>Writes the <code>.def</code> files Kotlin/Native consumes.</td>
    </tr>
</table>

## Security and compliance

Registered when `trivy.enabled` is `true`.

<table>
    <tr>
        <td>Task</td>
        <td>Purpose</td>
        <td>Consumes</td>
    </tr>
    <tr>
        <td><code>kreateTrivyScan</code></td>
        <td>Aggregate — runs all three scans below.</td>
        <td>—</td>
    </tr>
    <tr>
        <td><code>kreateTrivyVulnerabilityScan</code></td>
        <td>Finds known CVEs in dependencies.</td>
        <td>Dependency lock files</td>
    </tr>
    <tr>
        <td><code>kreateTrivyLicenseScan</code></td>
        <td>Checks licence compliance.</td>
        <td>Dependency lock files</td>
    </tr>
    <tr>
        <td><code>kreateTrivyMisconfigScan</code></td>
        <td>Scans the project for insecure configuration. Only with <code>misconfig { enabled }</code>.</td>
        <td>Project directory</td>
    </tr>
    <tr>
        <td><code>kreateTrivyFilesystemScan</code></td>
        <td>Scans the whole project directory. Only with <code>filesystem { enabled }</code>.</td>
        <td>Project directory</td>
    </tr>
    <tr>
        <td><code>kreateTrivySecretScan</code></td>
        <td>Finds hard-coded credentials.</td>
        <td>Source files, <code>trivy-secret.yaml</code></td>
    </tr>
</table>

<warning>
The vulnerability and licence scans read Gradle dependency lock files. Without them the scans
have nothing to inspect, so they fail unless <code>failOnMissingLockFiles</code> is
<code>false</code>. Enable Kreate's locking feature with
<code>project { dependencyLocking { enabled = true } }</code> and write the lock files with
<code>./gradlew kreateResolveAndLockAll --write-locks</code>. See
<a href="Dependency-Locking.md">Dependency locking</a>.
</warning>

## Software assurance

Registered when `assurance.enabled` is `true`. See [Software assurance](Assurance-Overview.md).

<table>
    <tr>
        <td>Task</td>
        <td>Purpose</td>
        <td>Consumes</td>
    </tr>
    <tr>
        <td><code>kreateAssurance</code></td>
        <td>Decides whether the build passes the gate. Runs on <code>check</code> unless
            <code>runOnCheck</code> is <code>false</code>.</td>
        <td>Finding documents, baseline, ignore rules</td>
    </tr>
    <tr>
        <td><code>kreateAdvisoryAudit</code></td>
        <td>Audits the resolved dependencies against OSV.dev. Only with
            <code>advisories { enabled }</code>.</td>
        <td>Resolved dependencies</td>
    </tr>
    <tr>
        <td><code>kreateDependencyPolicy</code></td>
        <td>Checks the dependencies, repositories, locking, verification and wrapper against the dependency
            policy. Only with <code>dependencyPolicy { enabled }</code>.</td>
        <td>The resolved dependency graph, lock file, verification metadata, wrapper properties</td>
    </tr>
    <tr>
        <td><code>kreateStandardsInventory</code></td>
        <td>Checks that every declared standard was reviewed, that no review is due and that the files name no
            undeclared standard. Only with <code>standards { enabled }</code>.</td>
        <td>The declarations, <code>standards.lock</code>, the files of the project</td>
    </tr>
    <tr>
        <td><code>kreateStandardsAudit</code></td>
        <td>Compares the reviewed state of every declared standard with what its body publishes today. Only
            with <code>standards { enabled }</code>.</td>
        <td>The declarations, <code>standards.lock</code>, the services of the issuing bodies</td>
    </tr>
    <tr>
        <td><code>kreateStandardsReview</code></td>
        <td>Records the review of standards in <code>standards.lock</code>; <code>--standard</code>,
            <code>--all</code>, <code>--note</code>, <code>--prune</code>.</td>
        <td>The snapshots of <code>kreateStandardsAudit</code></td>
    </tr>
    <tr>
        <td><code>kreateDependencyOutdated</code></td>
        <td>Measures how far the direct dependencies lag behind, through deps.dev. Only with
            <code>dependencyPolicy { checkOutdated }</code>.</td>
        <td>The direct dependencies</td>
    </tr>
    <tr>
        <td><code>kreateDependencyAdd</code></td>
        <td>Checks a module and adds exactly the checked version to <code>gradle/libs.versions.toml</code>.
            Root project only; <code>--module</code>, <code>--alias</code>, <code>--force</code>,
            <code>--dry-run</code>.</td>
        <td>The version catalog</td>
    </tr>
    <tr>
        <td><code>kreateDependencyFix</code></td>
        <td>Raises vulnerable and dynamic versions in the catalog, as a diff unless <code>--apply</code>.
            Root project only.</td>
        <td>The version catalog, the advisory audit</td>
    </tr>
    <tr>
        <td><code>kreateDependencyTrust</code></td>
        <td>Assesses the age of the dependencies and the scorecard of their sources through deps.dev.
            Only with <code>trust { enabled }</code>.</td>
        <td>The resolved dependency graph</td>
    </tr>
    <tr>
        <td><code>kreateDependencyConfusion</code></td>
        <td>Looks for typosquatting, inflated versions, plugin markers that lead elsewhere and, on request,
            internal modules in the public repository. Only with <code>confusion { enabled }</code>.</td>
        <td>The resolved dependency graph</td>
    </tr>
    <tr>
        <td><code>kreateDependencyInspect</code></td>
        <td>Inspects what the resolved dependencies contain. Only with
            <code>inspection { enabled }</code>.</td>
        <td>Jars and POMs of the dependencies</td>
    </tr>
    <tr>
        <td><code>kreateAssuranceReport</code></td>
        <td>Writes the reports. Runs after <code>kreateAssurance</code>, also when that fails.</td>
        <td>Finding documents, baseline, ignore rules</td>
    </tr>
    <tr>
        <td><code>kreateAssuranceBaselineCreate</code></td>
        <td>Records the current findings. Refuses to while a source is incomplete.</td>
        <td>Finding documents</td>
    </tr>
    <tr>
        <td><code>kreateAssuranceBaselinePrune</code></td>
        <td>Removes what no longer occurs. Never adds anything.</td>
        <td>Finding documents, baseline</td>
    </tr>
</table>

## Detekt

Registered when `project.detekt.enabled` is `true`.

<table>
    <tr>
        <td>Task</td>
        <td>Purpose</td>
        <td>Outputs</td>
    </tr>
    <tr>
        <td><code>kreateDetekt</code></td>
        <td>Runs Detekt over every source set that has sources. Runs as part of <code>check</code>.</td>
        <td><code>build/reports/detekt/&lt;task&gt;/</code></td>
    </tr>
    <tr>
        <td><code>kreateFormatApply</code></td>
        <td>Rewrites the Kotlin sources to follow the formatting rules. Only with <code>formatting</code>.</td>
        <td>The sources</td>
    </tr>
</table>

## API validation

Registered when `project.apiValidation.enabled` is `true`. See
[Binary compatibility validation](API-Validation-Overview.md).

<table>
    <tr>
        <td>Task</td>
        <td>Purpose</td>
        <td>Outputs</td>
    </tr>
    <tr>
        <td><code>kreateApiDump</code></td>
        <td>Records the public binary interface. Commit the result.</td>
        <td><code>api/&lt;project&gt;.api</code></td>
    </tr>
    <tr>
        <td><code>kreateApiCheck</code></td>
        <td>Fails when the interface no longer matches the dump. Runs as part of <code>check</code>.</td>
        <td><code>build/kreate/api/&lt;project&gt;.api</code></td>
    </tr>
    <tr>
        <td><code>kreateApiSemverCheck</code></td>
        <td>Fails when the version is too low for how the API changed since the last release. Only with
            <code>semver { enabled }</code>.</td>
        <td><code>build/kreate/api/semver.txt</code></td>
    </tr>
</table>

## Developer tools

See [Developer tools](Developer-Tools.md) and the workspace section of the assurance overview.

<table>
    <tr>
        <td>Task</td>
        <td>Purpose</td>
        <td>Outputs</td>
    </tr>
    <tr>
        <td><code>kreateGitHookInstall</code>, <code>kreateGitHookUninstall</code></td>
        <td>Install or remove the pre-commit hook. Root project, with <code>gitHooks { enabled }</code>.</td>
        <td><code>.git/hooks/pre-commit</code></td>
    </tr>
    <tr>
        <td><code>kreateGitHookRun</code></td>
        <td>Runs the tasks of the hook.</td>
        <td>-</td>
    </tr>
    <tr>
        <td><code>kreateDoctor</code></td>
        <td>Checks Java, Gradle, Git, Trivy, the proxy, the network and the cache. Root project.</td>
        <td>-</td>
    </tr>
    <tr>
        <td><code>kreateExplain</code></td>
        <td>Explains a rule; <code>--rule</code>. With <code>assurance { enabled }</code>.</td>
        <td>-</td>
    </tr>
    <tr>
        <td><code>kreateAssuranceConfig</code>, <code>kreateAssuranceConfigLint</code></td>
        <td>Show the effective configuration; report settings that weaken the gate.</td>
        <td><code>build/kreate/assurance/config.json</code></td>
    </tr>
    <tr>
        <td><code>kreateWorkspaceCheck</code>, <code>kreateWorkspaceAffected</code>, <code>kreateWorkspaceGraph</code></td>
        <td>Check, select and draw the projects of the build. Root project, with <code>workspace { enabled }</code>.</td>
        <td><code>build/kreate/workspace</code></td>
    </tr>
    <tr>
        <td><code>kreateAssuranceIngest</code></td>
        <td>Reads the reports of Detekt, Kover and the API check into the gate. With
            <code>reports { ingestQuality }</code>.</td>
        <td><code>build/kreate/assurance/documents/quality.json</code></td>
    </tr>
    <tr>
        <td><code>kreateAssuranceAggregate</code></td>
        <td>Puts the gates of all projects into one report. Root project, with <code>aggregate { enabled }</code>.</td>
        <td><code>build/kreate/assurance/aggregate</code></td>
    </tr>
    <tr>
        <td><code>kreateAssurancePolicyCheck</code>, <code>kreateAssurancePolicyTemplate</code></td>
        <td>Check the build against the policy named by <code>-Pkreate.assurance.policy</code>; write a
            policy from the current settings.</td>
        <td><code>build/kreate/assurance/policy-template.json</code></td>
    </tr>
    <tr>
        <td><code>kreateDependencyGraph</code></td>
        <td>Draws the resolved dependencies of a project; <code>--format</code>.</td>
        <td><code>build/kreate/dependencies</code></td>
    </tr>
</table>

## Changelog

Registered when `project.changelog.enabled` is `true`. See [Changelog](Changelog.md).

<table>
    <tr>
        <td>Task</td>
        <td>Purpose</td>
        <td>Outputs</td>
    </tr>
    <tr>
        <td><code>kreateChangelogCheck</code></td>
        <td>Checks the structure and that the project version has a section. Runs as part of
            <code>check</code>.</td>
        <td><code>build/kreate/changelog/check.txt</code></td>
    </tr>
    <tr>
        <td><code>kreateChangelogGenerate</code></td>
        <td>Writes the next section from conventional commits; <code>--release</code>, <code>--from</code>,
            <code>--write</code>.</td>
        <td><code>build/kreate/changelog/next.md</code></td>
    </tr>
    <tr>
        <td><code>kreateChangelogNotes</code></td>
        <td>Writes the section of a release as notes; <code>--release</code>.</td>
        <td><code>build/kreate/changelog/notes.md</code></td>
    </tr>
</table>

## License header

Registered when `project.licenseHeader.enabled` is `true`. See [License header](Project-License-Header.md).

<table>
    <tr>
        <td>Task</td>
        <td>Purpose</td>
        <td>Outputs</td>
    </tr>
    <tr>
        <td><code>kreateLicenseHeaderCheck</code></td>
        <td>Checks that every selected file starts with the license header. Runs as part of
            <code>check</code>.</td>
        <td><code>build/kreate/license/headers.txt</code></td>
    </tr>
</table>

## Release guard

Registered when `project.publish.releaseGuard.enabled` is `true`. See [Release guard](Publishing-Release-Guard.md).

<table>
    <tr>
        <td>Task</td>
        <td>Purpose</td>
        <td>Outputs</td>
    </tr>
    <tr>
        <td><code>kreateReleaseGuard</code></td>
        <td>Refuses to publish a version that does not belong to the build. Every task that publishes
            to a Maven repository depends on it.</td>
        <td>-</td>
    </tr>
</table>

## Configuration schema

Registered when `project.configurationSchema.enabled` is `true`. The dump and the check read and
write the same files, so they are never run in one invocation. See
[Configuration schema validation](Configuration-Schema-Overview.md).

<table>
    <tr>
        <td>Task</td>
        <td>Purpose</td>
        <td>Outputs</td>
    </tr>
    <tr>
        <td><code>kreateConfigSchemaDump</code></td>
        <td>Records the JSON Schema export of every declared schema. Commit the result.</td>
        <td><code>config-schema/&lt;name&gt;.json</code></td>
    </tr>
    <tr>
        <td><code>kreateConfigSchemaCheck</code></td>
        <td>Fails on a schema change that breaks a deployed document. Runs as part of <code>check</code>.</td>
        <td><code>build/kreate/configuration/schema-check.txt</code></td>
    </tr>
    <tr>
        <td><code>kreateConfigValidate</code></td>
        <td>Fails when one of this repository's own configuration files would not load. Runs as part of <code>check</code>.</td>
        <td><code>build/kreate/configuration/validation.txt</code></td>
    </tr>
</table>

## Benchmarks

Registered when `project.benchmark.enabled` is `true`. None of these is wired into `check`
or `build`. See [Benchmarks](Benchmark-Overview.md).

<table>
    <tr>
        <td>Task</td>
        <td>Purpose</td>
        <td>Outputs</td>
    </tr>
    <tr>
        <td><code>kreateBenchmarkReport</code></td>
        <td>Copies the newest kotlinx-benchmark run to a path other tasks can depend on.</td>
        <td><code>build/reports/kreate/benchmark/&lt;profile&gt;/</code></td>
    </tr>
    <tr>
        <td><code>kreateBenchmarkBaseline</code></td>
        <td>Records the current results as the baseline. Commit the file.</td>
        <td><code>benchmarks/baseline.json</code></td>
    </tr>
    <tr>
        <td><code>kreateBenchmarkCheck</code></td>
        <td>Runs the benchmarks and fails when one got measurably slower.</td>
        <td><code>build/reports/kreate/benchmark/comparison.md</code></td>
    </tr>
</table>

## Dependency locking

Registered when `project.dependencyLocking.enabled` is `true`. See
[Dependency locking](Dependency-Locking.md).

<table>
    <tr>
        <td>Task</td>
        <td>Purpose</td>
        <td>Outputs</td>
    </tr>
    <tr>
        <td><code>kreateResolveAndLockAll</code></td>
        <td>
            Resolves every locked classpath so that <code>--write-locks</code> records all of
            them. Requires <code>--write-locks</code> and is not compatible with the
            configuration cache.
        </td>
        <td><code>gradle.lockfile</code></td>
    </tr>
</table>

## Native toolchain

Registered in every project with a Kotlin/Native target, however the target was declared. See
[Multiplatform targets](Multiplatform-Targets.md#the-verified-toolchain).

<table>
    <tr>
        <td>Task</td>
        <td>Purpose</td>
        <td>Outputs</td>
    </tr>
    <tr>
        <td><code>kreateNativeToolchainInstall</code></td>
        <td>
            Extracts the toolchain archives that Gradle resolved and verified into the Kotlin/Native
            data directory, before the Kotlin plugin prepares its distribution. Fails without
            <code>com.davils.kreate.settings</code> and the repository of
            <code>kreateSettings.nativeToolchainRepository(this)</code>, and on a host other than macOS
            on ARM64, Linux on x86_64 and Windows on x86_64. Never up to date: it hashes every archive
            on each run and extracts only what changed.
        </td>
        <td><code>dependencies</code> in the Kotlin/Native data directory</td>
    </tr>
    <tr>
        <td><code>kreateNativeToolchainGuard</code></td>
        <td>
            Runs before every native compile, link and cinterop task and fails when the compiler
            downloaded part of its toolchain itself. Never up to date.
        </td>
        <td>None</td>
    </tr>
    <tr>
        <td><code>kreateNativeToolchainAudit</code></td>
        <td>
            Checks the same after every native compile, link and cinterop task, so a download
            during them fails the build that made it. Never up to date.
        </td>
        <td>None</td>
    </tr>
</table>

## Local development

Registered on the **root project** when `local.enabled` is `true`, which it is by default. The
tasks do nothing until one is run by name, and all of them refuse to run in CI. See
[Local development](Local-Development-Overview.md).

<table>
    <tr>
        <td>Task</td>
        <td>Purpose</td>
        <td>Outputs</td>
    </tr>
    <tr>
        <td><code>kreateLocalPublish</code></td>
        <td>
            Runs <code>publishToMavenLocal</code> at a <code>-local-SNAPSHOT</code> version and records the
            coordinates, so that other checkouts resolve this build.
        </td>
        <td><code>$GRADLE_USER_HOME/kreate/local/&lt;group&gt;.&lt;library&gt;.properties</code></td>
    </tr>
    <tr>
        <td><code>kreateLocalPublishAll</code></td>
        <td>
            Runs the above across a declared workspace in dependency order. Accepts
            <code>--from</code> and <code>--only</code>. Registered only where a workspace is
            declared.
        </td>
        <td>One record per repository</td>
    </tr>
    <tr>
        <td><code>kreateLocalStatus</code></td>
        <td>
            Reports what is published locally and verifies it is really installed, or names the
            reason local mode is off, and checks the setup of the build, naming the fix for every
            gap.
        </td>
        <td>None</td>
    </tr>
    <tr>
        <td><code>kreateLocalTrustCheck</code></td>
        <td>
            Fails when <code>gradle/verification-metadata.xml</code> cannot be read unambiguously,
            carries a variant of the trust rule for local builds, lacks it while local mode is on,
            or records the checksums of a local build. In a repository that adopts the rule, also
            when it trusts <code>com.davils</code> artifacts beyond it, does not verify signatures
            and metadata, trusts another key for <code>com.davils</code>, ignores the signing key,
            records a checksum or a key of its own for a <code>com.davils</code> component, or
            verifies leniently, and when removing the rule by its exact text would leave it in
            force.
            Stays registered with <code>local { enabled = false }</code>. Part of
            <code>check</code>.
        </td>
        <td><code>build/kreate/local/trust-check.txt</code></td>
    </tr>
    <tr>
        <td><code>kreateLocalClean</code></td>
        <td>
            Removes exactly the coordinates the records name, and the records. Widened to a full
            sweep with <code>-Pkreate.local.clean.all=true</code>.
        </td>
        <td>None</td>
    </tr>
</table>

## Build constants

<table>
    <tr>
        <td>Task</td>
        <td>Purpose</td>
        <td>Outputs</td>
    </tr>
    <tr>
        <td><code>kreateBuildConstants</code></td>
        <td>Generates a Kotlin object from the configured constants.</td>
        <td><code>build/&lt;path&gt;/&lt;package&gt;/&lt;ClassName&gt;.kt</code></td>
    </tr>
</table>

Registered when `project.buildConstant.enabled` is `true`, and wired to run before Kotlin
compilation so the generated code is always available to your sources.

## Test suites

<table>
    <tr>
        <td>Task</td>
        <td>Purpose</td>
        <td>On <code>check</code></td>
    </tr>
    <tr>
        <td><code>unitTest</code></td>
        <td>Runs the tests in <code>src/unitTest/kotlin</code>.</td>
        <td>yes</td>
    </tr>
    <tr>
        <td><code>integrationTest</code></td>
        <td>Runs the tests in <code>src/integrationTest/kotlin</code>, ordered after <code>unitTest</code>.</td>
        <td>no</td>
    </tr>
    <tr>
        <td><code>&lt;suite&gt;</code></td>
        <td>One task per registered suite, named after it.</td>
        <td>per <code>runOnCheck</code></td>
    </tr>
    <tr>
        <td><code>&lt;target&gt;&lt;Suite&gt;</code></td>
        <td>Multiplatform: one task per JVM target, for example <code>jvmUnitTest</code>. The suite's own task runs all of them.</td>
        <td>per <code>runOnCheck</code></td>
    </tr>
</table>

Registered when `project.tests.enabled` is `true`. These carry no `kreate` prefix and sit in
Gradle's `verification` group rather than a `kreate` one, because a suite is not a %product%
feature: it is the project's own test task under a more honest name, and it belongs where a
developer and a CI pipeline already look for it. See [](Testing-Suites.md).

### Inputs and outputs

<deflist type="wide">
    <def title="Inputs">
        The suite's compiled classes and its runtime classpath, plus every execution setting —
        tag filters, system properties, environment variables and JVM arguments — as task inputs.
        Changing any of them re-runs the task.
    </def>
    <def title="Outputs">
        <code>build/test-results/&lt;suite&gt;/*.xml</code> when XML reporting is on, and
        <code>build/reports/tests/&lt;suite&gt;/index.html</code> when HTML reporting is on.
    </def>
    <def title="Up-to-date">
        Like any Gradle test task. Set <code>alwaysRun = true</code> on the suite, or
        <code>alwaysRunTests = true</code> on the block, to opt out of the check.
    </def>
</deflist>

### Ordering

`mustRunAfterSuites` produces ordering constraints, not dependencies. `integrationTest` runs after
`unitTest` when both are in the build, and asking for either alone pulls in only that one. On a
multiplatform project the constraint is applied per target as well, so `jvmIntegrationTest` runs
after `jvmUnitTest` even when the aggregate tasks are not requested.

### The conventional test task

Disabled and removed from `check` unless `project.tests.legacyTestSourceSet` says otherwise — see
[](Testing-Suites-Migration.md). On a multiplatform project the per-target tasks are disabled but
the `check` → `allTests` edge survives, because the Kotlin plugin's aggregate report has no removal
API; the tasks are reported as `SKIPPED`.

## Tasks %product% configures but does not register

Some integrations configure someone else's tasks rather than adding their own. %product% applies
those plugins for you — see [](Plugin-Management.md) — but the tasks are theirs, and so is their
contract. These names carry no `kreate` prefix.

<table>
    <tr>
        <td>Task</td>
        <td>Registered by</td>
        <td>Purpose</td>
    </tr>
    <tr>
        <td><code>detekt</code></td>
        <td><code>dev.detekt</code></td>
        <td>Static analysis. See <a href="Detekt-Overview.md">Detekt</a>.</td>
    </tr>
    <tr>
        <td><code>koverHtmlReport</code></td>
        <td><code>org.jetbrains.kotlinx.kover</code></td>
        <td>Browsable coverage report.</td>
    </tr>
    <tr>
        <td><code>koverXmlReport</code></td>
        <td><code>org.jetbrains.kotlinx.kover</code></td>
        <td>JaCoCo-format XML, for CI and dashboards.</td>
    </tr>
    <tr>
        <td><code>koverLog</code></td>
        <td><code>org.jetbrains.kotlinx.kover</code></td>
        <td>Prints the coverage summary a CI system parses.</td>
    </tr>
    <tr>
        <td><code>koverBinaryReport</code></td>
        <td><code>org.jetbrains.kotlinx.kover</code></td>
        <td>Intermediate coverage data for the command line tooling.</td>
    </tr>
    <tr>
        <td><code>koverVerify</code></td>
        <td><code>org.jetbrains.kotlinx.kover</code></td>
        <td>
            Fails the build below the configured bounds. Runs as part of <code>check</code>.
            See <a href="Coverage-Verification.md">Verification</a>.
        </td>
    </tr>
</table>

## Task groups

Tasks are grouped so that `./gradlew tasks` stays readable.

| Group | Contains |
|---|---|
| `kreate jni` | The JNI pipeline |
| `kreate c-interop` | The C-interop pipeline |
| `kreate trivy` | The security scans |
| `kreate build-constants` | Constant generation |
| `kreate local` | The local development workflow |
| `kreate native toolchain` | The verified Kotlin/Native toolchain |
| `verification` | The test suites, beside Gradle's own `test` and `check` |

## Caching and up-to-date behaviour

<deflist type="wide">
    <def title="Cacheable">
        <code>kreateJniHeaders</code> and <code>kreateJniLoader</code> produce output that
        depends only on their declared inputs, so they are safe to share through the build cache.
    </def>
    <def title="Up-to-date checked, not cached">
        The native build tasks. Their output is tied to the local toolchain and to absolute
        paths, which makes it correct to reuse in place but wrong to relocate. They will skip
        when nothing changed, and re-run when a source, header, or the configuration does.
    </def>
    <def title="Never up to date">
        The Trivy scans. A dependency that was clean yesterday can have a CVE today, so a result
        cached against unchanged inputs would be actively misleading.
    </def>
</deflist>

<include from="lib.topic" element-id="config-cache-note"></include>

<seealso>
    <category ref="reference">
        <a href="Compatibility.md">Compatibility</a>
        <a href="CI-Integration.md">CI integration</a>
    </category>
    <category ref="native">
        <a href="JNI-Build-Pipeline.md">JNI build pipeline</a>
        <a href="C-Interoperation-Gradle-Task.md">C-interop tasks</a>
    </category>
</seealso>
