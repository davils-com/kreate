# Kotlin/Native Targets Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Kreate declares `linuxX64`, `macosArm64` and `mingwX64`, and every Kotlin/Native build gets a toolchain that
Gradle resolved and verified, locks that cover native compilations and klib dumps that hold on every host.

**Architecture:** `NativeTarget` and `targets.native` extend the target DSL. A new feature package
`com.davils.kreate.toolchain` reads `konan.properties` from the verified compiler distribution, resolves the toolchain
archives through per-host configurations against a settings repository, extracts them with the bounded readers of
`archive` into a Kreate-owned Kotlin/Native data directory before `downloadKotlinNativeDistribution`, and fails the
build when the compiler fetched anything itself.

**Tech Stack:** Kotlin 2.4.21, Gradle 9.9.3, Kotlin Gradle plugin 2.4.21, Kotest `FunSpec`, MockK, TestKit.

**Spec:** `docs/superpowers/specs/2026-12-08-native-targets-design.md`

## Global Constraints

- Branch `feature/native-targets` from `origin/main` (Kreate has no remote `develop`). Signed commits; never push
  without the user's go-ahead. Conventional commits with the module as scope: `feat(plugin): ...`,
  `feat(settings): ...`, `docs: ...`. No co-author trailers.
- Code rules of `AGENTS.md`: no comments, no `else`, at most two calls per expression, one top-level type per file,
  KDoc with `@param`, `@return`, `@throws`, `@since 5.8.0` on new public API only, no `!!`, configuration-time values
  through `providers`.
- Shared internals and domain packages stay free of Gradle types; add each new domain package to
  `GradleFreeGuardTest`.
- Verify with `./gradlew verify`, with `KREATE_REQUIRE_CMAKE=true KREATE_REQUIRE_TRIVY=true` when the tools are
  installed. Nothing is done until it is green.
- Facts verified on Kotlin 2.4.21 (spikes of 2026-12-08), to be relied on:
  - The compiler downloads its toolchain in the task `downloadKotlinNativeDistribution`.
  - The Gradle property that moves the data directory is `konan.data.dir`. An extra property set by
    `gradle.beforeProject` is honoured, so a plugin can set it on the project before the Kotlin plugin reads it.
  - An archive named in `<data dir>/dependencies/.extracted` (one name per line) with its directory present is not
    downloaded again.
  - The archive type is `zip` when `os.name` starts with `Windows`, otherwise `tar.gz`.
  - `konan.properties` lives at `konan/konan.properties` inside the distribution. Its `dependenciesUrl` is
    `https://download.jetbrains.com/kotlin/native`. `<archive>.default = remote:public:<path>` places an archive below
    `<path>`; `remote:internal` marks Xcode content that is never downloaded.
  - The distribution coordinates are `org.jetbrains.kotlin:kotlin-native-prebuilt:<kotlin version>`, with classifier
    and extension `macos-aarch64` / `tar.gz`, `linux-x86_64` / `tar.gz` and `windows-x86_64` / `zip`.
  - The toolchain tarballs use GNU long names (`L`, `K`), PAX headers (`x`), hard links (`1`) and relative symbolic
    links with `..` that stay inside their archive. LLVM essentials for macOS extract to 496 MB with one 173 MB file;
    the Linux gcc sysroot holds 4,073 entries.
  - An Ivy repository with the patterns `[revision]/[artifact].[ext]` and `[artifact].[ext]` resolves both kinds of
    location when the revision is the remote directory, empty for the root.
  - KGP's ABI validation has `keepLocallyUnsupportedTargets` on the top level of `abiValidation`.
- Names fixed by this plan: group `kotlin-native-toolchain`; settings helper
  `kreateSettings.nativeToolchainRepository(this)` with repository name `KotlinNativeToolchain`; tasks
  `kreateNativeToolchainInstall` and `kreateNativeToolchainGuard`; configurations
  `kreateNativeToolchainMacosArm64`, `kreateNativeToolchainLinuxX64`, `kreateNativeToolchainMingwX64` and
  `kreateNativeDistribution<Host>` for the same hosts; default data directory `<Gradle user home>/kreate/konan`;
  marker file `<data dir>/dependencies/.kreate-installed`.

## Review Focus

- A project with native targets declared only in `kotlin { }` (or by `currentOs()`) gets the verified toolchain too.
  Test in Task 9.
- A project that has a native target but no toolchain repository still configures and runs `tasks`; it fails only
  when the toolchain is resolved, with a message naming `kreateSettings.nativeToolchainRepository(this)`. Test in
  Task 9.
- A data directory that already holds an archive Kreate did not install, or one whose content no longer matches its
  marker, is never used as is. Test in Task 8.
- An archive whose link resolves outside the archive's own root is refused, while `../lib/x` inside it is accepted.
  Test in Task 4.
- The configuration cache stays usable for builds with native targets. Test in Task 9.

---

### Task 1: Native targets in the target DSL

**Files:**
- Create: `kreate-plugin/src/main/kotlin/com/davils/kreate/platform/NativeTarget.kt`
- Modify: `kreate-plugin/src/main/kotlin/com/davils/kreate/platform/MultiplatformTargetsExtension.kt`
- Modify: `kreate-plugin/src/main/kotlin/com/davils/kreate/platform/wiring/MultiplatformTargets.kt`
- Test: `kreate-plugin/src/functionalTest/kotlin/com/davils/kreate/functional/MultiplatformTargetsFunctionalTest.kt`

**Interfaces:**
- Produces: `public enum class NativeTarget { LINUX_X64, MACOS_ARM64, MINGW_X64 }` and
  `MultiplatformTargetsExtension.native: SetProperty<NativeTarget>`, convention empty.

- [ ] **Step 1: Write the failing functional tests** in the context "targets declared by Kreate":
  `test("declares the native targets the kreate block asks for")` writes
  `targets { native = setOf(NativeTarget.LINUX_X64, NativeTarget.MACOS_ARM64, NativeTarget.MINGW_X64) }` and asserts
  that `tasks --all` lists `compileKotlinLinuxX64`, `compileKotlinMacosArm64` and `compileKotlinMingwX64`;
  `test("fails a Kotlin JVM project that asks for native targets")` asserts `buildAndFail` and the existing message
  "asks Kreate for multiplatform targets". Neither compiles native code, so neither needs the toolchain.
- [ ] **Step 2: Run them and watch them fail.**
  Run: `./gradlew :kreate-plugin:functionalTest --tests '*MultiplatformTargetsFunctionalTest'`
  Expected: compilation of the build script fails on the unknown `native`.
- [ ] **Step 3: Add `NativeTarget` with KDoc, `native` with KDoc, and in `declareTargets` call `linuxX64()`,
  `macosArm64()` and `mingwX64()` for the members; count `native` in `rejectTargets`.**
- [ ] **Step 4: Run the tests and `:kreate-plugin:apiDump`.** Expected: PASS; the dump gains `NativeTarget` and
  `getNative`.
- [ ] **Step 5: Commit** `feat(plugin): declare the native targets linuxX64, macosArm64 and mingwX64`.

### Task 2: Locks for native compilations

**Files:**
- Modify: `kreate-plugin/src/main/kotlin/com/davils/kreate/locking/wiring/DependencyLockingWiring.kt`
- Test: create `kreate-plugin/src/test/kotlin/com/davils/kreate/locking/wiring/LockedClasspathsTest.kt`

**Interfaces:**
- Produces: `internal fun Project.multiplatformClasspaths(): Set<String>` returns, for every target except
  `metadata`, the `compileDependencyConfigurationName` and, when present, the `runtimeDependencyConfigurationName` of
  every compilation. The test suite names follow the same rule for the suite's compilation.

- [ ] **Step 1: Write the failing unit test** with `ProjectBuilder`, the multiplatform plugin, `jvm()` and
  `linuxX64()`, evaluated: `test("locks the compile klibraries of a native target")` asserts the result contains
  `linuxX64CompileKlibraries` and `jvmCompileClasspath` and `jvmRuntimeClasspath`, and no name of a configuration
  that does not exist (`project.configurations.names` contains every entry).
- [ ] **Step 2: Run and watch it fail.** Run: `./gradlew :kreate-plugin:test --tests '*LockedClasspathsTest'`.
  Expected: `linuxX64CompileKlibraries` missing, `linuxX64CompileClasspath` present though it does not exist.
- [ ] **Step 3: Build the names from the compilations** (make the function `internal` for the test).
- [ ] **Step 4: Run the test and `DependencyLockingFunctionalTest`.** Expected: PASS.
- [ ] **Step 5: Commit** `fix(plugin): lock the dependencies of native compilations`.

### Task 3: klib dumps on every host

**Files:**
- Modify: `kreate-plugin/src/main/kotlin/com/davils/kreate/api/wiring/KotlinAbiValidation.kt`
- Test: `kreate-plugin/src/functionalTest/kotlin/com/davils/kreate/functional/KlibApiValidationFunctionalTest.kt`

- [ ] **Step 1: Write the failing functional test** `test("keeps the dumps of targets the host cannot build")`: a
  build with `klib = true`, `jvm` and `wasmJs`, that runs `help` and prints
  `kotlin.abiValidation.keepLocallyUnsupportedTargets.get()` from a task in `extra`; assert `true`.
- [ ] **Step 2: Run and watch it fail** (or pass, if KGP's default is already `true`; then keep the explicit setting
  and the test as a guard against a changed default, and record that in the ledger).
- [ ] **Step 3: Set `keepLocallyUnsupportedTargets` to `true` in `configureFrom`.**
- [ ] **Step 4: Run** `./gradlew :kreate-plugin:functionalTest --tests '*KlibApiValidationFunctionalTest'`.
  Expected: PASS.
- [ ] **Step 5: Commit** `feat(plugin): keep the klib dumps of targets the host cannot build`.

### Task 4: Extracting TAR archives to a directory

**Files:**
- Modify: `kreate-plugin/src/main/kotlin/com/davils/kreate/archive/TarArchiveReader.kt`, `TarHeader.kt`
- Create: `kreate-plugin/src/main/kotlin/com/davils/kreate/archive/ArchiveExtractor.kt`,
  `ArchiveExtraction.kt` (result type)
- Test: `kreate-plugin/src/test/kotlin/com/davils/kreate/archive/ArchiveExtractorTest.kt`, extend
  `ArchiveFixtures.kt`

**Interfaces:**
- Produces: `internal class ArchiveExtractor(private val limits: ArchiveLimits)` with
  `fun extractTarGz(archive: Path, target: Path): ArchiveExtraction` and (Task 5)
  `fun extractZip(archive: Path, target: Path): ArchiveExtraction`;
  `internal class ArchiveExtraction(val entries: Int, val bytes: Long)`. Files stream to disk; nothing holds an entry
  in memory. Throws `ArchiveException.LimitExceeded` or `ArchiveException.Malformed`.
- `TarArchiveReader` gains GNU long names (`L`, `K`) and PAX `path` and `linkpath` (`x`); `g` stays refused.

- [ ] **Step 1: Write the failing tests:**
  - "extracts files, directories and the executable bit"
  - "reads a GNU long name and a GNU long link name"
  - "reads the path and the link path of a PAX header"
  - "creates a relative symbolic link that stays inside the archive" (`a/b/link -> ../c/file`)
  - "refuses a symbolic link that resolves outside the target" (`a/link -> ../../x`) with
    `ArchiveException.Malformed`, and nothing is written outside the target
  - "creates a hard link to an entry extracted before it"
  - "refuses a hard link to a path outside the target"
  - "stops at the extracted byte limit" and "stops at the entry limit"
  - "streams an entry larger than the in-memory reader allows" with a limit of 64 KiB per read buffer and an entry of
    1 MiB, checking the file's SHA-256
- [ ] **Step 2: Run and watch them fail.** Run: `./gradlew :kreate-plugin:test --tests '*ArchiveExtractorTest'`.
- [ ] **Step 3: Implement.** Judge a link by its resolved, normalised path against the normalised target root, not by
  its segments; keep `ArchivePathInspector` as it is for every other caller. Write to a temporary sibling directory and
  move it into place only after the whole archive succeeded.
- [ ] **Step 4: Run the archive tests.** Expected: PASS, the existing `TarArchiveReaderTest` included.
- [ ] **Step 5: Commit** `feat(plugin): extract TAR archives with long names and links to a directory`.

### Task 5: Extracting ZIP archives to a directory

**Files:**
- Modify: `kreate-plugin/src/main/kotlin/com/davils/kreate/archive/ArchiveExtractor.kt`
- Test: `ArchiveExtractorTest.kt`

- [ ] **Step 1: Write the failing tests** "extracts a ZIP archive", "refuses a ZIP entry that leaves the target",
  "stops a ZIP archive at the byte limit", "refuses a ZIP whose entry size lies" (declared size smaller than the
  content).
- [ ] **Step 2: Run and watch them fail.**
- [ ] **Step 3: Implement `extractZip`** reading from the file through `java.util.zip.ZipFile`, counting bytes as they
  are written, with `ArchivePathInspector` on every name.
- [ ] **Step 4: Run the archive tests.** Expected: PASS.
- [ ] **Step 5: Commit** `feat(plugin): extract ZIP archives to a directory`.

### Task 6: The toolchain of a host from `konan.properties`

**Files:**
- Create in `kreate-plugin/src/main/kotlin/com/davils/kreate/toolchain/konan/`: `KonanHost.kt`,
  `KonanProperties.kt`, `ToolchainArchive.kt`
- Test: `kreate-plugin/src/test/kotlin/com/davils/kreate/toolchain/konan/KonanPropertiesTest.kt`, fixture
  `kreate-plugin/src/test/resources/toolchain/konan-2.4.21.properties` (the real file of the 2.4.21 distribution,
  unchanged, with its Apache 2.0 header)
- Modify: `GradleFreeGuardTest` (add `toolchain.konan`)

**Interfaces:**
- Produces:
  - `internal enum class KonanHost(val konanName: String, val distributionClassifier: String, val archiveExtension: String)`
    with `MACOS_ARM64("macos_arm64", "macos-aarch64", "tar.gz")`, `LINUX_X64("linux_x64", "linux-x86_64", "tar.gz")`,
    `MINGW_X64("mingw_x64", "windows-x86_64", "zip")`, a `configurationSuffix` (`MacosArm64`, `LinuxX64`, `MingwX64`)
    and `companion fun of(host: HostPlatform): KonanHost?`.
  - `internal class ToolchainArchive(val name: String, val directory: String)`, `directory` empty for the root, with
    `equals` and `hashCode`.
  - `internal class KonanProperties(private val properties: Properties)` with
    `companion fun read(stream: InputStream): KonanProperties` and
    `fun toolchainOf(host: KonanHost, targets: Set<NativeTargetName>): List<ToolchainArchive>`, where
    `NativeTargetName` is the konan name of a target as a `String` value class in the same package. It collects
    `llvmHome.<host>`, `libffiDir.<host>`, `dependencies.<host>` and `dependencies.<host>-<target>`, resolves `$name`
    references recursively (refusing a cycle), keeps the first path segment of a value such as
    `$gccToolchain.linux_x64/x86_64-unknown-linux-gnu`, drops `remote:internal` archives and sorts by name.

- [ ] **Step 1: Write the failing tests** against the fixture:
  - "lists the toolchain of macOS for the three targets" expects exactly
    `llvm-21-aarch64-macos-essentials-97` in `resources/llvm/21-aarch64-macos`, `libffi-3.3-1-macos-arm64`,
    `lldb-4-macos`, `x86_64-unknown-linux-gnu-gcc-8.3.0-glibc-2.19-kernel-4.9-2` and `msys2-mingw-w64-x86_64-2`, the
    last four at the root. These are the five archives the compiler fetched in the spike.
  - "lists the toolchain of Linux" and "lists the toolchain of Windows", each containing its `llvm-21-x86_64-...`
    archive in its `resources/llvm/...` directory.
  - "never lists Xcode content"
  - "refuses a reference that names itself"
- [ ] **Step 2: Run and watch them fail.** Run: `./gradlew :kreate-plugin:test --tests '*KonanPropertiesTest'`.
- [ ] **Step 3: Implement.** If the Linux or Windows expectation differs from the file, the file wins: record the
  actual lists in the tests and a ledger ruling.
- [ ] **Step 4: Run.** Expected: PASS, `GradleFreeGuardTest` included.
- [ ] **Step 5: Commit** `feat(plugin): read the Kotlin/Native toolchain of a host from konan.properties`.

### Task 7: The toolchain repository in the settings

**Files:**
- Modify: `kreate-settings/src/main/kotlin/com/davils/kreate/settings/KreateSettingsExtension.kt`
- Create: `kreate-settings/src/main/kotlin/com/davils/kreate/settings/wiring/NativeToolchainRepository.kt`
  (a Serializable `Action<IvyArtifactRepository>`)
- Test: `kreate-settings/src/test/kotlin/com/davils/kreate/settings/KreateSettingsExtensionTest.kt`

**Interfaces:**
- Produces: `public fun nativeToolchainRepository(repositories: RepositoryHandler): IvyArtifactRepository`, which
  declares, inside `exclusiveContent` for group `kotlin-native-toolchain`, an Ivy repository named
  `KotlinNativeToolchain` on `https://download.jetbrains.com/kotlin/native` with the patterns
  `[revision]/[artifact].[ext]` and `[artifact].[ext]` and `metadataSources { artifact() }`. It needs no state of
  the settings plugin. KDoc, `@since 5.8.0`.

- [ ] **Step 1: Write the failing tests** "declares the toolchain repository of Kotlin/Native" (name, URL, patterns)
  and "keeps every other group out of the toolchain repository".
- [ ] **Step 2: Run and watch them fail.** Run: `./gradlew -p kreate-settings test`.
- [ ] **Step 3: Implement**, then `:kreate-settings:apiDump`.
- [ ] **Step 4: Run.** Expected: PASS.
- [ ] **Step 5: Commit** `feat(settings): declare the toolchain repository of Kotlin/Native`.

### Task 8: Resolving and installing the toolchain

**Files:**
- Create in `kreate-plugin/src/main/kotlin/com/davils/kreate/toolchain/`: `ToolchainTaskNames.kt` (public),
  `wiring/NativeToolchainFeature.kt`, `wiring/ToolchainConfigurations.kt`, `wiring/KonanDataDirectory.kt`,
  `task/NativeToolchainInstall.kt`, `install/ToolchainInstaller.kt`, `install/InstalledToolchain.kt`
- Modify: `feature/KreateFeatures.kt`, `test/.../feature/KreateFeaturesTest.kt`, `KreatePlugin.kt`,
  `locking/wiring/DependencyLockingWiring.kt`
- Test: `test/.../toolchain/install/ToolchainInstallerTest.kt`, `test/.../toolchain/wiring/NativeToolchainFeatureTest.kt`

**Interfaces:**
- Consumes: `KonanHost`, `KonanProperties`, `ToolchainArchive` (Task 6); `ArchiveExtractor` (Tasks 4, 5); the settings
  repository (Task 7).
- Produces:
  - `public object ToolchainTaskNames { public const val INSTALL: String = "kreateNativeToolchainInstall"; public const val GUARD: String = "kreateNativeToolchainGuard" }`
  - `internal fun Project.nativeToolchainConfigurations(): Set<String>`: the six configuration names when the project
    has a Kotlin/Native target, empty otherwise. `multiplatformClasspaths` adds them to the locked set, so
    `kreateResolveAndLockAll --write-locks --write-verification-metadata sha256` records every host.
  - `internal class ToolchainInstaller(private val dependencies: Path, private val extractor: ArchiveExtractor)` with
    `fun install(archives: List<ResolvedArchive>)`, `ResolvedArchive(name, file, sha256)`; it writes
    `.extracted` and `.kreate-installed` (one `name sha256` line per archive, sorted).

- [ ] **Step 1: Write the failing unit tests for `ToolchainInstaller`:**
  - "extracts every archive and lists it in .extracted"
  - "leaves a directory whose marker matches the archives alone" (modification time unchanged)
  - "extracts an archive again whose marker names another checksum"
  - "removes an archive directory that .extracted lists but Kreate did not install"
  - "keeps the previous installation when an archive fails to extract"
- [ ] **Step 2: Run and watch them fail.**
- [ ] **Step 3: Implement the installer.**
- [ ] **Step 4: Write the failing feature tests** with `ProjectBuilder`: "creates the toolchain and distribution
  configurations of every host for a project with a native target", "creates nothing for a project without native
  targets", "sets konan.data.dir to the Kreate directory unless the project sets it",
  "orders the install before downloadKotlinNativeDistribution", "adds the toolchain configurations to the locks",
  "keeps the toolchain configurations out of the production configurations of the assurance sources".
  Add the feature to `KreateFeatures` right after `TargetsFeature`, phase `TARGETS`, and to the pinned order.
- [ ] **Step 5: Implement the wiring.**
  - The distribution configuration of a host depends on
    `org.jetbrains.kotlin:kotlin-native-prebuilt:<KGP version>:<classifier>@<extension>`.
  - The toolchain configuration of a host adds its dependencies lazily (`dependencies.addAllLater`) from
    `KonanProperties.read` over `konan/konan.properties` of the current host's resolved distribution. The file is
    found by streaming the archive until that entry, within the limits of Task 4.
  - Dependencies are written as `kotlin-native-toolchain:<name>:<directory>@<extension of the host>`.
  - `KreatePlugin.apply` sets the extra property `konan.data.dir` to `<Gradle user home>/kreate/konan` when
    `providers.gradleProperty("konan.data.dir")` has no value. This happens at apply time, not after evaluation.
  - The install task takes the current host's toolchain configuration as input files and the dependencies directory
    as output, and `downloadKotlinNativeDistribution` depends on it.
  - The install task overrides nothing in the compiler. Where the native compile and link tasks accept compiler
    arguments, add `-Xoverride-konan-properties=airplaneMode=true`.
- [ ] **Step 6: Run** `./gradlew :kreate-plugin:test --tests '*toolchain*' --tests '*KreateFeaturesTest'`.
  Expected: PASS.
- [ ] **Step 7: Commit** `feat(plugin): resolve, verify and install the Kotlin/Native toolchain`.

### Task 9: Failing closed, end to end

**Files:**
- Create: `toolchain/task/NativeToolchainGuard.kt`, `toolchain/install/ToolchainAudit.kt`
- Modify: `toolchain/wiring/NativeToolchainFeature.kt`
- Test: `test/.../toolchain/install/ToolchainAuditTest.kt`,
  `functionalTest/.../NativeToolchainFunctionalTest.kt`, `functionalTest/.../ToolConditions.kt`

**Interfaces:**
- Produces: `internal object ToolchainAudit { fun foreignEntries(dependencies: Path): List<String> }`: every name in
  `.extracted` that `.kreate-installed` does not list, and every file in `dependencies/cache`. The guard task runs
  after `downloadKotlinNativeDistribution` and before every native compile, link and cinterop task, and fails with
  "The Kotlin/Native compiler downloaded <names> itself, past dependency verification. Declare
  kreateSettings.nativeToolchainRepository(this) in the settings and run the build again."
- `requiresNativeToolchain` in `ToolConditions.kt`: enabled only when `KREATE_REQUIRE_NATIVE` is set, disabled with
  the reason "the Kotlin/Native toolchain downloads several hundred MB; set KREATE_REQUIRE_NATIVE to run it"
  otherwise, because these tests download the real toolchain.

- [ ] **Step 1: Write the failing unit tests** "finds nothing in an installation of Kreate", "names an archive the
  compiler listed itself", "names a file in the download cache".
- [ ] **Step 2: Run, watch them fail, implement, run.** Expected: PASS.
- [ ] **Step 3: Write the failing functional tests** in `NativeToolchainFunctionalTest`:
  - Without the toolchain: "configures and lists tasks without the toolchain repository" (`tasks` succeeds);
    "fails the install without the toolchain repository and names the helper".
  - Gated by `requiresNativeToolchain`, with the repository and `--configuration-cache`:
    "compiles linuxX64 and mingwX64 with nothing downloaded by the compiler" (asserts the absence of the line
    "Downloading dependency" in the output and an empty `dependencies/cache`);
    "verifies a project whose targets come from kotlin { }";
    "reuses the configuration cache on the second run".
- [ ] **Step 4: Run and watch them fail, wire the guard, run again.**
  Run: `KREATE_REQUIRE_NATIVE=true ./gradlew :kreate-plugin:functionalTest --tests '*NativeToolchainFunctionalTest'`.
  Expected: PASS.
- [ ] **Step 5: Commit** `feat(plugin): fail a native build whose compiler fetched its toolchain itself`.

### Task 10: Documentation, changelog and version

**Files:**
- Modify: `docs/topics/platform/multiplatform/Multiplatform-Targets.md`, the troubleshooting page of Kreate's docs
  (find it under `docs/topics`), `CHANGELOG.md`, `gradle.properties` (`version=5.8.0`), `.github/kotlin-workflow.yml`
  (`KREATE_REQUIRE_NATIVE: "true"`)

- [ ] **Step 1: Document** `native`, the settings helper with a settings snippet, the data directory and how to move
  it with `konan.data.dir`, the guard, the hosts, that Kover measures the JVM only, and that toolchain
  vulnerabilities (LLVM, the gcc and glibc sysroot, msys2, libffi, lldb) are not tracked by the advisories. Add
  troubleshooting entries for the guard message and for a missing toolchain repository.
- [ ] **Step 2: Write the changelog** `## 5.8.0 - <date>` with `### Added` (targets, verified toolchain, settings
  helper), `### Fixed` (locks of native compilations) and a line naming the new requirement for projects with native
  targets.
- [ ] **Step 3: Run** `KREATE_REQUIRE_CMAKE=true KREATE_REQUIRE_TRIVY=true KREATE_REQUIRE_NATIVE=true ./gradlew verify`.
  Expected: green.
- [ ] **Step 4: Commit** `docs: document the native targets and their verified toolchain, for 5.8.0`.
