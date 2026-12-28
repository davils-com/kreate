# Changelog

All notable changes to this project will be documented in this file.

The format is based on [Keep a Changelog](https://keepachangelog.com/en/1.1.0/),
and this project adheres to [Semantic Versioning](https://semver.org/spec/v2.0.0.html).

## 5.12.2 - 2026-12-28

A project with `sharedSourceSets { posix = true }` and a suite that runs on its native targets configures without a
warning about an unused source set.

### Fixed

- **`sharedSourceSets { posix = true }` no longer causes the warning "Unused Kotlin Source Sets".** With a suite that
  sets `nonJvmTargets = true`, Kreate created the source set `posixUnitTest`, which no compilation contained, so the
  Kotlin plugin warned about it in every module on every configuration. Kreate now adds `src/posixUnitTest/kotlin` and
  `src/posixUnitTest/resources` straight to the `test` source set of each Linux and Apple target and creates no source
  set. The tests run where they ran before, with the same dependencies. Detekt analyses them with the tasks of those
  targets, such as `detektLinuxX64TestSourceSet`; `detektPosixUnitTestSourceSet` no longer exists.

## 5.12.1 - 2026-12-23

A local `check` no longer trusts a stale result: the scans of Trivy see changed files and new advisories, a check that
could not finish runs again, and the gate no longer rejects data for an age it does not have.

### Fixed

- **`kreateTrivyMisconfigScan` and `kreateTrivyFilesystemScan` run on every build that asks for them.** Both stayed
  up to date although files below the project directory had changed, so a local `check` kept reporting a
  misconfiguration that was already fixed and, worse, did not find a new one. Builds from a clean checkout, such as
  in CI, were not affected. The tasks are now untracked, because the directory they read also holds the outputs of
  other tasks, which Gradle must not see as their input.
- **`kreateTrivyVulnerabilityScan` finds a new advisory without a new lock file.** It stayed up to date for as long as
  `gradle.lockfile` did not change, so a CVE published after the last run was not reported locally. It now runs again
  after `assurance { reuseVerdictFor }`, 6 hours by default, like the audit against OSV.dev, with or without the gate.
  Trivy decides itself when it refreshes its database, which can add to that time.
- **A check that could not finish is never reused.** With `assurance` enabled, a source that failed left an incomplete
  document and counted as up to date, so the gate stayed `INCOMPLETE` after the cause was gone. The vulnerability,
  license and secret scans of Trivy kept it until a file changed; the audits against OSV.dev, deps.dev, the public
  repository and the standards bodies kept it for up to `reuseVerdictFor`, for example after one build with
  `--offline`. Every source now runs again until it finishes. A finished one is still reused, so the secret scan does
  not make every `check` slower.
- **`kreateAssurance` no longer rejects a check that read no outside data because of its age.** Without
  `confusion { checkPublicRepository = true }`, `kreateDependencyConfusion` depends only on the build and stays up to
  date, but its document still carried the time it was written. Once that was longer ago than `maxAdvisoryAge`, a local
  `check` failed with `confusion: its data is older than PT72H` until the task ran again with `--rerun`. The document
  now names an age only when the public repository was asked. The same holds for `kreateStandardsAudit` in a project
  whose standards are all reviewed by hand. The age limit itself is unchanged.
- **An online check runs again before its data is too old for the gate.** With `reuseVerdictFor` longer than
  `maxAdvisoryAge`, the audit against OSV.dev, the trust assessment, `kreateDependencyOutdated`, the standards audit and
  the lookup in the public repository stayed up to date with data the gate already refused. They now run again after
  `maxAdvisoryAge` at the latest. The standards audit also took answers from its cache that were up to 24 hours old,
  so a `maxAdvisoryAge` of one day could be exceeded while it was up to date. A cached answer now lives at most for
  what `reuseVerdictFor` leaves of `maxAdvisoryAge`.

## 5.12.0 - 2026-12-15

Kreate builds no native tests a machine cannot run, offers a `posix` source set and system interops, never
downgrades in local mode, declares the Java version of published JVM variants, and reads konfig-catalog 2.x in the
configuration schema tasks. Detekt moves to 2.0.0-alpha.8: move the `style` entries listed below to
`standard-library:`.

### Added

- **`tests { compileNativeTestsOfOtherHosts }`** still compiles the test sources of a native target the machine cannot
  run, so a test that does not compile for that target fails on every machine; its test binaries are neither linked
  nor run. Defaults to `false` ([#104](https://github.com/davils-com/kreate/issues/104)).
- **Build constants from providers, and the published version.** `buildConstant { constant(key, provider) }` takes a
  `Provider<String>`, such as `providers.gradleProperty("channel")`, and reads it when the class is generated.
  `buildConstant { includeVersion = true }` adds the constant `VERSION` with the version Kreate publishes, including a
  `-SNAPSHOT` or `-local-SNAPSHOT` suffix ([#110](https://github.com/davils-com/kreate/issues/110)).
- **A source set for POSIX.** `sharedSourceSets { posix = true }` adds `posixMain` and `posixTest` between `nativeMain`
  and `linuxMain` and `appleMain`, so code that needs `poll`, `waitpid`, `kill`, `pipe` or `dlsym` is written once for
  Linux and macOS and `mingwX64` never sees it. Every test suite gets its own source set, such as `posixUnitTest`, which
  a suite with `nonJvmTargets = true` runs on every Linux and Apple target. The configuration fails when the project
  declares no Linux or Apple target. An integer type whose width differs between Linux and macOS, such as `mode_t` or
  `nfds_t`, has no common form in `posixMain` and stays in the source set of each target
  ([#106](https://github.com/davils-com/kreate/issues/106)).
- **System interops.** `systemInterops { register("spawn") { headers.add("spawn.h") } }` binds C functions of the
  operating system that the platform libraries of Kotlin/Native leave out, such as `posix_spawn` on macOS, from the
  system headers, with no library to link and no native toolchain step of its own. What a platform library binds
  already, such as `posix_spawn` of `platform.linux` on Linux, is left out of the bindings. `kreateSystemInteropSpawn`
  writes the definition to `build/kreate/system-interop/spawn.def`, and Kreate registers the cinterop `spawn` on the
  main compilation of every Linux and Apple target, or of the `targets` given, in the package `<group>.interop.spawn`
  unless `packageName` names another. An interop bound for several targets needs
  `kotlin.mpp.enableCInteropCommonization=true`, and the configuration fails with that line otherwise
  ([#106](https://github.com/davils-com/kreate/issues/106)).

### Changed

- **`tests { skipNativeTestsOfOtherHosts }` no longer builds the native tests a machine cannot run.** Besides the link
  and the test task, Kreate now disables the compilation of each test compilation of those targets, such as
  `compileTestKotlinMingwX64`, its KSP task, such as `kspTestKotlinMingwX64`, and its cinterop tasks, because Gradle
  runs the dependencies of a disabled task. Apple targets are covered as well: on Linux and Windows the tests of
  `macosArm64` are skipped like those of `mingwX64` on Linux. The main compilations of every target are still built
  and published ([#104](https://github.com/davils-com/kreate/issues/104)).
- **Kreate is built with Gradle 9.9.4 and on the current releases from Davils:** Kore 3.4.1, Knot 4.0.0, Konnect 2.0.0
  and kxml 1.1.0, with Ktor 3.6.2, Jackson 2.23.1 and Dokka 2.3.1. The plugins are still compiled at Kotlin language
  and API version 2.4, so the minimum Gradle stays 9.9.
- **Detekt 2.0.0-alpha.8.** It analyses with Kotlin 2.5.0, so name-based destructuring no longer fails the analysis.
  It moves `MultilineRawStringIndentation`, `TrimMultilineRawString`, `UseCheckOrError` and other rules about the
  standard library from `style` to the new rule set `standard-library`, and Detekt refuses a configuration that still
  names them under `style`; move their entries to `standard-library:`. The ktlint wrapper behind `formatting` reports
  `WhenEntryBracing` for a `when` whose entries mix braces and single expressions.
- **Releases are built by kotlin-workflow 2.1.1**, pinned by the full SHA of its release commit.
- **Local mode never downgrades a dependency.** A local build whose version is older than the exact version a build
  declares, such as a local `3.0.1-local-SNAPSHOT` where the catalog names `4.0.0`, is no longer substituted: the
  build resolves the release and warns once per build, naming the library, the local version and the declared one.
  Version ranges and dynamic versions are substituted as before. `kreateLocalStatus` marks such a local build as
  older than what the build declares, and a substituted local build that lacks the variant a configuration asks for,
  such as a missing `mingwX64` klib, now fails with that cause instead of the advice about the local repository
  ([#107](https://github.com/davils-com/kreate/issues/107)).

### Deprecated

- **`buildConstant { constant(key, Any) }`** turns its value into text at once, before Kreate has set the version, so
  `constant("version", project.version)` produced a constant without the suffix, and inside the `kreate` block, where
  `project` is Kreate's extension, a constant such as `extension 'kreate' property 'project.version'`. It now refuses a
  `Provider` and a Gradle extension with a message that names `constant(key, provider)` and `includeVersion`; use
  `constant(key, value.toString())` for everything else ([#110](https://github.com/davils-com/kreate/issues/110)).

### Fixed

- **`kreateApiDump` writes interfaces and annotations the way the binary-compatibility-validator does:**
  `public abstract interface class` and `public abstract interface annotation class`, instead of
  `public abstract interface`. A project whose `.api` file came from the binary-compatibility-validator no longer
  fails `kreateApiCheck` on every public interface; a dump written by an earlier Kreate changes once.
- **The documentation says what Kreate does.** The README no longer claims that applying the plugin changes nothing:
  it sets the version, the description, the JVM toolchain and explicit API mode, and registers `kreateDoctor` and
  the tasks of local mode in the root project. The KDoc of `coverage`, `coverage.aggregate` and `benchmark` says
  that Kreate applies Kover and kotlinx-benchmark, `jni.packaging` describes the `<os>-<arch>` spelling without
  naming artifacts that do not exist, the example of the settings plugin uses `"<version>"`, the configuration
  reference names `project.buildConstants`, and the README of the Detekt rules names `detekt.yaml`
  ([#112](https://github.com/davils-com/kreate/issues/112)).
- **The configuration schema tasks read konfig-catalog 2.x.** They reflected over the facades of a configuration
  library that was never released, so no project could use them. A declaration now names a `ConfigCatalog` of
  `com.davils:konfig-catalog` 2.x, such as `catalog("inventory") { entry(server) }`, and its export lives in a
  directory of its own below `config-schema`: `versions.lock`, `index.json` and the files of every version.
  `kreateConfigSchemaDump` plans the export against the one on disk and writes it only when the catalog accepts it;
  `kreateConfigSchemaCheck` fails on a refused change, naming the id, both versions and the reason, on a problem of
  `versions.lock` with its line, and on a file that is not recorded as the catalog exports it.
  `kreateConfigValidate` takes a map from the path of each configuration file to its `DocumentParsing` or
  `Resolution` of konfig-core 2.x. Another major version of konfig-catalog fails with that cause. Kreate still reads
  it by reflection, so it keeps no dependency on konfig, which builds with Kreate
  ([#109](https://github.com/davils-com/kreate/issues/109)).
- With `dependencyLocking { lockAllConfigurations = true }` and `kotlin.mpp.enableCInteropCommonization=true`, the
  commonized cinterop configuration of a shared native source set, such as `nativeMainCInterop`, is no longer locked
  and `kreateResolveAndLockAll` no longer resolves it. The Kotlin plugin resolves it leniently, because no published
  library has a commonized cinterop variant, so strict locking failed `compileNativeMainKotlinMetadata` with `is locked
  but does not have lock state` and `kreateResolveAndLockAll --write-locks` failed with `No matching variant`. Kreate
  recognises it by its usage `kotlin-commonized-cinterop`; the cinterop configurations of single targets stay locked
  ([#115](https://github.com/davils-com/kreate/issues/115)).
- **The published JVM variants of a Kotlin Multiplatform library declare `org.gradle.jvm.version`.** Kreate sets it to
  `platform.javaVersion` on `jvmApiElements` and `jvmRuntimeElements` and their `-published` copies, so Gradle refuses
  the library on a consumer whose toolchain is too old at resolution time, instead of the consumer failing at run time
  with `UnsupportedClassVersionError` ([#111](https://github.com/davils-com/kreate/issues/111)).

## 5.11.0 - 2026-12-15

`check` of a Kotlin Multiplatform project no longer links native test binaries that the machine cannot run.

### Added

- **`tests { skipNativeTestsOfOtherHosts }` skips the native tests of a target the machine cannot run.** The Kotlin
  plugin skips the test run of a `mingw` target on Linux and macOS, and of a `linux` target on Windows and macOS, but
  links its test binary first, so `check` failed with an error such as `unable to find library -lcrypto` when that
  binary links a library that exists only on the other platform. Kreate now disables the link task and the test task of
  those test binaries, such as `linkDebugTestMingwX64` and `mingwX64Test` on Linux; the test sources are still compiled,
  and the binaries of the main compilation are linked as before. Apple targets are left to the Kotlin plugin. The
  property defaults to `true`; set it to `false` to link every test binary on every machine.

## 5.10.1 - 2026-12-12

### Fixed

- `kreateJniInitialize`, `kreateCInteropInitialize` and the Rust initializer no longer declare the whole native project
  folder as their output. A task that reads that folder, such as `kreateLicenseHeaderCheck` or
  `kreateStandardsInventory` of the root project, no longer fails the build with an implicit dependency when it runs in
  the same build as a JNI module of a Kotlin Multiplatform project. The initializers are untracked and still write only
  the files that are missing ([#108](https://github.com/davils-com/kreate/issues/108)).

## 5.10.0 - 2026-12-10

A Kotlin Multiplatform project can now share code between its JVM target and its Kotlin/Native targets, apart from
JavaScript and Wasm.

### Added

- **`sharedSourceSets { jvmAndNative = true }` adds a source set shared by the JVM and every native target.** Under
  `kreate { platform { multiplatform { } } }`, the new block extends the default hierarchy of the Kotlin plugin with a
  `jvmAndNative` group: `jvmAndNativeMain` sits between `commonMain` and `jvmMain` and between `commonMain` and
  `nativeMain`, and `jvmAndNativeTest` likewise. `nativeMain`, `linuxMain`, `macosMain`, `mingwMain` and the other
  source sets of the default hierarchy stay as they are, and JavaScript and Wasm never see the shared code, so APIs
  that need a file system, blocking calls or the host platform are written once for the JVM and native. Every test
  suite gets a shared source set as well, such as `jvmAndNativeUnitTest` beside `commonUnitTest`: the JVM target runs
  its specs, and a suite with `nonJvmTargets = true` also runs them on every native target, with Kotest and KSP as for
  `commonUnitTest`. The klib dump records its declarations for the native targets only, dependency locking records its
  configurations, Detekt analyses it in `detektJvmAndNativeMainSourceSet`, and Kover covers it through the JVM tests.
  It takes effect only when the project declares a `jvm` target and at least one native target. A project with strict
  locks of every configuration writes its locks again after turning it on.

## 5.9.2 - 2026-12-10

Kreate applies KSP 2.3.15.

### Changed

- **KSP 2.3.15.** The KSP Gradle plugin that Kreate applies for Kotest and other processors moves from 2.3.14 to
  2.3.15.

## 5.9.1 - 2026-12-09

The rules of `kreate-detekt-rules` now link to the README of the rule set, as the documentation site is no longer
published.

### Changed

- **The rules of `kreate-detekt-rules` link to the README of the rule set.** The documentation site
  is no longer published, so a finding of a Kreate rule now points at
  `kreate-detekt-rules/README.md` on GitHub instead of `davils-com.github.io/kreate`.
- **A download is written to disk on the IO dispatcher.** The transport no longer blocks the coroutine
  that reads the response while it writes a file, such as a Trivy archive or a standard.

### Removed

- **The Writerside documentation.** `docs/` is gone; `README.md` and `kreate-detekt-rules/README.md`
  describe Kreate and its rule set, the KDoc its public API.

## 5.9.0 - 2026-12-09

A suite that shares its tests with the JavaScript and Wasm targets can now hand arguments to Node.js, such as a larger
heap for tests that hold large inputs on a CI runner with little memory.

### Added

- **`nodeJsArgs` hands arguments to the Node.js process of the JavaScript and Wasm tests.** The new suite property
  reaches every `KotlinJsTest` task of the project, such as `jsNodeTest` and `wasmJsNodeTest`, while the suite sets
  `nonJvmTargets`. Node.js sizes its heap after the memory of the host, so tests that pass on a workstation could run
  out of heap on a smaller runner, and neither `jvmArgs` nor `environment` reached Node.js. A suite now sets
  `nodeJsArgs = listOf("--max-old-space-size=4096")` instead.

## 5.8.3 - 2026-12-09

The native support of 5.8.0 still wrote locks that held only on the host that wrote them: the Kotest processor was
declared for the tests of the native target of that host alone. Every repository with a Kotlin/Native target should
move to 5.8.3 and write its locks again.

### Fixed

- **The locks of a native project hold on every host.** The Kotest Gradle plugin declares its symbol processor only
  for the native target whose tests run on the current host, so `kspLinuxX64Test` named Kotest on Linux,
  `kspMacosArm64Test` on macOS and `kspMingwX64Test` on Windows, and locks written on one host failed on the others.
  Kreate now declares the processor for the tests of every native target, so every host resolves the same processor
  class paths.

## 5.8.2 - 2026-12-08

The verified Kotlin/Native toolchain of 5.8.0 locked the wrong LLVM for every host but the one that wrote the locks, so
a build on macOS or Windows failed against locks written on Linux. Every repository with a Kotlin/Native target should
move to 5.8.2 and write its locks and verification metadata again.

### Fixed

- **Every host gets the LLVM its compiler uses.** Each distribution of Kotlin/Native points the LLVM of its own host
  at the build for users, `llvm-…-essentials-…`, and the LLVM of every other host at the build for developers,
  `llvm-…-dev-…`. Kreate read the distribution of the host it ran on for all three hosts, so locks and checksums
  written on Linux named the developer builds for macOS and Windows, which those hosts never resolve. Kreate now takes
  the build for users for every host, as the distribution of that host does, so locks written on one host hold on
  the others.

## 5.8.1 - 2026-12-08

Two gaps of the native support of 5.8.0 showed up when Kore moved to the native targets: the tests of a native target
ran nothing and still passed, and a version floor did not reach the Swift export tool of an Apple target. Every
repository with a Kotlin/Native target should move to 5.8.1.

### Fixed

- **The Kotest specs of a native target run.** Kreate applied KSP together with its other features after the project
  was evaluated, but the Kotlin plugin hands a native compilation to its compiler plugins earlier, so KSP never saw
  the test compilation of a native target. The symbol processor of Kotest did not run, the test binary held no specs,
  and its run reported a single skipped test. Kreate now applies KSP as soon as a project declares a Kotlin/Native
  target, and the processor that the Kotest plugin adds late reaches the processor classpath of the test
  compilation, so `kspTestKotlin<Target>` writes the entry point and every spec of the shared source set runs.
  A project with a native target therefore gets KSP even when Kotest is off; without a processor, KSP does nothing.
- **A native run without tests fails.** A Kotlin/Native test binary without registered tests reports one skipped
  test, which `failOnNoDiscoveredTests` did not count as an empty run. With `failOnNoDiscoveredTests = true`, a native
  test task now fails when it ran no test although its target has test sources, and names the likely causes.
- **Version floors reach the Swift export tool.** The Kotlin plugin resolves `swiftExportClasspath` for an Apple target
  such as `macosArm64`, and Kreate left it out of the tool classpaths, so a floor in `toolClasspaths` could not lift a
  vulnerable dependency of it, such as `io.opentelemetry:opentelemetry-api`. The configuration is now a tool
  classpath like the compiler classpaths.

## 5.8.0 - 2026-12-08

Kreate moves to Kotlin 2.5.0 and brings the Kotlin Gradle plugin 2.5.0 onto the build classpath of every project that
applies it, so those projects compile with Kotlin 2.5.0. Read the notes under Upgrading before moving a library.

Kreate declares the Kotlin/Native targets `linuxX64`, `macosArm64` and `mingwX64` and closes the gap a native
build had: the compiler no longer downloads its toolchain past dependency verification. **A project with a
Kotlin/Native target now needs the settings plugin `com.davils.kreate.settings` with
`kreateSettings.nativeToolchainRepository(this)` in the repositories of its settings, and its checksums and locks
written once more**; without them its native build fails and names what to add. Native tasks run only on macOS on
ARM64, Linux on x86_64 and Windows on x86_64.

### Upgrading

- **Kotlin 2.5.0 compiles every project that applies Kreate.** The plugin depends on the Kotlin Gradle plugin 2.5.0,
  which replaces 2.4.21 on the build classpath. Progressive mode is meaningful only at the latest language version, so
  a build with `compiler { progressiveMode = true }` sets `languageVersion = KotlinVersion.KOTLIN_2_5`.
- **Keep the API version at 2.4.** Progressive mode needs only the language version; set
  `apiVersion = KotlinVersion.KOTLIN_2_4` beside it. At API version 2.5 the compiler turns the unreachable fallback of
  every exhaustive `when` into a call of `throwNoWhenBranchMatchedException` from the 2.5 standard library, which no
  released coverage engine recognises yet: neither the agent of Kover 0.9.11 (Kotlin/kotlinx-kover#845) nor JaCoCo
  0.8.16, whose fix waits for 0.8.17. Every such `when` then reports a missed branch and missed instructions that no
  test can reach, and branch and instruction bounds fail while line coverage stays the same. At API version 2.4 the
  fallback is compiled and filtered as before. A library that runs on a Gradle classpath, as Kore, Knot and Konnect do
  inside Kreate, needs API version 2.4 anyway, because Gradle 9.9 embeds the Kotlin 2.4.21 standard library.
- **Node.js 24.22.1.** The Kotlin Gradle plugin 2.5.0 downloads Node.js 24.22.1 for `js` and `wasmJs` targets. A build
  with dependency verification records it by running `kotlinWasmNodeJsSetup`, `kotlinWasmYarnSetup`,
  `kotlinNodeJsSetup` and `kotlinYarnSetup` with `--write-verification-metadata`; `kreateResolveAndLockAll` does not
  resolve it.
- **Detekt stays at 2.0.0-alpha.6.** Detekt 2.0.0-alpha.7 still analyses with Kotlin 2.4.10, which treats name-based
  destructuring as experimental and reports one compiler error per destructuring during analysis. Both alphas parse
  every form, but the ktlint wrapper behind `formatting` fails on the square-bracket form, as in `val [a, b] = pair`
  and `{ [name, definition] -> }`; the full form with `val` in parentheses is analysed and formatted.

### Added

- **Native targets from the kreate block.** `platform.multiplatform.targets.native` takes `NativeTarget.LINUX_X64`,
  `NativeTarget.MACOS_ARM64` and `NativeTarget.MINGW_X64` and declares them like the JVM, JavaScript and Wasm
  targets, while the build script is still evaluated.
- **A verified Kotlin/Native toolchain.** For every project with a native target, declared in `kreate { }` or in
  `kotlin { }`, Gradle resolves LLVM, the sysroots, libffi and lldb that `konan.properties` names, verifies them
  against `gradle/verification-metadata.xml` and records them in the locks, for macOS on ARM64, Linux on x86_64 and
  Windows on x86_64 at once. `kreateNativeToolchainInstall` extracts them, with bounded TAR and ZIP reading that
  refuses entries and links outside their directory, into `kreate/konan` in the Gradle user home, which the settings
  plugin hands to the Kotlin plugin, or into the Gradle property `konan.data.dir`, and the compiler runs in
  `airplaneMode`. `kreateNativeToolchainGuard` before the native tasks and `kreateNativeToolchainAudit` after them
  fail the build when the compiler fetched anything itself. Targets that Kreate's C interoperation declares are
  covered too. The toolchain archives are verified and locked, but the assurance gate does not track their
  vulnerabilities.
- **The toolchain repository.** `kreateSettings.nativeToolchainRepository(repositories)` of
  `com.davils.kreate.settings` declares the repository of the toolchain inside `exclusiveContent`.

### Changed

- **Kreate is built with Kotlin 2.5.0 and Gradle 9.9.3.** The plugins are compiled at Kotlin language and API version
  2.4, the level of the Kotlin 2.4.21 that Gradle 9.9 embeds, so the minimum Gradle stays 9.9.
- **Releases are built by kotlin-workflow 1.2.3**, pinned by the full SHA of its release commit.
- **The dependencies from Davils are unchanged:** Kore 2.5.0, Knot 1.2.0, Konnect 1.2.0 and kxml 1.0.1, together with
  kotlinx-serialization 1.13.0 and Ktor 3.6.1, the last releases on the Kotlin 2.4 standard library.
- The version catalog is laid out like Kore's.

### Fixed

- **The dependencies of native compilations are locked.** The locks took the names of the dependency configurations
  from the target name and missed `<target>CompileKlibraries` and the native test compilations; they now take them
  from each compilation.
- **API validation keeps the klib dumps of targets the host cannot build**, so a check on Linux or Windows passes
  against a dump recorded on macOS and the reverse.


## 5.7.2 - 2026-12-07

Two faults of 5.7.1 showed up in real use: a multi-module repository resolved its own modules from its earlier local
build, and `kreateResolveAndLockAll --write-locks` failed in every repository whose root alone enables the assurance
aggregate. Every repository on 5.7.1 should move to 5.7.2.

### Fixed

- **A build never resolves a local build of itself.** The dependency rule of 5.7.1 also matched a dependency on a
  project of the running build and turned it into the module its earlier `kreateLocalPublish` had installed, so from
  the second publish on a multi-module repository compiled, tested and published its modules against stale copies of
  each other, and the gate reported `LOCAL_BUILD` for its own modules. The rule is now a dependency substitution that
  looks at what a dependency asks for: a dependency on a project always stays the project. A recorded library is left
  out as a whole when its record was published from the root directory of the running build or of a build included
  in it, when it carries the name of the root project, or when one of its modules carries the name of a project of
  the build. A consumer in another repository still gets the local build, with the variant it asked for, so a
  `platform(...)` stays a platform and `testFixtures(...)` still resolves the test fixtures. A project dependency no
  longer unlocks a configuration whose lock state lists a module of the same name.
- **The root collects only the assurance summaries of its members.** `kreateAssuranceProjects` was transitive, and a
  member without the assurance variant answered with a variant of its own without a usage, `mainSourceElements` of
  the java plugin for a plain JVM module. Its dependencies were then resolved for the assurance gate and failed, so
  `kreateResolveAndLockAll --write-locks` failed in the root of every repository with `aggregate { enabled = isRoot }`.
  The configuration is now non-transitive, asks for a category of its own besides the usage, so no other variant can
  match, and takes only files of the assurance variant. A member without the variant contributes nothing and is
  listed as not checked, as before. The configuration holds only projects of the build and is no longer locked, and
  an `empty=` entry an earlier version wrote for it disappears when the locks are next written. `kreateWorkspace`
  selects the variant of its members the same way and stays locked. `kreateResolveAndLockAll` resolves both without
  requiring every member; every other locked configuration now has to resolve completely, a project dependency
  included.

## 5.7.1 - 2026-12-06

The first use of local mode across repositories showed four faults. Every repository that resolves a local build should
move to 5.7.1.

### Fixed

- **A local build replaces a module only where the build requests it, and is no longer forced.** Local mode forced
  every recorded module onto every configuration, so a build that never requests one still reported a
  `DEPENDENCY_OVERRIDE` per module and blocked. A dependency rule now picks the local version of a requested module and
  gives the reason `resolved from a local build`. The new rule `LOCAL_BUILD` reports such a module as a notice that
  never blocks; a `force` the build declares itself still reports `DEPENDENCY_OVERRIDE`.
- **Dependency locking stays on in local mode.** It was switched off for every configuration, which reported
  `LENIENT_LOCKING` and hid the lock state of everything else. Only a configuration that declares or constrains a
  recorded module, or whose lock state lists one, is unlocked now; every other one stays locked, strictly. Local mode
  changes neither the severity nor the blocking of any finding: one that is only reported still never blocks.
- **`--write-locks` and `--write-verification-metadata` are refused only once a resolution reaches a local build**,
  with the same message, which now names only the modules it reached. They were refused in any build while local mode
  was on, naming every recorded module, even in a repository that uses none. `kreateResolveAndLockAll` now fails on a
  module of a locked classpath it cannot resolve, which Gradle leaves out of the lock file, instead of reporting
  success.
- **A multiplatform consumer resolves the metadata variant of a local build.** Gradle hands that artifact out from a
  copy in its own cache, under the name the Gradle module metadata gives it, and Kreate refused it as served by
  another repository. A copy outside the local Maven repository now counts when its SHA-256 equals that of a file of
  the same module and version there, and Kreate's local state records the module; content found nowhere in the local
  Maven repository is still refused.

## 5.7.0 - 2026-12-06

Every repository that takes part in local development needs 5.7.0 or later, the one that publishes and every one that
resolves: the safety rails below are enforced by the plugins of the build that runs, and a repository on an older Kreate
applies none of them.

### Added

- **`kreateSettings.localRepository(repositories)` declares the local repository in the settings script** and returns
  it, or declares nothing and returns `null` while local mode is off. A build with `FAIL_ON_PROJECT_REPOS` hands it to
  the `exclusiveContent` block that claims `com.davils`, in `settings.gradle.kts` and in
  `build-logic/settings.gradle.kts`; a build that allows project repositories and declares none in its settings script
  still gets it added to every project. It cannot be called inside `pluginManagement { }`; a
  `pluginManagement.repositories { }` block after `plugins { }` reaches local builds of a plugin.
- **`kreateLocalTrustCheck` checks the trust rule for local builds**, as part of `check`, and stays registered with
  `local { enabled = false }`. In every build it fails on a file it cannot read unambiguously, on a variant of the
  rule, on `-local-SNAPSHOT` text outside the rule, on a component at a `-local-` version, and on a missing rule while
  local mode is on. In a repository that adopts the rule, by carrying it or by applying the settings plugin, it also
  fails on a trusted artifact that may cover `com.davils` and is not one of the known safe forms, on
  `verify-metadata` or `verify-signatures` off, on a trusted key for `com.davils` other than
  `kreate { local { signingKeyFingerprint } }` or that names it by its long id, on an `<ignored-key>` naming that key,
  on a `com.davils` component that records a checksum or a `<pgp>` of its own, on
  `org.gradle.dependency.verification=lenient` or `off` in `gradle.properties`, and in CI on a build not run in strict
  mode. It reads the metadata of the settings directory, also when the root project is relocated, and it fails when
  removing the rule by its exact text, as the pipeline does, would leave the rule or a variant in force or change
  anything else the file says.
- **`local { signingKeyFingerprint }`** names the key every trusted key covering `com.davils` must be, by default the
  Davils signing key `36F578E8AD2D4391E0FA6C18154C625FAD370063`. It has to be a full fingerprint of 40 hexadecimal
  characters, compared ignoring case.
- **`kreateLocalStatus` diagnoses the setup.** It checks the settings plugin and the local repository in the root and
  in `build-logic`, Kotlin or Groovy, the trust rule, and a `kreate.local=false` switch, and prints the fix for every
  gap.
- **API:** `kreate-settings` gains `readVerificationMetadata` with `VerificationMetadataReading`,
  `VerificationMetadataDocument`, `TrustEntry`, `TrustedKeyEntry`, `ComponentEntry`, `isDavilsGroup` and
  `mayMatchDavils` in `com.davils.kreate.settings.verification`, and `escapedForMessage`, `ruleStrippingProblemOf`, `ciVariablesWith` and
  `LocalRepositoryRegistry` in `com.davils.kreate.settings.local`, all `@InternalKreateApi` and shared with the
  project plugin.
  `LocalExtension` gains `signingKeyFingerprint`.

### Changed

- **A local build is installed as `X.Y.Z-local-SNAPSHOT`** instead of `X.Y.Z-SNAPSHOT`, in every repository and in
  Kreate's own `:kreate-plugin:kreateLocalPublish`. A record written before 5.7.0 is no longer resolved;
  `kreateLocalStatus` names the command that publishes it again and `kreateLocalClean` removes it.
- **`./gradlew kreateLocalPublish` at the root of Kreate installs the plugin, the settings plugin and the Detekt rule
  set together.** The plugin depends on the other two at its own version, which a local build of the plugin alone left
  unresolvable.
- **A build that cannot reach the local repository fails while local mode is on**, with the snippet that declares it:
  when project repositories are rejected or ignored, or preferred while the settings script declares repositories of
  its own, and the settings script does not declare the local one, or when `exclusiveContent` keeps the declared one
  out.
- **Dependency verification admits local builds through exactly one rule**, written verbatim, reason included:
  `<trust group="^com[.]davils($|([.].*))" version=".*-local-SNAPSHOT" regex="true" reason="Builds installed by
  kreateLocalPublish are unsigned and exist on this machine only. Every other com.davils artifact is verified by its
  signature."/>`. The pipeline removes it by its exact text before a CI build. While local mode is on, a root build
  whose verification metadata lacks it, carries a variant of it or cannot be read fails before anything resolves.
- **Both plugins read `gradle/verification-metadata.xml` with one parser that reads it as Gradle does** and refuses
  what could be read two ways: a DOCTYPE, prefixed elements or attributes, unknown elements, unknown attributes on a
  `<trust>`, a repeated `<configuration>`, `<trusted-artifacts>` or `<components>`, a nested
  `<trusted-artifacts>`, a processing instruction, a file that is not UTF-8, and a `<trust>` that may cover `com.davils`
  written with a character or entity reference outside its `reason`.
- **A CI variable set to an empty value, `false` or `0` no longer means CI**, in both plugins and in Kreate's own build,
  which now knows all seven variables. The seven always count: `ciEnvironmentVariables` of both plugins can only add
  variables, so configuring it can no longer switch the detection of a common pipeline off.
- **`LocalModule` refuses names that could leave the local repository**, such as `..`, and `kreateLocalClean` compares
  canonical paths and skips a group outside the repository.
- **Values a failure message echoes are escaped**, so a control character in a coordinate, a library name or a path
  cannot rewrite the message.
- **Placeholders in `<localRepository>` of `~/.m2/settings.xml` are replaced as Gradle replaces them.** A
  `${user.home}` or `${env.NAME}` becomes the system property or environment variable of that name, so Kreate checks
  and declares the directory `kreateLocalPublish` installs into. Kreate still locates the local Maven repository
  differently from Gradle's `mavenLocal()` in three cases: it does not read the global `$M2_HOME/conf/settings.xml`, it
  keeps a placeholder without a value as written where Gradle fails, and it expands a leading `~/` that Gradle keeps.
  In each, a local build from the directory Gradle would use is refused, never admitted. Aligning the two is planned
  for 5.7.1.

### Security

- **No repository but the local one is asked for a local version of `com.davils`.** The settings plugin excludes
  `-local-SNAPSHOT` versions of `com.davils` and its subgroups, and their timestamped form, from every other repository
  of `pluginManagement` and `dependencyResolutionManagement` and from the repositories and build script repositories
  of every project, and the project plugin from every repository of its projects. Right before every resolution the
  settings plugin applies the exclusion again to each repository that resolution uses, which also reaches the
  `buildscript { }` block of a script plugin applied with `apply(from = ...)` and detached configurations. A
  `mavenLocal()` the build declares itself is excluded too: only the repository Kreate declared is exempt, and it
  serves nothing but `-local-SNAPSHOT` versions. A repository Gradle used before Kreate saw it, such as one of a
  settings script's `buildscript { }` block, can no longer be changed and is left to the check below. Only the very
  repository object Kreate declared is exempt, and only while it still points where Kreate pointed it: once a build
  points it elsewhere it is excluded like any other, and a resolution fails when Gradle had already used it. A value a
  build sets on a repository exempts nothing. Local versions of other groups are left to dependency verification.
- **Every dependency graph a build resolves is checked for where its local versions came from.** Behind the exclusion,
  the settings plugin inspects each graph its build resolves once it has applied, including those of detached
  configurations and of script plugins. A local version of `com.davils` has to be one `kreateLocalPublish` installed:
  Kreate's local state has to record its module at that version, its artifacts have to lie in the local Maven
  repository, and a component without artifacts has to be installed there. A timestamped version is always refused,
  as Kreate never installs one. A resolution that fails, for example under `failOnVersionConflict()` or
  `failOnNonReproducibleResolution()`, is checked as well: Gradle hides the components it selected from the result,
  while a lenient view still hands out their files from whichever variant it reselects, so Kreate reads them from
  Gradle's internal record of the graph and fails the build when it cannot. A refusal fails the resolution, so the
  request that started it receives no file. In CI every local version is refused. When the settings plugin applies,
  and when it starts protecting a composite, it also checks what the settings scripts of the root and of the plugin
  builds Gradle already configured resolved, after Gradle has loaded it; applied from an init script before the
  settings script ran, it checks that script's classpath once the script has been evaluated.
- **A root build that carries the trust rule protects its composite itself.** Before Gradle runs the settings script of
  any other build of it, an included build at any depth, a plugin build an included build names in `pluginManagement {
  includeBuild() }`, or the `buildSrc` of any of them, the settings plugin excludes local versions from the repositories
  of that script's `buildscript { }` block, of its plugins, of its dependency resolution, of its projects and of the
  build scripts of those projects, and installs the check of every dependency graph in that build, whether that build
  applies the settings plugin, an older Kreate or none. Each such build has to declare its plugin repositories rather
  than leave them to the implicit Gradle Plugin Portal, and fails before its projects load when it does not; the failure
  names its settings directory and prints the block to add. Whichever build of the tree applies the settings plugin
  first starts the protection, so a plugin build of the root that applies it protects what it includes. A plugin build
  the root names itself is configured before any settings plugin of the root applies: it has to apply the settings
  plugin 5.7.0 or later itself, or the build fails once the root's settings plugin applies, after its build script has
  been resolved; a plugin class of that name counts only when it carries 5.7.0 or later and, when it is a local build,
  matches byte for byte one of the local versions the settings script of that build resolved, which the check above
  vouches for. Any other local build of the plugin in that build fails it with a message saying so; one an init
  script applies is not checked, since it is the plugin that runs the checks. The root build has to apply the settings plugin itself: when it carries the rule and only another build applies the
  plugin, the build fails and names the root build. Kreate finds the builds through the build registry and the build
  tree listener manager of Gradle, which are internal; a root build that carries the rule fails when they cannot be
  reached, and when Gradle did not report a build of the registry by the time the root build has loaded its projects.
- **A CI build fails at settings time while the root build's metadata still admits local builds**, carrying the trust
  rule, a variant of it, or a file Kreate cannot read, before Gradle loads the builds the root includes; plugin builds
  the root names in `pluginManagement { includeBuild() }` have been configured by then. The root of a build tree a
  `GradleBuild` task starts counts as a root. A run with `--write-verification-metadata`, which the pipeline uses to
  regenerate the committed file, rule included, is let through; local versions stay excluded and refused in it.
- **A `-local` version is never uploaded.** Every upload to a Maven or Ivy repository and `publishPlugins` refuse it,
  in consuming builds and in Kreate's own build.
- **A CI build refuses to resolve a `-local-SNAPSHOT` version** in any dependency graph a build that applies the
  settings plugin resolves once it has applied, detached configurations and the build scripts of its projects and
  script plugins included, even with local mode off.
- **`--write-verification-metadata` is refused while local mode is on**, by the settings plugin and the project
  plugin, like `--write-locks`, so the checksums of a local build never reach the committed metadata.

## 5.6.3

### Fixed

- **The release builds again.** The verification metadata lacked the checksums of the POMs of Konnect 1.2.0 and kxml
  1.0.1 that the self check of Kreate reads, so the pipelines of 5.6.1 and 5.6.2 stopped before anything was
  published; neither was released, and 5.6.3 carries everything listed under 5.6.0, 5.6.1 and 5.6.2.

## 5.6.2

### Changed

- **The budget of an archive is counted by the `WorkBudget` of Kore.** The entries and the extracted bytes of a ZIP or
  TAR archive, nested archives included, are charged against bounded budgets that stay exhausted once a limit is
  reached; a negative size is refused as a malformed archive instead of being credited.
- **Every SHA-256 of Kreate is computed by one helper**, for the fingerprints of findings and standards, the cache
  keys, the digests of JNI libraries and of Trivy, and the integrity hashes of the dashboard. The digests are
  unchanged.

## 5.6.1

### Fixed

- **The release builds again.** The verification metadata of 5.6.0 had lost the checksums of the build logic, so its
  pipeline stopped before anything was published; 5.6.0 was never released, and 5.6.1 carries everything listed
  under it.

## 5.6.0

### Fixed

- **The generated JNI loader tells macOS from Windows.** `os.name` of macOS contains `win` in `darwin`, so a loader
  could take a Mac for Windows; the loader now matches the start of the name, and an operating system or an
  architecture it has no library for ends in an `UnsatisfiedLinkError` that names it, instead of loading the library
  of Linux or of x86_64.

### Changed

- **The XML that Kreate reads is parsed by kxml 1.0.1.** The POMs of the inspection, the Maven metadata of the
  dependency confusion check and the coverage reports of the assurance gate are read by the strict parser of kxml,
  which refuses a document type declaration or, for a coverage report, reads its internal subset without loading
  anything external, within the limits for untrusted XML; the three hardened copies of the JDK parser are gone.
- **Kreate builds on Kore 2.5.0, Knot 1.2.0 and Konnect 1.2.0.** The operating system and the architecture of the
  host are detected by Knot, and the address literals the network guard refuses are classified by Konnect, which
  knows every special-purpose block, documentation, benchmarking and reserved ranges included. A host on FreeBSD or
  SunOS is no longer taken for Linux: Kreate builds nothing for them and reports them as unsupported.
- **The digest of a staged JNI library is written by `HexFormat` of the JDK.**
- **Built with Gradle 9.9.2**, with Bouncy Castle 1.87.

## 5.5.2

### Fixed

- **The platform artifacts of a JNI library carry the artifact id of the library.** Without
  `project { name }` they were named after the native library, so the project `konnect-ipc-core`
  with the native library `konnect_ipc_core` published `konnect_ipc_core-windows-x86_64` next to
  `konnect-ipc-core`. The platform artifacts, the stage directory and its manifest, the platform
  JARs in `build/libs` and the dependency the generated loader asks for now take the artifact id
  of the library, as its own publication does. The native library keeps its name in the JAR and
  for the loader.

## 5.5.1

### Fixed

- **A project of the same build loads the library of a JNI project it depends on.** Only the test
  and run tasks of the JNI project itself put its library on `java.library.path`. With
  per-platform publishing its JAR carries no library, so the tests of another project of the build
  that depends on it, such as an IPC client next to the JNI core, could not load it at all. The
  `Test` and `JavaExec` tasks of a depending project now put the host library of every JNI project
  its runtime classpath reaches on `java.library.path`, set `kreate.jni.useLibraryPath` and build
  the library first. The JNI project offers the library as a variant no publication carries, and a
  project that depends on no JNI project gets no argument.

## 5.5.0

### Added

- **A JNI library is released from several runners.** `kreateJniStage` writes the host library to
  `build/kreate/jni-stage/<artifact>/<os>-<arch>/` of the root project together with a
  `native.properties` naming its platform, group, artifact, version, Git commit and the SHA-256 of
  every file. A publishing job that merges the stages of every runner publishes them with
  `-Pkreate.jni.stage=<directory>`, without building anything native itself.
- **Staged natives are checked before they are published.** `kreateJniVerifyPlatforms` refuses a
  staged platform whose `native.properties` names another platform, group, artifact or version,
  whose files differ from the listed SHA-256, are missing, unlisted or nested in a directory, and,
  for a release, natives built from another commit. A snapshot only warns about the commit, and a
  staged platform without a manifest is published with a warning.

### Fixed

- **Per-platform publishing works with Maven Central.** The check that the project publishes the
  library next to its platform artifacts ran while the build was configured, before the Maven
  Central plugin had registered the library's publication, so the build failed although it was
  correct. The check now runs in `kreateJniVerifyPlatforms`.
- **Platform artifacts are uploaded before the library.** Every upload of a platform publication
  runs before the upload of the library to the same repository, so a repository without staging
  never serves a library without its natives.
- **Bundled natives go into the library JAR only.** With `packaging` enabled and per-platform
  publishing off, the host library was added to every JAR of the project, sources and javadoc JARs
  included. It now goes into `jar`, or the JVM JAR of a multiplatform project.

## 5.4.1

### Fixed

- **ISO standards published jointly with IEC or IEEE get one id however they are cited.** `ISO 10646`,
  `ISO-10646-UCS-4` in a source and `iso("ISO 10646")` in the build now all name `iso:iec-10646`, as
  `iso("ISO/IEC 10646")` does, so the inventory no longer reports such a standard as undeclared when
  the build declares it with its full name. This holds for the joint standards that are often cited
  without IEC, among them ISO/IEC 646, 8859, 9899, 10646, 14882 and 27001, and for ISO/IEC/IEEE 9945,
  12207, 15288 and 42010. A declaration that named only ISO was looked up under a reference ISO does
  not publish; it now finds its editions, and its id in `standards.lock` changes, so review it once
  with `kreateStandardsReview`.

## 5.4.0

### Added

- **The errata of W3C specifications are audited.** `kreateStandardsAudit` reads the errata link of
  the latest version of every `w3c()` specification from the W3C API. On an errata page of `w3.org`
  every anchor is an erratum and the fingerprint of the page is kept; on the issues of a GitHub
  repository an open issue is reported, an issue closed as completed confirmed and one closed as not
  planned rejected. New errata report `STANDARD_ERRATA` and `STANDARD_ERRATA_REPORTED` as for RFCs,
  a changed page `STANDARD_CHANGED`. `w3c("xml") { errata = "https://..." }` names the errata where
  the API links none, on `w3.org` or `github.com` only; redirects stay on these hosts and pages and
  searches are bounded. Errata pages are read from `kreate.network.w3cUrl`, `https://www.w3.org` by
  default, which `kreateDoctor` probes. A `standards.lock` reviewed with 5.3 records no errata of
  W3C specifications, so the audit reports the errata published so far once; review them with
  `kreateStandardsReview`.
- **Vendored test suites are declared and checked.** `suite("xmlconf") { archive = "..."; sha256 =
  "..."; vendored = "src/test/resources/xmlconf"; watch = "https://www.w3.org/XML/Test/" }` or
  `suite("xsdtests") { github = "w3c/xsdtests"; commit = "..."; vendored = "..." }` declares a test
  suite a project vendors. The audit checks that the archive still has the pinned SHA-256 and that
  every vendored file is byte for byte a file of the archive or a blob of the pinned commit, reading
  `.tar.gz`, `.tar` and `.zip` archives within a budget and refusing paths that leave the archive,
  and reports `STANDARD_SUITE_MISMATCH` otherwise. A review records a digest of the vendored files
  over their sorted paths and raw bytes as `contentDigest` in `standards.lock`, and a later change of
  them, such as a checkout that converted line endings, reports `STANDARD_SUITE_MODIFIED`. Both block
  the gate. A changed `watch` page reports `STANDARD_CHANGED`, a new commit upstream
  `STANDARD_REVISED`. The vendored files are inputs of the audit, and the inventory does not search
  them. `standards.lock` stays at `schemaVersion` 1.
- **The inventory knows the old addresses of the W3C.** `w3.org/TR/REC-xml` counts as `w3c:xml`,
  `w3.org/TR/REC-xml-names` as `w3c:xml-names`, `w3.org/TR/xml-c14n` as `w3c:xml-c14n10`, and a dated
  address such as `w3.org/TR/2006/REC-xml11-20060816/` as `w3c:xml11`. A link without a version that
  the W3C sends to its latest level, such as `w3.org/TR/xpath`, reports `STANDARD_VERSIONLESS` and
  names the versions to link instead, and `w3c("xpath")` or `w3c("xml-c14n")` fail the configuration.

### Changed

- **A newer level of a W3C series the build declares is no update.** `w3c("xml")` together with
  `w3c("xml11")` no longer reports `STANDARD_UPDATED` for XML 1.0; a successor the build does not
  declare still does.

## 5.3.0

### Added

- **Standards a project implements are declared and kept in view.** `assurance { standards {
  enabled = true; rfc(9562); iso("ISO 8601-1"); w3c("webauthn-3"); din("DIN 5008") { reviewEvery =
  Duration.ofDays(365) } } }` declares the RFCs, Internet-Drafts, ISO, W3C, WHATWG, Unicode and DIN
  standards, specifications on GitHub and other documents a project implements. The reviewed state
  of each lives in the checked-in `standards.lock`. `kreateStandardsInventory` feeds the gate with
  `STANDARD_UNREVIEWED` for a standard without a review, `STANDARD_REVIEW_OVERDUE` once its
  `reviewEvery` has passed, `STANDARD_LOCK_ORPHANED` for a review of a standard no longer declared,
  and `STANDARD_UNDECLARED` for a standard the files of the project name, such as `RFC 7396` or a
  link to `w3.org/TR/`, without declaring it, with the file and line of its first mention.
- **The audit reports when a standard changes.** `kreateStandardsAudit` asks the issuing body of
  every declared standard what it publishes today and compares it with `standards.lock`:
  `STANDARD_OBSOLETED` for a standard that was replaced or withdrawn, `STANDARD_UPDATED`,
  `STANDARD_REVISED` and `STANDARD_STATUS_CHANGED` for an update, a new edition, version or
  revision and a new maturity, `STANDARD_ERRATA` and `STANDARD_ERRATA_REPORTED` for new errata,
  `STANDARD_CHANGED` for a watched page of a DIN standard or another document that changed, and
  `STANDARD_UNKNOWN` for a standard its body does not know. Answers are cached for a day under
  `caches/kreate/standards` in the Gradle user home and revalidated with `ETag` and
  `Last-Modified`; when a service fails, the last answer is used with its age, which
  `maxAdvisoryAge` bounds. Offline, or when a body cannot be reached, the audit is incomplete.
  `kreateStandardsReview --standard=rfc:9562 --note="..."`, or `--all`, records a review with
  what the body publishes today, and `--prune` removes the reviews of standards no longer declared.
- **The standards take part in the tooling of the gate.** `kreateExplain --rule=rfc:9562` shows
  the page of a standard and how to review or accept it, and the `STANDARD_*` rules explain
  themselves. `kreateDoctor` probes the RFC Editor, the IETF Datatracker, the W3C API, the GitHub
  API, Unicode and the open data of ISO once the root project checks standards; their addresses
  can be moved to a mirror with `kreate.network.rfcEditorUrl`, `datatrackerUrl`, `w3cApiUrl`,
  `githubApiUrl`, `unicodeUrl` and `isoOpenDataUrl`, which the configuration lint checks like the
  others. An organisation policy can demand reviews at least as often as it sets with
  `standards.reviewEvery`. SARIF reports file standards findings under maintainability, never as
  security alerts.

### Changed

- **Kreate builds on Kore 2.1.1.** The plugin depends on `com.davils:kore-core` again, the
  foundation library of Davils, and uses its semantic versions, its escaping of untrusted text, its
  rules for names and its close matches instead of copies of its own. 4.0.0 had dropped the
  predecessor `davilsx-kore` to carry one dependency less; Kore 2 is small, has a single runtime
  dependency, `kotlinx-coroutines-core`, which Ktor already brings, and is published, signed and
  verified like Kreate itself. It comes from `https://repo.davils.com/releases`, which a build that
  applies Kreate already declares for the `com.davils` group. Kore needs the Kotlin 2.4.21 standard
  library, the one Gradle 9.9.0 embeds, so the minimum Gradle stays where it is.
- **Versions are read strictly by Semantic Versioning 2.0.0.** The changelog, the API semver check
  and release tags read versions through Kore, which refuses leading zeros such as `01.2.3` or
  `1.2.3-01` that Kreate accepted before. A version with build metadata is still read without it.

### Fixed

- **The release guard escapes what it shows.** A release tag comes from `GITHUB_REF_NAME` or
  `CI_COMMIT_TAG` and reached the messages of `kreateReleaseGuard` as it was, so a tag could forge
  a line of the log or hide part of itself behind a bidirectional override. Every tag, prefix and
  version the guard shows is now escaped and put in double quotes. A release version is checked by
  Kore, which also refuses version numbers above `Int.MAX_VALUE`.
- **Reports escape every invisible character.** The escaping of finding titles, descriptions and
  snippets let lone surrogates, Hangul and Khmer fillers, Mongolian variation selectors, the
  combining grapheme joiner and combining marks without a base character through, which can hide
  or disguise text in a report. It now follows Kore's `SafeText`: a line break is shown as `\n`, a
  tab as `\t` and every other such code point as `\u{XXXX}`, and a shortened snippet ends with the
  number of characters left out, such as `…(+40 chars)`.
- **Messages escape the text they show.** The name of an unknown operating system or architecture,
  a platform id, a package name and a value of the native loader, the failure of a configuration
  schema and the nodes of a DOT graph reached a message as they were. They are now escaped. A
  reflected configuration accessor that fails with a `VirtualMachineError` or a cancellation is no
  longer wrapped into an `IllegalStateException`.
- **Numbers from servers and reports are read strictly.** A `Retry-After` or `Content-Length`
  header and the counts of a coverage report are read as plain ASCII numbers; `+12`, `NaN`,
  `Infinity` and the digits of other scripts no longer pass as numbers, so a hostile server cannot
  slip a value past the checks that bound it.
- **`kreateExplain` suggests rules by their spelling.** Besides the rules that contain the given
  text, an unknown `--rule` now also suggests the rules a few edits away from it, so
  `--rule=FRESH_PAKCAGE` suggests `FRESH_PACKAGE`.

## 5.2.0

### Added

- **Pinned npm packages of the JavaScript and Wasm toolchain.** `platform { multiplatform {
  npmResolutions = mapOf("serialize-javascript" to "7.1.3") } }` turns each entry into a Yarn
  resolution of the JavaScript and the Wasm toolchain, so a vulnerable package that the test runner
  of the Kotlin plugin pulls in, such as a dependency of Mocha, resolves to its fixed version.

### Fixed

- **Yarn runs one process at a time.** With the configuration cache, Gradle ran `kotlinNpmInstall`,
  `kotlinWasmNpmInstall` and `kotlinWasmToolingSetup` side by side, and on Windows a Yarn process
  sometimes ended successfully without writing `yarn.lock`, so `kotlinStoreYarnLock` or
  `kotlinWasmStoreYarnLock` failed for want of it. These tasks now share a build service that admits
  one of them at a time. The first release of 5.2.0 failed this way on Windows and was never
  published.
- **The secret scan waits for the Yarn lock files of the Kotlin plugin.** `kreateTrivySecretScan`
  reads `kotlin-js-store`, which `kotlinStoreYarnLock` and `kotlinWasmStoreYarnLock` write, without
  depending on them, so Gradle refused a build that ran both. The scan now runs after them, like
  after the scaffolding tasks of JNI and C-interop.
- **Kotest specs compile on JavaScript and Wasm under extra warnings.** The entry point that the Kotest
  symbol processor generates declares `public` explicitly, which `compiler { extraWarnings = true }`
  reports as redundant and `allWarningsAsErrors` turns into an error. The test compilations a suite
  with `nonJvmTargets = true` and Kotest takes over now accept that modifier.

## 5.1.1

### Fixed

- **Compiler plugins reach the targets of the `kreate` block.** Kreate declared the targets of
  `platform { multiplatform { targets { } } }` after the build script was evaluated, when the Kotlin
  plugin no longer applies compiler plugins to new targets. KSP did not run for them, so Kotest found
  no spec on JavaScript and Wasm and reported a single skipped placeholder instead. Kreate now
  declares the targets as soon as the `targets { }` block has run.
- **A suite shared with other targets keeps their test source sets.** With `legacyTestSourceSet`
  `FAIL` or `DISABLE`, Kreate cleared the source directories of `jsTest`, `wasmJsTest` and the like
  as conventional test source sets, and with them the directory KSP generates into, although
  `nonJvmTargets = true` had taken them over. They are no longer treated as conventional.
- **The build verifies the POMs of KSP and the Kotest Gradle plugin.** Kreate's own assurance gate
  reads them, and the verification metadata of 5.1.0 lacked their checksums, so the release of 5.1.0
  failed its check and was never published.

## 5.1.0

### Added

- **Multiplatform targets from the `kreate` block.** `platform { multiplatform { targets { } } }`
  declares `jvm`, `js` and `wasmJs`, each JavaScript or Wasm target in the `WebEnvironment`s it
  names, before any other feature reads the targets. A convention plugin no longer has to program
  `kotlin { }` for them. A project with the Kotlin JVM plugin that asks for targets fails the build.
- **Node.js and Yarn from the settings repositories.** `toolsFromSettingsRepositories = true` keeps
  the Kotlin plugin from adding the repositories of Node.js and Yarn to the project, so JavaScript
  and Wasm targets build under `RepositoriesMode.FAIL_ON_PROJECT_REPOS`.
- **Java modules on the JVM target of a multiplatform project.** `src/jvmMain/java/module-info.java`
  is compiled against the classes of the Kotlin compiler like `src/main/java/module-info.java` on a
  JVM project, and without a descriptor `moduleName` becomes the `Automatic-Module-Name` of `jvmJar`.
- **A test suite on JavaScript, Wasm and Native targets.** `nonJvmTargets = true` on one suite adds
  its shared directories, dependencies and Kotest modules to the `test` source set of every target
  that is not a JVM target and makes the suite task run their tests. With Kotest enabled, Kreate
  applies the Kotest Gradle plugin and KSP, which now come with Kreate.
- **Expect and actual classes without the Beta warning.** `compiler { expectActualClasses = true }`
  passes `-Xexpect-actual-classes` to every Kotlin compilation, so a multiplatform library with
  `allWarningsAsErrors` can declare expect classes, annotations and actual type aliases.

### Fixed

- **Multiplatform projects can publish.** Kreate applied `maven-publish` after the build script was
  evaluated, which the Kotlin Multiplatform plugin refuses with `Plugin 'maven-publish' was applied
  too late`. Kreate now applies it as soon as the Kotlin Multiplatform plugin is applied.
- **Kotest runs on the JVM targets of a multiplatform project.** A suite with Kotest enabled got the
  Kotest engine but not the JUnit Platform runner, so its JVM task failed with `Cannot create
  Launcher without at least one TestEngine`. The runner now goes to the suite source set of every
  JVM target.

## 5.0.2

### Fixed

- **Trivy scans take turns with the cache of Trivy.** Only the vulnerability and the filesystem scan
  waited for each other, so the misconfiguration scan ran beside them with the configuration cache.
  One scan replaced the checks bundle under `trivy/policy` while another loaded it, and on Windows
  Trivy failed with `The system cannot find the path specified`. Every Trivy scan, secrets and
  licenses included, now runs through the build service `kreateTrivyCache`, which admits one scan at
  a time, and a test keeps a new scan from leaving it out.

## 5.0.1

### Fixed

- **Parallel Trivy tasks install Trivy once.** With `org.gradle.parallel=true`, every Trivy task
  that found the cache empty downloaded Trivy at the same time and moved its binary over the others.
  On Windows that move fails with `AccessDeniedException` as soon as another task runs `trivy.exe`.
  Kreate now installs a version and platform under a lock that holds across threads and Gradle
  processes, looks into the cache again once it holds it, never replaces a binary that is already in
  place with the same content, and writes the digest before the binary, so no task takes a binary
  without its digest for a missing one.

## 5.0.0

Kreate 5.0.0 needs Gradle 9.9. In return it runs on the current kotlinx-serialization and Ktor, and
takes over the conventions a library build used to program itself: license headers, the release
guard, Java modules, compiler options, the main jar and version floors for tools.

### Upgrading

- **Gradle 9.9 or newer.** Kreate now uses kotlinx-serialization 1.13.0 and Ktor 3.6.1, which need
  the Kotlin 2.4 stdlib that Gradle embeds from 9.9 on. On an older Gradle the plugin would fail at
  runtime, so the minimum moves from 9.1 to 9.9 and `kreateDoctor` reports an older Gradle.

### Added

- **License headers.** `project { licenseHeader { } }` registers `kreateLicenseHeaderCheck`, which
  `check` runs. It verifies that every Kotlin, Java, build script, property and YAML file starts
  with the notice, in a block comment or in `#` lines, and names every file that does not.
  `apacheLicense("Copyright 2026 Example")` sets the notice of the Apache License 2.0.
- **Release guard.** `publish { releaseGuard { enabled = true } }` registers `kreateReleaseGuard`,
  which every task that publishes to a Maven repository depends on. It refuses a version the
  environment changed, a release without a release tag, a tag that names another version or no
  Semantic Versioning release, a tag outside the release branch and a release built with snapshot
  tooling. Tags are read from GitHub Actions and GitLab CI.
- **Snapshots unless tagged.** `version { snapshotUnlessTagged = true }` makes every build without
  a release tag a snapshot, so local builds and branch pipelines never resolve a release.
- **Kotlin compiler options.** `platform { compiler { } }` sets progressive mode, the extra
  warnings, the language and API version and the JVM default methods on every Kotlin compilation.
- **Java modules.** `platform { jvm { moduleName } }` patches the Kotlin classes into the module of
  `src/main/java/module-info.java`, so its `exports` compile, and otherwise names the jar as an
  automatic module. `jvm { javaWarningsAsErrors = true }` compiles Java with `--release`,
  `-Xlint:all` and `-Werror`.
- **Main jar.** `project { archives { } }` adds legal files such as `LICENSE` and `NOTICE` to
  `META-INF` of the main jar and names the implementation in its manifest.
- **Version floors for tools.** `project { toolClasspaths { floor("com.fasterxml.jackson", "2.22.3") } }`
  raises the modules of a group on the classpaths of Dokka, Detekt, Kover and the Kotlin Gradle
  plugin, never on the classpaths of the project.
- **Detekt.** `detekt { libraryRules = true }` adds the `libraries` rule set of the Detekt version
  in use, and `detekt { typeResolution = true }` makes `check` and `kreateDetekt` run the analysis
  with type resolution, such as `detektMain`.

### Changed

- **kotlinx-serialization 1.13.0 and Ktor 3.6.1.** Both were held at the last releases built on
  Kotlin 2.2, the stdlib of Gradle 9.1. A build that verifies or locks the classpath of its build
  logic records the new artifacts.
- **kotlinx-benchmark runtime 0.5.0.** The default of `benchmark { runtimeVersion }` is now 0.5.0
  instead of 0.4.17, in step with the kotlinx-benchmark plugin Kreate applies. A build that verifies
  or locks its benchmark classpath records the new artifacts.
- **Kotest 6.2.7.** The default of `tests { kotest { version } }` is now 6.2.7 instead of 6.2.6. A
  build that verifies or locks its test classpaths records the new artifacts.

### Fixed

- **An incomplete gate says why.** `kreateAssurance [INCOMPLETE]` named only the sources that could
  not finish. It now names the reason of each, such as the error of Trivy, and a Trivy scan the gate
  owns logs its failure as a warning instead of keeping it in the document only.
- **`skipDirectories` of Trivy work on Windows.** An absolute directory such as
  `D:\a\project/**/build` reached Trivy with backslashes, which no path matched, so Trivy walked into
  the output of the running build. Kreate now hands Trivy the pattern with forward slashes on
  Windows.
- **`check` never formats.** With `assurance { reports { ingestQuality } }` the quality ingest read
  the SARIF report of every Detekt task, so `check` ran `kreateFormatApply` and rewrote the sources.
  The formatter is no analysis any more: it writes no SARIF report and the ingest leaves it out.

## 4.2.0

Kreate 4.2.0 moves to a repository of its own and learns to publish to one. From this version on
Kreate is published to `https://repo.davils.com/releases` and no longer to Maven Central, so a build
has to declare that repository before it raises the version. In return every build can publish to a
Maven repository that keeps releases and snapshots apart, and can be asked to carry a snapshot
version. The `kreate { }` DSL and every task name are unchanged.

### Upgrading

- **Declare `https://repo.davils.com/releases` in `settings.gradle.kts`**, in `pluginManagement` and
  in `dependencyResolutionManagement`. The second is needed because Kreate adds its Detekt rule set
  to the project as a dependency of its own version:

  ```kotlin
  exclusiveContent {
      forRepository { maven("https://repo.davils.com/releases") }
      filter { includeGroupAndSubgroups("com.davils") }
  }
  ```

  A build with conventions in an included build declares it in the settings of that build as well.
  Versions up to 4.1.0 stay on Maven Central.
- **A build that restricts repositories** adds `repo.davils.com` to
  `assurance { dependencyPolicy { allowedRepositoryHosts } }`, and a build that verifies or locks its
  dependencies records the new artifacts.

### Added

- **`publish { repositories { maven { } } }`** publishes to a Maven repository with separate
  `releases` and `snapshots` URLs. A version ending in `-SNAPSHOT` goes to `snapshots`, every other
  to `releases`, and Kreate never falls back to the other one. The user name and the password come
  from two environment variables, `usernameEnv` and `passwordEnv`, and are sent as basic
  authentication. Without them the repository is skipped; with only one of them the build fails and
  names the variable that is empty. A plain `http` URL needs `allowInsecureProtocol`, and a URL that
  carries credentials is refused without being printed.
- **`maven { signPublications = true }`** signs every publication with the in-memory key, without
  Maven Central being a target.
- **`version { snapshot }`**, the Gradle property `kreate.snapshot` and the environment variable
  `KREATE_SNAPSHOT` ask for a snapshot version, in that order. Kreate appends `-SNAPSHOT` to the
  version it resolved, unless it is already there.

### Changed

- **Kreate is published to `repo.davils.com`.** Releases are signed and attested as before and go
  to `/releases`; every push to `develop` publishes `<version>-SNAPSHOT` to the private `/snapshots`.
- **A build of Kreate without a release tag is a snapshot.** `gradle.properties` carries the version
  in development, and only a tag that matches it produces that version.
- **Jackson 2.23.0 on the plugin's classpath.** Kreate does not use Jackson itself; it constrains
  the version its dependencies bring along, now to 2.23.0 instead of 2.22.3. A build that verifies
  or locks the classpath of its build script records the new artifacts.
- **Releases are built by the pipeline of kotlin-workflow.** Kreate's own workflows are replaced by
  the reusable pipeline of [kotlin-workflow](https://github.com/davils-com/kotlin-workflow), so the
  attestation of a release is signed by that repository: verify it with
  `gh attestation verify <jar> --repo davils-com/kreate --signer-repo davils-com/kotlin-workflow`.

### Fixed

- **GitHub code scanning accepts the SARIF report of the assurance gate.** A finding about a
  dependency names no file, and Kreate wrote it without a location, which code scanning refuses for
  the whole upload with `expected at least one location`. Such a finding is now filed under
  `build.gradle.kts`, as the GitLab and SonarQube reports already do. Its fingerprint is unchanged.
- **GitLab and Maven Central can be enabled together.** The GitLab target registered a publication
  named `maven` before the Maven Central plugin created its own, and the build failed with
  `Cannot add a Publication with name 'maven'`. Kreate now leaves the publication to the Maven
  Central plugin whenever that target is enabled.

## 4.1.0

Kreate 4.1.0 lets a Compose code base keep the chained call limit, tracks native sources that a JNI
project pulls in from outside its own directory, and fixes three findings of the assurance gate that
blocked builds for the wrong reason. A build that called `ignore` twice for the same id now gets two
rules instead of one shared rule; every other build keeps working unchanged.

### Added

- **`ChainedCallLimit` takes `ignoredReceivers`.** A chain that starts at a listed name, such as the
  `Modifier` of Jetpack Compose, is not counted.
- **`jni { externalSources }`** lists native files outside the native project that its build reads,
  such as shared CMake modules or a library built with `add_subdirectory`. They are inputs of
  `kreateJniConfigure` and `kreateJniBuild`, so changing them builds the library again instead of
  leaving it up to date.

### Fixed

- **`TYPOSQUAT_GROUP` no longer reports a namespace that starts with no top-level domain** because of
  its second label alone: `androidx.annotation` does not imitate `jakarta.annotation`. Such groups are
  still compared by distance.
- **`DISALLOWED_REPOSITORY` no longer reports the copies of the `pluginManagement` repositories**
  (`__plugin_repository__...`) that Gradle places on every build script. They belong to the settings,
  which the dependency policy does not check, and carried no URL, so every one of them was reported.
- **`ignore` declares a rule per call.** Two `ignore` calls for the same id used to configure one shared
  rule, so the second module overwrote the first. Each call now accepts its own module with its own
  reason and expiry.

## 4.0.0

Kreate 4.0.0 adds a software assurance gate: advisories, an inspection of dependency jars, trust and
confusion checks, a dependency policy, workspace checks and an organisation policy, decided in one
place and reported in nine formats. It also checks semantic versions and keeps the changelog, runs
on JDK 25 and Gradle 9.1, restructures the plugin into one package per feature, narrows the public
API to the build script DSL and ships four more code style rules. Plugin ids, task names and the
existing properties of the `kreate { }` DSL are unchanged, so a build script keeps working once its
imports are updated and Gradle runs on JDK 25.

### Breaking changes

- **Gradle runs on JDK 25, from Gradle 9.1.** Kreate is compiled for Java 25, so Gradle has to run on
  JDK 25 or later, and Gradle 9.1 is the first release that can. Builds on Gradle 9.0 or an older JDK
  have to move up. What your code targets stays your choice.
- **`platform { javaVersion }` defaults to `VERSION_25`.** Set `VERSION_17` or `VERSION_21` to keep an
  older target; that needs a matching JDK for the toolchain.
- **Every public type moved to a feature package.** The DSL types now live directly in
  `com.davils.kreate.<feature>`. Update the imports of a build script that names them:

  | Before | After |
  |---|---|
  | `com.davils.kreate.Kreate` | `com.davils.kreate.KreatePlugin` |
  | `com.davils.kreate.module.platform.*`, `….platform.jvm.*`, `….platform.multiplatform.*` | `com.davils.kreate.platform.*` |
  | `com.davils.kreate.module.platform.jvm.jni.*` | `com.davils.kreate.jni.*` |
  | `com.davils.kreate.module.platform.multiplatform.cinterop.*` | `com.davils.kreate.cinterop.*` |
  | `com.davils.kreate.module.project.ProjectExtension` | `com.davils.kreate.project.ProjectExtension` |
  | `com.davils.kreate.module.project.ProjectExtensionVersion` | `com.davils.kreate.project.ProjectVersionExtension` |
  | `com.davils.kreate.module.project.<feature>[.extension].*` | `com.davils.kreate.<feature>.*` for `api`, `benchmark`, `configuration`, `constants`, `coverage`, `detekt`, `docs`, `locking`, `publish` |
  | `com.davils.kreate.module.project.publish.extension.pom.*`, `….repository.*` | `com.davils.kreate.publish.*` |
  | `com.davils.kreate.module.project.publish.extension.repository.GitlabExtension` | `com.davils.kreate.publish.GitLabExtension` |
  | `com.davils.kreate.repository.GitlabRegistrySpec` | `com.davils.kreate.publish.GitLabRegistrySpec` |
  | `com.davils.kreate.repository.gitlabPackageRegistry` | `com.davils.kreate.publish.gitlabPackageRegistry` |
  | `com.davils.kreate.module.project.tests[.logging\|.report\|.suite].*` | `com.davils.kreate.testing.*` |
  | `com.davils.kreate.module.trivy[.extension].*` | `com.davils.kreate.trivy.*` |
  | `com.davils.kreate.trivy.Score`, `….SecretSeverity`, `….LicenseSeverity` | `com.davils.kreate.assurance.Severity` |
  | `com.davils.kreate.module.local.extension.*` | `com.davils.kreate.local.*` |

- **`KreateTasks` is replaced by one task name object per feature**: `JniTaskNames`,
  `CInteropTaskNames`, `TrivyTaskNames`, `ApiValidationTaskNames`, `ConfigurationSchemaTaskNames`,
  `BenchmarkTaskNames`, `DependencyLockingTaskNames`, `LocalWorkflowTaskNames`, `DetektTaskNames`,
  `BuildConstantsTaskNames` (`KreateTasks.BUILD_CONSTANTS` is `BuildConstantsTaskNames.GENERATE`) and
  `TestSuiteNames` (formerly `KreateTasks.Tests`). The task group constants are gone; the groups
  themselves are unchanged.
- **Task classes are internal.** Kreate's tasks are reached by name, for example
  `tasks.named(ApiValidationTaskNames.CHECK)`. `tasks.withType<ApiCheck>()` and similar no longer
  compile. The same applies to `SuiteJvmTest`, `WorkspaceLibrary` and `DeclaredSchema`, which were
  public only because task properties exposed them.
- **The settings plugin class is `com.davils.kreate.settings.KreateSettingsPlugin`** (was
  `KreateSettings`). The plugin id `com.davils.kreate.settings` is unchanged.
- **The rule set moved to `com.davils.kreate.rules`.** `KreateRuleSetProvider` and
  `KREATE_RULE_SET_ID` keep their names; the rule ids are unchanged.
- **Four new rules are active by default**: `ForbiddenElse`, `ForbiddenBlockComment`,
  `ChainedCallLimit` and `OneTopLevelTypePerFile`. A project switches one off with
  `kreate: <Rule>: active: false` in its `detekt.yml`, or the whole set with
  `detekt { kreateRules = false }`.
- **The Trivy DSL has one severity type.** `Score`, `SecretSeverity` and `LicenseSeverity` are
  replaced by `com.davils.kreate.assurance.Severity`. `vulnerability { score }` is now
  `vulnerability { severity }`, and `license { failOnForbidden }` is `license { failOnFindings }`.
- **The generated `KreateNativeLoader` loads the packaged copy first.** It used to try
  `System.loadLibrary` first, so a file named like the library in a directory on
  `java.library.path`, which on Windows normally includes the working directory, replaced the
  shipped binary. The library path is now used only when no packaged copy exists and the JVM runs
  with `-Dkreate.jni.useLibraryPath=true`. Kreate sets the property on the `Test` and `JavaExec`
  tasks of the project that builds the library, so a local run is unaffected. A deployment that
  pre-installs the library has to set it.
- **Keys of `digests.properties` name the file.** `linux-x86_64=<sha256>` is now
  `linux-x86_64/libsample.so=<sha256>`. A platform with several files, such as a Windows build
  next to its import library, used to produce several lines with one key, of which a reader kept
  only the last.
- **Vulnerability and license scans fail when there is no lock file.** They used to log a line and
  pass, so a project without locking, or a change that deleted `gradle.lockfile`, had a green scan
  that had read nothing. `failOnMissingLockFiles = false` on `vulnerability { }` and `license { }`
  restores the old behaviour for a project with nothing to lock.
- **Dependency locking is strict.** A locked configuration without lock state now fails the build.
  In Gradle's default mode a deleted lock file went unnoticed and versions floated.
  `dependencyLocking { strict = false }` restores it.
- **Kreate brings its own Trivy.** It uses the pinned version, 0.76.2, and no longer whatever is on the
  `PATH`, because results differ between versions. A missing Trivy is downloaded and verified against a
  SHA-256 built into the plugin. `trivy { useInstalled = true }` restores the old behaviour, and an
  air-gapped build sets `-Pkreate.trivy.downloadBaseUrl` or `trivy { executable }`.
- **Kreate runs Trivy outside the project, so `.trivyignore` and `trivy.yaml` no longer apply.** A
  file committed there could hide a finding, even a private key, without a trace in the build. Use
  `assurance { ignore }`, which needs a reason and can expire.
- **`local { snapshotSuffix }` is removed.** It was never read: a local publication always carries
  `-SNAPSHOT`, the suffix the consumer side's `snapshotsOnly()` repository is keyed to. Delete the
  assignment from the build script.

### Added

- **The software assurance gate.** `assurance { enabled = true }` adds `kreateAssurance`, which
  collects findings, filters them and decides, and `kreateAssuranceReport`, which writes JSON, SARIF
  or text. A finding fails from `failOn`, by default `HIGH`, and `build/kreate/assurance/result.json`
  holds the outcome for scripts, with exit code 1 for findings, 65 for invalid input and 69 for a
  check that could not finish. `reportOnly` hides findings, never an incomplete check.
- **Ignore rules that expire.** `ignore("GHSA-...") { reason = "..."; expires = "2027-01-31" }`
  accepts a finding, and a rule without a reason is refused. `forbidIgnoreOf` keeps severities out of
  reach of the rules and the baseline.
- **A baseline for existing code.** `kreateAssuranceBaselineCreate` records today's findings in
  `kreate-baseline.json`, and `kreateAssuranceBaselinePrune` removes what no longer occurs. Entries
  carry no line numbers, and a further occurrence is reported as new.
- **The advisory audit.** `assurance { advisories { enabled = true } }` adds `kreateAdvisoryAudit`,
  which asks OSV.dev about every resolved dependency and feeds the gate. Modules of `internalGroups`
  are never sent. The audit reads again after `reuseVerdictFor`, even though no input changed, and
  `maxAdvisoryAge` makes older data incomplete.
- **Six more report formats.** `reports { formats }` adds `HTML`, a self-contained dashboard with a
  hash-based content security policy, `MARKDOWN`, `JUNIT`, `CHECKSTYLE`, `GITLAB` and `SONARQUBE`.
- **The quality ingest.** `kreateAssuranceIngest` reads the SARIF reports of Detekt, the coverage of
  Kover and outdated API dumps into the gate as findings that only inform.
- **The aggregation.** `assurance { aggregate { enabled = true } }` lets `kreateAssuranceAggregate` in
  the root project put the gates of all projects into one report, Isolated Projects safe, and fail with
  the worst status.
- **Organisation policies.** CI names a versioned policy artifact with
  `-Pkreate.assurance.policy=group:name:version`. `kreateAssurancePolicyCheck` reports options that
  differ from what the policy requires or are weaker than its minimum, ignore rules without expiry or
  lasting too long, and denied modules. Its findings cannot be ignored, baselined or reported only,
  the gate runs even where the build switched it off, and a policy that cannot be read leaves the gate
  incomplete. `kreateAssurancePolicyTemplate` writes a policy from the current settings.
- **The workspace check.** `assurance { workspace { enabled = true } }` collects the dependencies of
  every project through a consumable variant, Isolated Projects safe, and reports cycles, forbidden
  dependencies and modules resolved in different versions. `kreateWorkspaceAffected` lists the projects
  a change touches, `kreateWorkspaceGraph` and `kreateDependencyGraph` draw text, DOT or Mermaid. The
  settings plugin hands the paths of all projects to the root project.
- **Developer tools.** `project { gitHooks { enabled = true } }` adds a pre-commit hook that never
  replaces a foreign one, `kreateDoctor` checks the machine including the proxy trap, `detekt {
  formatting = true }` adds the ktlint rules and `kreateFormatApply`, `kreateExplain` explains a rule,
  and `kreateAssuranceConfig` and `kreateAssuranceConfigLint` show and check the assurance settings.
- **`kreateApiSemverCheck`.** `apiValidation { semver { enabled = true } }` compares the API dump with
  the one committed at the last release tag and fails when the version is too low for the difference,
  or when a breaking change has no commit marked as breaking.
- **The changelog tasks.** `project { changelog { enabled = true } }` adds `kreateChangelogCheck`,
  which runs on `check`, `kreateChangelogGenerate`, which writes the next section from conventional
  commits and suggests its version, and `kreateChangelogNotes`, which extracts the notes of a release.
- **The dependency policy.** `assurance { dependencyPolicy { enabled = true } }` adds
  `kreateDependencyPolicy`, which reports denied and unapproved modules, repositories outside the
  allowed hosts or without TLS, `mavenLocal()`, dynamic and snapshot versions, test libraries on
  production class paths, forced modules, and builds without lock file, dependency verification or a
  checked Gradle distribution. `checkOutdated` adds `kreateDependencyOutdated`, which measures major
  releases and libyears behind through deps.dev.
- **`kreateDependencyAdd` and `kreateDependencyFix`.** The root project can add a module to
  `gradle/libs.versions.toml` after checking exactly the version it writes, and raise vulnerable and
  dynamic versions there, as a diff unless `--apply`. Comments and order of the catalog are kept.
- **The trust assessment.** `assurance { trust { enabled = true } }` adds `kreateDependencyTrust`,
  which reads from deps.dev when a dependency first appeared, when its version was published and how
  its source repository scores on the OpenSSF Scorecard. A module younger than a week or a version
  younger than a day is critical. Modules of `internalGroups` are never sent.
- **The confusion check.** `assurance { confusion { enabled = true } }` adds
  `kreateDependencyConfusion`, which reports typosquatted groups and artifacts, inflated versions and
  plugin markers that lead outside the plugin's namespace, all without the network. With
  `checkPublicRepository = true` it also finds internal modules that the public repository publishes.
- **The dependency inspection.** `assurance { inspection { enabled = true } }` adds
  `kreateDependencyInspect`, which reads the class files, resources, nested archives and POMs of the
  resolved dependencies without running or unpacking them. Single findings only inform; a module
  reaching `failScore` gets a `RISK_SCORE` finding, which blocks the gate only with `failOnRisk`.
- **`assurance { externalFindings }`** reads finding documents written by other tools.
- **Trivy joins the gate.** With `assurance` enabled, the scans write their findings to a document and
  `kreateAssurance` decides, so ignore rules and the baseline apply to them. Without it, they fail on
  their own as before. A scan's findings are now printed by Kreate, from Trivy's JSON report, and a
  scan has a timeout of 30 minutes.
- **`trivy { misconfig { } }` and `trivy { filesystem { } }`** add `kreateTrivyMisconfigScan` and
  `kreateTrivyFilesystemScan`, which read the whole project directory.
- **`kreateTrivyProvision`** installs the pinned Trivy ahead of time, for example to warm a CI cache.
- **`vulnerability { ignoreUnfixed = true }`** leaves out vulnerabilities without a released fix.
- **`cinterop { cargoLocked = true }`** runs `cargo build --locked`, so a crate cannot float to a new
  version whose `build.rs` runs during the build. **`cinterop { cmakeExecutable }`** pins CMake for C
  and C++ projects, as the JNI block already could.
- **`ForbiddenElse`** reports every `else`: guard clauses and exhaustive `when` expressions replace
  it.
- **`ForbiddenBlockComment`** reports every `/* */` comment except a license header at the top of
  the file (`licenseHeaderPattern`, default `Copyright`).
- **`ChainedCallLimit`** reports a qualified expression that chains more than `maxCalls` calls
  (default 2).
- **`OneTopLevelTypePerFile`** reports a second top-level type in a file, and a file not named after
  its type.
- **`apiValidation { klib = true }` validates every target of a multiplatform project.** Kreate's
  dump is read from class files, so a multiplatform project's Wasm, JavaScript, Native and Android
  library targets were never validated: a declaration added in `wasmJsMain`, or a break at klib
  level, passed `kreateApiCheck`. Found in Leaf (LEA-134), whose web artifacts carried an
  unchecked surface. With `klib = true` on a Kotlin Multiplatform project, validation is handed to
  the ABI validation built into the Kotlin Gradle plugin, which reads class files and klibs alike.
  `kreateApiDump` and `kreateApiCheck` stay the entry points and the directory and filters carry
  over; the dumps take the Kotlin plugin's layout, including a `<project>.klib.api`. Off by
  default, so an existing dump keeps its layout until a project opts in. Requires Kotlin 2.4.

### Security

- **Values reach the generated native loader as escaped literals.** The version, the coordinates
  and the resource path were pasted into Kotlin source, and the documentation recommends taking the
  version from `CI_COMMIT_TAG`. A Git tag can contain `"`, `$`, `(` and `)`, so a crafted tag could
  add code to the published artifact. The package name is validated as well.
- **The default secret scan reads build scripts and key files.** `*.kts`, `*.toml`, `*.xml`, `*.pem`
  and `*.key` were missing, although the documentation claimed build scripts and version catalogs
  were covered.
- **FreeMarker 2.3.35 and Jackson 2.22.3 fix known vulnerabilities on the plugin's classpath.** Both
  are transitive, FreeMarker through Kover, and scanning the new lock files found them:
  CVE-2026-84939, CVE-2026-89407, CVE-2026-89425, CVE-2026-91776 and CVE-2026-91777. Kreate now
  constrains them.
- **Kreate's own build verifies its dependencies.** `gradle/verification-metadata.xml` pins the
  SHA-256 of every artifact, and the published modules lock their runtime classpath in strict mode,
  so Trivy scans what actually ships.
- **A CI job token only goes to its own GitLab instance.** `gitlabPackageRegistry` sent `CI_JOB_TOKEN`
  to any URL, so a build resolving from a second instance handed that operator a live credential. It
  is now sent only when the host matches `CI_SERVER_HOST`, or is listed in the new
  `additionalJobTokenHosts`. Any other registry gets the access token.
- **`kreateLocalClean` stays inside the Maven repository.** A version from a local state file was not
  validated, so `../..` could point the recursive delete elsewhere, and a directory link inside a
  snapshot was followed. Such a record is now ignored, and neither a path that resolves outside the
  repository nor a link is followed.
- **`kreateLocalClean` and local mode recognise more CI systems.** `JENKINS_URL`, `TEAMCITY_VERSION`
  and `TF_BUILD` now mean CI.
- **Kotlin 2.4.21 fixes CVE-2026-53914.** Kotlin before 2.4.20 could run code through unsafe
  deserialization of build cache metadata (GHSA-r937-wjx7-w2jp). Kreate carries the Kotlin Gradle
  plugin onto a consumer's build classpath, so the raised version also raises the Kotlin plugin a
  consumer resolves unless the build applies a higher one.
- **External tools are looked up only where they can be trusted.** The directories Kreate searches
  for CMake, Cargo and Trivy were not separated by operating system: on Windows `/usr/local/bin`
  meant `C:\usr\local\bin`, a folder any local user can usually create, and it was searched before
  `C:\Program Files\CMake\bin`. On Unix that Windows path was relative to the working directory.
  Each operating system now has its own list, and a relative directory is never searched, including
  a relative entry on the `PATH`.
- **A missing tool fails with an error instead of a bare command name.** When a tool was not found,
  Kreate handed its name to the operating system, which on Windows can run an executable from the
  working directory. The task now fails and names the directories it searched.
- **A release has to pass through `main`.** Any tag on any commit used to publish a signed release.
  The publish workflow now accepts version tags only, and refuses a tag that is not on `main` or
  does not match `version` in `gradle.properties`.
- **The signing key is no longer in reach of the build.** Verification runs in a job without secrets,
  and the Maven Central and signing secrets exist on the single step that publishes. That job
  restores no Gradle cache.
- **Releases carry build provenance and an SBOM attestation.** Both are signed by GitHub Actions
  and can be checked with `gh attestation verify`.
- **Kreate's own secret scan covers every built-in Trivy rule.** `trivy-secret.yaml` had enabled
  only the two AWS rules, which switched all the others off, and the CI gate failed only on
  `CRITICAL`, which the custom rule never reaches. Any secret now fails the build. The repository
  scans also ran on Trivy 0.70.0, the default of `trivy-action`; every workflow now pins Trivy.

### Changed

- **A native project's name is validated before it reaches a generated build file**, because it
  ends up in CMake, C and Rust sources. Letters, digits, `_`, `.`, `+` and `-` are accepted.
- **The Ktor client joins the plugin's classpath.** Kreate now talks to network services, and brings
  `ktor-client-core`, `ktor-client-java` and their dependencies onto a consumer's build classpath,
  which raises `kotlinx-coroutines-core` there to 1.10.2.
- **The toolchain moved to its current releases.** Gradle 9.9.0, which embeds Kotlin 2.4.21, Dokka
  2.3.0, Kotest 6.2.6, JaCoCo 0.8.16, ASM 9.11.1, and Trivy 0.76.2 in CI. The default of
  `tests { kotest { version } }` is now 6.2.6. The minimum versions are unchanged: Gradle 9.0 and
  JDK 17.
- **The license scan checks only what is shipped.** It used to read every configuration of a lock
  file, so a dependency that only a test suite resolves failed the scan. Kotest pulls in JNA
  (`LGPL-2.1-or-later`) through `kotlinx-coroutines-debug`, which failed the scan of every project
  that runs its tests on Kotest. `kreateTrivyLicenseScan` now hands Trivy only the dependencies of
  the main compile and runtime classpaths. The new `license { configurations }` property names
  other configurations to check. The vulnerability scan still reads the whole lock file.
- Kreate is built to its own standard: the Kreate rule set runs on Kreate's sources without a
  baseline, the tests run on Kotest, and the line and branch coverage bounds include the TestKit
  suite.
- The Kore dependency is gone; the plugin carries one dependency less onto a consumer's build
  classpath.

### Fixed

- **`trivy { enabled = true }` works without `trivy-secret.yaml`.** The missing file failed Gradle's
  input validation, and `check` with it. Trivy now applies its built-in rules.
- **The secret scan runs Trivy once.** It started one process per source file.
- **A failure to write build constants fails the build.** It used to be logged, after which the
  compilation went on with the previous constants or none.
- **`@PublishedApi internal` declarations are part of the dump.** The class file reader dropped
  every declaration that is `internal` in Kotlin, including the ones marked `@PublishedApi`. Those
  are called from public inline functions compiled into the consumer, so renaming or removing one
  breaks every consumer - and `kreateApiCheck` passed. Found in Leaf (LEA-134), whose
  `leaf-testing` inline capture helpers reach an internal `LogCapture` class that was missing from
  its dump. The annotation is now read from the class, the method or constructor, and a property's
  annotation holder, as the Kotlin `binary-compatibility-validator` plugin does. A project that has
  such declarations sees them added the next time it runs `kreateApiCheck`; `kreateApiDump` records
  them.

- **Vulnerability scans in a multi-project build no longer crash Trivy.** Every
  `kreateTrivyVulnerabilityScan` started its own Trivy process, and with the configuration cache on,
  Gradle runs them in parallel. Each process updates the one vulnerability database in Trivy's cache,
  replacing it while the others read it. Found in Rise, where a CI job with an empty cache ran ten
  scans at once and got `SIGSEGV` and `SIGBUS` crashes in bbolt, plus `json decode error: EOF` for
  the database metadata. The vulnerability scans now share a build service that admits one of them
  at a time. After the first scan has downloaded the database, each of the others takes about a second.

- **A Trivy failure is reported as a failure, not as a finding, and not as a pass.** All three scans
  passed `--exit-code 1` and took exit code 1 to mean findings. Trivy also exits with 1 when it fails,
  so a scan that could not open its database failed with "Trivy found CVEs in dependencies!". A crash
  of the Go runtime exits with 2, which no scan checked, so four of Rise's ten modules passed without
  having been scanned. Findings now use exit code 10. Every exit code other than 0 and 10 fails the
  task and names the file Trivy did not finish.

- **Benchmark baselines survive text that needs escaping.** A benchmark name or parameter value
  with a quote or backslash produced a baseline that was not valid JSON, and a `NaN` written after a
  colon inside a string was rewritten while reading a report. Reports are now read and written with
  `kotlinx-serialization-json`, which also accepts `NaN` and `Infinity` inside arrays such as
  `rawData`.

## 3.4.0

### Fixed

- **Applying the settings plugin no longer pins the build's Kotlin, Dokka, Detekt and Kover
  versions.** `com.davils.kreate.settings` shipped in the same artifact as the project plugin, and
  that artifact carries the Kotlin, Dokka, Detekt, Kover, benchmark, serialization, allopen and
  publishing plugins as runtime dependencies. A settings plugin is loaded into the settings class
  loader, which is the parent of every project class loader, and Gradle loads parent first - so
  every one of those plugins came from Kreate's dependency, whatever the build declared. Found in
  Arc (ARC-66): its catalog said Kotlin 2.4.20, its `build-logic` resolved 2.4.20, and the Kotlin
  extension was loaded from `kotlin-gradle-plugin-2.4.0`. The only visible symptom was a lock file
  that pinned `kotlin-stdlib` 2.4.0 when it was rewritten.

  The settings plugin is now its own artifact, `com.davils:kreate-settings`, with nothing but the
  Gradle API on its runtime classpath - checked by the build, which fails if anything appears there.
  The plugin id is unchanged and resolves to the new artifact by itself; nothing has to change in a
  consuming build. The local development core both plugins share moved with it and is marked
  `@InternalKreateApi`, which keeps it out of the recorded binary interface.

### Changed

- **The secret scan runs as part of `check`.** `kreateTrivySecretScan` was only ever run when
  somebody called it, so `./gradlew build` could pass with a credential in the tree - found in Arc
  (ARC-67), where three test fixtures shaped like secrets went through a green build and were only
  caught when the scan was run by hand. A secret is leaked by the push, not by the merge, so a scan
  that first runs in CI runs too late. The secret scan reads files already on disk and needs no
  database, so it now hangs off `check` whenever the Trivy module is enabled. `secrets { runOnCheck =
  false }` turns it off for a build whose `check` runs somewhere Trivy is not installed.

  The license and vulnerability scans stay off `check`: both need Trivy's database, which has to be
  downloaded. The documentation claimed that the secret and license scans were already part of
  `check`; neither was, and both topics now say what actually happens.

- **The secret scan runs after the native scaffolding tasks.** `kreateJniInitialize` and
  `kreateCInteropInitialize` write into the source tree the scan reads, and with the scan on `check`
  Gradle would otherwise refuse the two in one build as an undeclared overlap. The example project's
  own secret scope used the `from` pattern described under *Fixed* below and now uses `setFrom`.

- **A failed secret scan names the files it failed on.** The message used to be "Trivy found secrets
  in source files!", which left the reader to search one summary table per scanned file for the one
  that was not empty. It now lists every file with a finding.

### Fixed

- **The secret scan no longer puts generated output in its own scope.** The default `sourceFiles`
  matched `**/*.yaml`, `**/*.properties` and `**/*.json` anywhere under the project directory, with
  nothing excluded, so `build`, `.gradle` and `.kotlin` were scanned along with the sources. The
  visible symptom was not a slow scan but a refused build: Gradle rejects a task whose declared input
  overlaps another task's output, so `./gradlew build kreateTrivySecretScan` failed with

  ```
  Task ':kreateTrivySecretScan' uses this output of task ':compileKotlinWasmJs' without declaring an
  explicit or implicit dependency.
  ```

  naming a directory under `build` and neither the scan nor any secret. Running the scan on its own
  was green, which made it look like a problem with whatever else was in the invocation. The three
  directories are now excluded from the default.

  A project that narrowed the scope itself was not protected by doing so: **`sourceFiles.from(...)`
  adds to the default rather than replacing it**, so its own `exclude("**/build/**")` applied to its
  own tree while the unfiltered default sat beside it. That is ordinary Gradle file collection
  behaviour and is left as it is; what changes is that the default no longer carries the directories
  that make it a problem, and that the property's KDoc and the secret scanning topic now say which of
  `from` and `setFrom` does what. The documented example used `from` and did not do what it claimed.

  Use `setFrom` to state the whole scope. Nothing has to change in a project that does.

- **The documentation build no longer fails on an unresolved category.** The seven local development
  topics added in 3.2.0 point their `<seealso>` block at a category `local`, and `docs/c.list` was
  never given one - it has not been touched since 2.0.0. Writerside reports an unresolved reference
  per topic, which fails the `test` job of the documentation workflow. The category is now declared,
  named after the section the topics already sit in, and `reference` and `external` move down one
  place to keep it beside `project` rather than after the external links.

## 3.3.0

One feature. The comment and KDoc part of the Kreate Kotlin standard was written down, argued about
in reviews, and enforced nowhere — which meant it was enforced unevenly, and that a script which
deleted comments in bulk had become the closest thing to a tool for it. A script that edits source
files cannot tell a sentence that should have been a name from one that records a decision nobody
else wrote down. Detekt can find both and refuses to choose.

### Added

- **A Detekt rule set, `com.davils:kreate-detekt-rules`.** Six rules, all reporting, none
  rewriting:

  - `ForbiddenLineComment` — every `//` comment, standalone or trailing. Block comments and KDoc are
    untouched, so a copyright header is unaffected.
  - `KDocOnNonPublicDeclaration` — KDoc on a declaration no consumer can see. Effective visibility,
    so a `public` member of an `internal` class and anything declared in a function body count;
    Detekt's own rules cover `private` functions and properties only, and not `internal` at all.
  - `KDocWithoutSinceTag` — a documented public declaration that does not say which version
    introduced it.
  - `SingleLineKDocWithBlockTag` — `/** A key exchanger. @since 1.0.0 */`, which does not say what
    it looks like it says: the KDoc lexer recognises a tag only at the start of a line, so no tooling
    ever sees that version.
  - `KDocClosingMarkerOnSharedLine` — a multi-line block whose closing marker shares a line with
    content.
  - `KDocSeparatedFromDeclaration` — a blank line between a block and the declaration it documents.

  **Nothing is switched on by a flag.** A project with Detekt enabled gets the rule set on its
  `detektPlugins` configuration and every rule active, because the artifact ships its own default
  configuration and Kreate runs with `buildUponDefaultConfig = true`. A rule set that has to be asked
  for is one that gets forgotten, and a forgotten one looks exactly like a codebase with no findings.

  **The rules report; they never rewrite, and none is auto-correctable.** A comment is deleted by the
  person who knows whether the sentence it holds belongs in a name, in a test, or nowhere. That
  judgement is the work.

  The artifact is published from this repository at this repository's version, in the same release,
  and Kreate pins it to the version of itself that is running — so the rules a project is analysed by
  are the ones the Kreate it applies was built with. It is a plain Detekt rule set: any build can put
  it on `detektPlugins` without applying Kreate at all.

  Switching it off is ordinary Detekt configuration (`kreate: active: false`, or per rule). To keep
  the artifact off the analysis classpath entirely, `project { detekt { kreateRules = false } }`.

  On an existing codebase the first run reports in the thousands. Record a Detekt baseline and work
  it down per module rather than per rule: the comments in one file are usually one person's
  explanation of one design, and they are worth reading together. See
  [Kreate rule set](https://davils-com.github.io/kreate/detekt-rules.html).

### Changed

- `style>ReturnCount` is configured rather than left at its default in the repository's own Detekt
  configuration: `max: 4` with `excludeGuardClauses: true`. A guard clause per precondition is the
  house style, and the default of two turns each added precondition into a nested `if`.

## 3.2.0

One feature, and it removes a cost that any codebase split across several repositories pays on
every change: a fix in one library can only be tried in another once it exists somewhere both
builds can resolve, which meant tagging a release and waiting for a pipeline to push it to a
registry. That made testing a one line change cost the same as shipping one, and filled the
registry with versions that existed only to be thrown away.

### Added

- **A local development workflow.** `./gradlew kreateLocalPublish` in a producer, an ordinary build
  in a consumer, and the consumer resolves the working copy. Neither repository is edited — not the
  version catalog, not `gradle.properties`, not a lock file.

  The feature ships as **two** plugin ids from the one artifact, and a repository needs both:

  - `com.davils.kreate` — the project plugin, unchanged in what it already did, now also
    registering `kreateLocalPublish`, `kreateLocalPublishAll`, `kreateLocalStatus` and
    `kreateLocalClean`.
  - `com.davils.kreate.settings` — new, applied in `settings.gradle.kts` **and**
    `build-logic/settings.gradle.kts`. It owns resolution only.

  A settings plugin rather than more of the project plugin, for two reasons that are not matters of
  taste. Dependency substitution has to be installed before any configuration resolves, and the
  Kotlin Multiplatform and Android plugins both resolve during their own `afterEvaluate` — a
  project plugin would work on most days, which is not a standard dependency resolution can be held
  to. And it has to reach `build-logic`, which is where the Kreate plugin marker itself is resolved
  and which never applies the project plugin.

  **Nothing is switched on by a flag.** Publishing is what activates local mode and
  `kreateLocalClean` is what ends it. An opt-in flag is a thing to forget, and forgetting it looks
  exactly like the feature not working. Every affected build prints what it is substituting, so a
  build that resolves something other than its catalog says explains itself.

  **The state lives at `$GRADLE_USER_HOME/kreate/local`, not in the repository.** A pipeline that
  points `GRADLE_USER_HOME` inside its own workspace — the usual arrangement — recreates that
  directory empty every job, so it cannot carry local state into a build. That is a structural
  guarantee rather than a check that can be forgotten. A file in the repository would instead be
  one `git add -A` away from turning one developer's local state into everyone's.

  **Lock files are neither read nor written in local mode, and that is a guarantee rather than an
  intention.** `--write-locks` is refused outright, naming the snapshot versions it would have
  recorded. A lock file pinning `3.0.0-SNAPSHOT` looks ordinary in review, passes on the machine
  that wrote it, and breaks every pipeline and every colleague; a warning in the middle of a long
  build is not a proportionate response to that.

  Publishing to a shared registry from a build that resolved local artifacts is refused for the
  same reason. Substitution matches only the exact coordinates a publish recorded, never a group
  wildcard, and the injected repository is declared `snapshotsOnly()` and filtered to those
  modules — so a release can never be shadowed and a sibling artifact that was not published
  locally resolves exactly as it always did.

  `kreateLocalPublishAll` orchestrates a whole workspace in dependency order, from a declaration in
  `kreate { local { workspace { } } }`. The edges are declared rather than derived from each
  repository's version catalog: a catalog records what a library was last *released* against, and
  during a refactor the edge that matters is usually the one not in the catalog yet.
  `--from <library>` republishes it and everything downstream, which is the normal case.

  **Not `includeBuild`.** Gradle's own answer substitutes by matching `group:name` against each
  *project* of the included build, and a multiplatform producer publishes its `-jvm`, `-android`
  and `-wasm-js` modules as variants of one project — there is no `project(":…")` to substitute
  them with. It would also rebuild the producer inside every consumer build, and need a committed
  settings edit per experiment.

### Fixed

- **`kreate-plugin` had no version.** The composite root's `gradle.properties` is the single source
  of truth for the version, and Gradle does not propagate it into an included build. Nothing
  bridged that gap, so every invocation that did not set `CI_COMMIT_TAG` or pass `-Pversion=`
  produced artifacts versioned `unspecified` — which is why the only hand-installed Kreate anyone
  ever had in `~/.m2` was whatever version they had typed out by hand. The convention now reads the
  root's file directly. Releases were never affected; they are tagged.

- The plugin JAR now carries `Implementation-Title` and `Implementation-Version`, so Kreate can
  name its own version at runtime. It records it alongside every local publication, which is what
  lets a record written by an older Kreate be recognised as such.

## 3.1.0

One feature, and it is the counterpart to the one 2.1.0 added. Binary compatibility validation made
a change to a published signature something a reviewer approves deliberately; this does the same for
a configuration schema, which is a promise to every file already written against it.

### Added

- **Configuration schema export and compatibility checking.** Making a field required, narrowing a
  type or removing an enum constant breaks every deployed document, none of those looks dangerous in
  a source diff — they look like ordinary edits — and the first anybody hears of one is a validation
  failure at a customer's boot. Nothing in a build checked it.

  `kreate { project { configurationSchema { } } }` registers three tasks:

  - `kreateConfigSchemaDump` writes each declared schema's JSON Schema export to
    `<module>/config-schema/<name>.json`. Commit it, and give the directory the CODEOWNERS
    treatment the `api/` directory has.
  - `kreateConfigSchemaCheck` compares against the checked-in export and fails on a breaking change.
    It runs as part of `check`, and it is never run in the same invocation as the dump — the two
    read and write the same files, and Gradle refuses the implicit dependency.
  - `kreateConfigValidate` runs a dry run over the repository's own configuration files and fails on
    any that would not load, reporting every one of them rather than stopping at the first.

  **Kreate depends on no configuration library.** Everything is read by reflection over the project's
  own runtime classpath, in a class loader of its own parented to the platform loader — parenting to
  Gradle's would let whatever Gradle happens to carry answer for a class the project declares, which
  is how a build quietly starts depending on the version of a library it never named. A project that
  uses no such library is unaffected, and one that does is not pinned to whichever version this
  plugin was built against.

  A schema is built by Kotlin code rather than written down as data, so there is nothing for a build
  to find by looking. A declaration is addressed by a holder class and a no-argument accessor, both
  spellings of a Kotlin property accepted and members of an `object` reached through `INSTANCE`,
  because which of the two a property compiles to is not something a build file should have to know.

  **What decides that a change is breaking is the library, not this.** A change that would stop an
  existing document loading is breaking when the schema version has not moved, because nothing will
  run to repair it, and merely a migration when it has. The failure message says so, because the
  usual fix is to raise the version and write the migration rather than to re-record the export.

  The dry run names an accessor handing back the reports rather than assembling one. A dry run has to
  resolve the sources, the prefix and the secret resolvers a real load would resolve — a required
  field an environment variable supplies is not missing, and a reference nothing can resolve is a
  failure rather than a value — so a build that assembled those would be a second place the
  declaration is written, and the two would disagree the first time either moved.

  The two facade names the reflection looks for are constants, because a Kotlin top level function is
  a static method on a class named after its file and nothing marks it. A missing facade is reported
  by name with what it belongs to, rather than as a `ClassNotFoundException` out of the middle of a
  task.

### Documentation

- A topic for the feature under Project, and an entry in the task reference for each of the three
  tasks.

## 3.0.0

A major release for two reasons: the conventional `test` source set is no longer built by default,
and Kreate now applies the plugins behind the features you enable. Both are covered below; the
short version for an existing build is:

```kotlin
// build.gradle.kts
plugins {
    kotlin("jvm") version "2.4.0"
    id("com.davils.kreate") version "3.0.0"
    // Kover, Detekt, kotlinx-benchmark and the publishing plugins can come out.
}

kreate {
    project {
        tests {
            enabled = true

            // Keeps src/test running as the unit suite while you move files at your own pace.
            legacyTestSourceSet = LegacyTestPolicy.ALIAS

            suites {
                named("unitTest") {
                    dependencies {
                        // Moved off `testImplementation`, which no longer feeds the tests.
                        implementation("org.junit.jupiter:junit-jupiter:6.1.3")
                    }
                }
            }
        }
    }
}
```

### Breaking

- **The conventional `test` source set is not built when `tests { }` is enabled.** Its task is
  disabled and removed from `check`, and its source directories are cleared. A project that does
  nothing else will find its tests silently stop running, which is why
  `legacyTestSourceSet = LegacyTestPolicy.FAIL` exists — it turns that into a build error naming
  the directories to move. `ALIAS` keeps an unmoved tree running, and `KEEP` restores the previous
  behaviour entirely.
- **`testImplementation` no longer feeds the tests that `check` runs.** A suite's dependencies are
  declared on the suite, because its configurations do not exist while the build script is being
  evaluated. See the snippet above.
- **`TestsExtension` gains a `suites` container and several properties.** Additive at the DSL
  level; the binary compatibility dump records the full surface.
- **A plugin Kreate applies has no typed DSL accessor.** A top-level `detekt { }` or
  `kover { }` block in a build script that does not itself apply the plugin no longer compiles.
  Everything Kreate exposes is reachable through `kreate { }`; apply the plugin yourself to get
  its own block back.

### Added

- **Named test suites replace the conventional `test` source set.** A project's fast tests and its
  Testcontainers-backed ones have opposite requirements — the first belong on every build, the
  second have no business running before someone pushes — and one source set forces the slower
  answer onto both, while putting every integration-only dependency on the classpath of every test.
  `kreate { project { tests { } } }` now creates named suites instead: `unitTest` and
  `integrationTest` by default, each with its own source set, dependency configurations and task,
  and as many more as a project registers. `check` runs `unitTest`; `integrationTest` is opt-in and
  ordered after it.

  Every execution setting on `tests { }` is inherited by each suite and can be overridden per
  suite, alongside suite-only settings for tags, system properties, environment, JVM arguments,
  fixture sharing between suites, and — on multiplatform projects — which targets the suite covers.

  A suite's dependencies are declared on the suite rather than in the project's top-level
  `dependencies { }` block, because a suite's configurations do not exist yet while the build
  script runs. Kreate declares nothing of its own there; the one exception is an optional,
  version-configurable Kotest bundle, which is the framework the suite runs on rather than
  something it talks to.

  What happens to the existing `test` source set is a policy: `DISABLE` (the default) disables the
  task and removes it from `check`, `FAIL` errors while sources remain so a migration cannot leave
  tests silently unrun, `ALIAS` runs an unmoved tree as the unit suite so nothing has to move on
  day one, and `KEEP` leaves it alone.

  On multiplatform projects a suite gives `commonUnitTest` plus one source set and task per JVM
  target. Kreate extends the Kotlin hierarchy template to do it: the default template covers the
  `main` and `test` trees only, so `commonUnitTest` would otherwise be created, connected to
  nothing, and reported as unused while the tests in it did not run. Extending the template rather
  than adding a `dependsOn` edge is deliberate — one manual edge makes the Kotlin plugin abandon
  the whole default hierarchy, and `nativeMain` and the rest stop existing without the build
  failing. Only JVM targets can carry a suite, because the Kotlin plugin binds the test binaries of
  Native, JS and Wasm targets to the `test` compilation; naming one fails the build rather than
  producing a source directory nothing compiles.

  Coverage and dependency locking follow the suites. Suite compilations are excluded from the
  coverage denominator — the coverage engine recognises a test compilation by the name `test` and
  nothing else, so a suite's own code would otherwise be measured as production code and the number
  would stay green while describing the wrong thing. Suite classpaths are locked, so an integration
  suite's dependencies reach `gradle.lockfile` and any scan over it.

### Changed

- **Kreate applies the plugins behind the features you enable.** Until now it configured Detekt,
  Kover, kotlinx-benchmark and the two publishing plugins and refused to run unless the consumer
  had applied them, on the grounds that it kept their versions out of Kreate's release cycle. What
  that produced in practice was the same six plugins repeated in every repository, each with a
  version to keep in step, to reach features already spelled out one block below in `kreate { }`.
  Enabling a feature is the decision; applying its plugin is bookkeeping.

  A build script now needs the Kotlin plugin and Kreate, and nothing else. Kotlin stays the
  consumer's to apply deliberately: which one a project uses is the shape of the project rather
  than a Kreate feature, and its version governs the language the sources are written in.

  Applying is idempotent, so the escape hatch is unchanged in substance — declare
  `id("dev.detekt") version "..."` and that version participates in buildscript classpath
  resolution exactly as before, with Kreate's own application becoming a no-op. Doing so is also
  the way to reach a plugin's own DSL block: Gradle only generates the accessor for
  `detekt { }` when the plugin was applied in the `plugins { }` block, and Kreate applies it too
  late for that. Everything Kreate exposes stays available either way.

  Coverage aggregation applies Kover to each project it aggregates rather than reporting the ones
  that lack it. Naming a project in `aggregate { }` means its coverage is counted, and a project
  cannot contribute any without the plugin.

  kotlinx-benchmark moves from `compileOnly` to a runtime dependency of the plugin as a result. It
  is published to the Gradle Plugin Portal only, which a build resolving its buildscript classpath
  through an internal mirror has to account for.

### Documentation

- **New topic: Plugins Kreate applies.** What is applied and when, why the Kotlin plugin is the
  exception, how to keep control of a version, and the one behavioural consequence — a plugin
  Kreate applies has no typed DSL accessor in your build script, because Gradle generates those
  from the `plugins { }` block before the script runs.
- **New topic: Testing troubleshooting.** Every error the test suites can produce, its cause and
  its fix, plus the outcomes that look wrong and are not — `:test` reporting `NO-SOURCE`, a
  `SKIPPED` `jvmTest` still in the task graph, a suite task that succeeds having discovered
  nothing.
- **Rewritten: the testing topics.** The overview stated that testing was enabled by default while
  the text below said the opposite, and the multiplatform topic still told readers to write tests
  in `jvmTest/kotlin`. Both are now accurate and suite-aware, alongside substantially expanded
  topics for the suites themselves, migration, Kotest, the configuration reference and worked
  examples.
- `Testing-Multiplatfrom.md` is renamed to `Testing-Multiplatform.md`.
- Corrected in passing: `Getting-Started.md` listed `project.tests.enabled` as defaulting to
  `true`; the Trivy licence scan topic recommended `./gradlew dependencies --write-locks`, which
  records only the configurations that one invocation happens to resolve and produces a lock file
  that looks complete and is not.

## 2.3.1

### Fixed

- **`kreateResolveAndLockAll` failed on an Android classpath that consumes another project.** The
  task asked each locked configuration for its files. A lock file records module versions, which
  are settled when the dependency graph resolves; choosing an artifact for each of them is a second
  step locking never looks at. Asking for it anyway made the task fail wherever artifact selection
  is ambiguous — `androidCompileClasspath` reaching another project in the same build, because the
  Android library plugin publishes several artifact variants under one set of attributes and a
  request naming no `artifactType` cannot choose between them. The Android plugin resolves such a
  classpath through an artifact view for exactly that reason. The task now resolves the graph and
  nothing more, which is both what locking records and what every classpath can answer.

  A single-module Android project never hit this: the ambiguity needs a `project(...)` dependency
  on the Android classpath. A multi-module Kotlin Multiplatform build with an Android target hits
  it on the first run, and `verify:lockfiles` in the shared Kotlin pipeline runs that exact command
  on every pipeline.

## 2.3.0

### Fixed

- **The JVM toolchain was not pinned on Kotlin Multiplatform projects.** `platform { javaVersion }`
  set the toolchain from `initializeJvmCompiler`, which only runs under the Kotlin JVM plugin. A
  multiplatform build read the property for `sourceCompatibility` and then compiled against
  whichever JDK happened to be running Gradle, so the artifact declared one Java version and was
  built against another. Nothing reported it: the build is green on a machine whose JDK is new
  enough, and the first symptom is a consumer on the declared version hitting a `NoSuchMethodError`
  for something the newer JDK had. `Thread.getId()` against `Thread.threadId()` is the shape of it —
  deprecated on 21, absent on 17, and neither fact visible from the build that produced the class
  file. The multiplatform path now pins the toolchain exactly as the JVM path does.
- **`javaVersion` failed a multiplatform project that has no JVM or Android target.** The Java
  compatibility settings were applied with `configure<JavaPluginExtension>`, which throws when no
  Java plugin is applied — and nothing applies one for a project targeting only native or Wasm. The
  extension is now configured when it exists and skipped when it does not; the toolchain is pinned
  on the Kotlin extension either way, which every target arrangement has.
- **Dependency locking locked nothing on Kotlin Multiplatform projects.** `lockedClasspaths`
  defaults to `compileClasspath` and `runtimeClasspath`, and the multiplatform plugin registers
  neither: a classpath is named after its target, `jvmRuntimeClasspath` and `wasmJsCompileClasspath`
  and so on. Locking matched no configuration, `kreateResolveAndLockAll` resolved nothing, and any
  `gradle.lockfile` already in the repository was never rewritten — so it kept naming
  `compileClasspath` and kept looking like a lock file, to a reader and to the Trivy scan that reads
  it. The per-target names are now derived from the declared targets and locked in addition to
  whatever `lockedClasspaths` names, so a multiplatform project needs no configuration of its own. A
  derived name that turns out not to exist is harmless; locking matches by name and never matches
  it.

  **If you are converting a project to multiplatform, delete `gradle.lockfile` and regenerate it**,
  then check that the classpaths in it are the ones your targets are named after. The stale file is
  not overwritten by anything that would tell you it was wrong.
- **`check` analysed nothing on Kotlin Multiplatform projects.** Detekt's plugin points `check` at
  the aggregate `detekt` task. Under the Kotlin JVM plugin that task reads `src/main/kotlin` and
  `src/test/kotlin` and the arrangement is correct; under the multiplatform plugin every file
  belongs to a source set and the aggregate is left with no sources at all. It then succeeded
  without reading a line, which is the worst way for a quality gate to fail: static analysis stops
  happening and the build stays green. Kreate now also points `check` at Detekt's per-source-set
  tasks, one per source set, so every file is analysed exactly once. On a project that has no such
  tasks the set is empty and nothing changes.

  The per-*compilation* tasks — `detektMainJvm` and the rest — are deliberately not wired in. They
  run with type resolution and so enable rules the source set tasks cannot evaluate, which is a
  decision about your rule set rather than about where analysis runs, and they overlap: `commonMain`
  belongs to every target's main compilation. Add them yourself if you want them.
- **Detekt reported findings in generated code.** Anything a generator writes below the build
  directory still lands on a real source set — KSP puts test launchers there, and Kreate's own build
  constants generator writes a file to `commonMain`. Detekt read them and reported line length and
  trailing whitespace in code nobody wrote and nobody can fix; one KSP-generated test launcher was
  worth a hundred findings on its own. The build directory is now excluded from every Detekt task.

### Changed

- **Each Detekt task writes its reports into a directory named after itself.** The configured
  `outputLocation` decides the file name and the parent directory, and the task name is inserted
  between them, so `reports/detekt/report.md` becomes
  `reports/detekt/detektJvmMainSourceSet/report.md`.

  One shared path was accurate while there was one task to use it. A multiplatform project has a
  dozen, and pointing all of them at one file makes them overlapping task outputs: they overwrite
  each other in whatever order they happened to run, and the surviving report describes one source
  set while appearing to describe the project. Collecting reports by extension still works and CI
  archiving `**/build/reports/detekt/` still picks up all of them; what changes is that a finding
  can be traced back to the source set it was found in.

## 2.2.0

### Added

- **`gitlabPackageRegistry()` for resolving dependencies.** GitLab's Maven endpoint rejects the
  username and password pair Gradle sends by default; it wants a token in a header whose name
  depends on which kind of token it is, and the wrong combination produces a `401` that explains
  nothing. The helper assembles the working one: the pipeline's `CI_JOB_TOKEN` as `Job-Token` where
  it exists, otherwise a personal token from the `gitlabToken` Gradle property or `GITLAB_TOKEN`
  as `Private-Token` — the property first, so the credential can live in
  `~/.gradle/gradle.properties` rather than in the repository. Repository name, property and
  variable names, header and content filtering are all configurable, and it works from a settings
  file as well as a build script. Nothing about it is specific to any one GitLab instance.
- **Per-platform publishing for JNI libraries**. `jni { packaging { publishing { } } }` publishes
  the native libraries as one artifact per platform — `com.example:mylib-linux-x64` next to
  `com.example:mylib` — instead of bundling them into the main JAR. A JNI library built on one
  machine can only contain that machine's binary, and the usual answer, a fat JAR assembled from a
  matrix over every operating system, needs a runner for each of them. Where those do not exist,
  this publishes what the infrastructure can build and adds platforms later without any consumer
  having to change anything.

  `platforms` is the selection for a release, not a promise about every version to come, so
  publishing a subset is an ordinary state rather than a warning. The one thing that fails is
  selecting a platform with no binary anywhere: `kreateJniVerifyPlatforms` reports it by name,
  because that gap is always an accident and would otherwise upload cleanly and surface as an
  `UnsatisfiedLinkError` in a consumer's process. `stagingDirectory` takes binaries built
  elsewhere, and a staged binary wins over a locally built one for the same platform.

  Enabling it moves the natives out of the main JAR entirely, so no consumer silently receives
  whichever platform the library happened to be built on. Existing builds are untouched: without
  the new block, `packaging` behaves exactly as before.
- **The generated loader names the missing coordinate.** With per-platform artifacts the usual
  cause of a failed load is a dependency the consumer did not declare, so the message now prints
  the exact `runtimeOnly(...)` line and lists the platforms that version shipped — which separates
  "you forgot the dependency" from "this version does not have that platform".
- **Code coverage**. `kreate { project { coverage { enabled = true } } }` configures
  [Kover](https://github.com/Kotlin/kotlinx-kover) — source set selection, instrumentation control,
  report filters, all four report formats, and a verification gate wired into `check`. It closes the
  last gap in the quality chain: Detekt says the code looks right and Trivy says it is safe to ship,
  but nothing said whether the code is ever executed. Kover is configured, not applied, so its
  version stays with the consumer; enabling the integration without the plugin fails with a message
  saying what to add rather than silently measuring nothing.

  The verification bounds deliberately have **no defaults**. A threshold picked before the first
  measurement is either too high, so the first thing anyone does is lower it, or too low, so it can
  never fail — and a gate that cannot fail is indistinguishable from a working one until the day it
  should have caught something. An unset bound registers no rule at all rather than a rule demanding
  zero coverage, and a named rule that declares no bounds is rejected for the same reason.
- **Named coverage rules**. `coverage { verify { rules { create("...") { ... } } } }` covers what a
  single minimum percentage cannot: several bounds under one heading, a per-class floor alongside a
  per-application one, and absolute counts. `maxBound(500, CoverageUnit.LINE,
  Aggregation.MISSED_COUNT)` caps how much untested code may exist at all — a limit a percentage
  cannot express, because at a fixed 80% a codebase that doubles in size doubles its untested code
  while the number on the badge never moves. Rules are named because the name is what the failure
  message shows.
- **Coverage aggregation**. `coverage { aggregate { enabled = true } }` merges the coverage of
  subprojects into one report, so the gate answers for the product rather than for whichever module
  happens to be best tested. Kover's own `merge { }` applies its plugin to the projects it
  aggregates; Kreate wires them through the `kover` configuration instead and reports the ones
  missing the plugin by path, because injecting a plugin into a project whose build script never
  mentions it is the behaviour this plugin exists to avoid.
- **Coverage of Kreate's own build**. The new `kreate.coverage-conventions` build-logic plugin
  measures the plugin itself, with a ratcheted line coverage bound set from a real measurement. That
  figure understates reality and the documentation says so: the functional suite drives Gradle
  through TestKit, which runs builds in a separate daemon process, and Kover instruments the test
  JVM rather than the process it starts.

## 2.1.1

### Fixed

- **`kreateApiCheck` failed on Windows for an interface that had not changed**. Git rewrites text
  files to CRLF when it checks them out on Windows, which is the default on the Windows CI
  images, while the dump Kreate renders always ends its lines with a line feed. The task compared
  the two as raw strings, so every Windows run of a project with a checked-in `.api` file failed.
  The report made the cause hard to see rather than obvious: the diff splits on line boundaries,
  which treats `\r\n` and `\n` alike, so it found no differing line and printed a bare context
  count with nothing underneath it. The checked-in file is now read with its line endings
  normalised, and a real interface change is still reported line by line. The test that pins the
  dump format to the `binary-compatibility-validator` plugin's output compared the same two
  values and failed for the same reason; it reads the dump the same way now.

## 2.1.0

### Added

- **Binary compatibility validation**. `kreate { project { apiValidation { enabled = true } } }`
  registers `kreateApiDump` and `kreateApiCheck`. The dump records every public and protected
  declaration of the compiled classes; the check runs as part of `check` and fails with the
  differing lines and the command to regenerate the file. Kreate reads the bytecode itself with
  ASM, so nothing else has to be applied to the consumer's build, and the file format is the one
  the `binary-compatibility-validator` plugin writes — an existing `api/*.api` file carries over
  unchanged, its line endings normalised on read so a Windows checkout that Git handed out with
  CRLF does not read as an interface change. A test asserts that byte for byte against a dump
  the plugin produced.
  Kotlin `internal` declarations are excluded via the class metadata, along with the default
  argument bridges that would otherwise outlive them, and so is compiler plumbing such as
  `access$` accessors and marker-only constructors. Declarations can also be hidden with an
  annotation of your own through `nonPublicMarkers`, or excluded by package or class name.
- **Dependency locking**. `kreate { project { dependencyLocking { enabled = true } } }` activates
  locking and registers `kreateResolveAndLockAll`, which resolves every locked classpath in one
  invocation. `--write-locks` records only the configurations a build actually resolves, so
  running it against an arbitrary task writes a lock file that looks complete and is not; the
  Trivy scans read those files, which is where an incomplete one does real damage. The default
  locks `compileClasspath` and `runtimeClasspath` rather than everything, because locking the
  build tools too makes a vulnerability scan report CVEs in a documentation tool's XML parser as
  though they were vulnerabilities in the published artifact — 2 of 103 entries were shipped
  dependencies in the measurement behind that default.
- **kotlinx-benchmark integration**. `kreate { project { benchmark { enabled = true } } }` builds
    the `benchmarks` source set, associates it with `main` so the benchmarks reach its `internal`
    declarations and inherit its dependencies, adds `kotlinx-benchmark-runtime`, and applies the
    `allopen` compiler plugin for `org.openjdk.jmh.annotations.State` — a benchmark class that is
    final fails inside JMH with a message that never mentions `allopen`. Measurement profiles are
    configured through `profiles { }` with defaults chosen for reproducibility, including a fixed
    fork count. Kreate configures the kotlinx-benchmark plugin but does not apply it, and depends
    on it `compileOnly` so a 0.4.x artifact never reaches a consumer's buildscript classpath;
    enabling the feature without the plugin fails with an explanation rather than a
    `NoClassDefFoundError`.
- **Benchmark regression gate**. `kreateBenchmarkBaseline` records a committed baseline and
  `kreateBenchmarkCheck` fails the build when a benchmark got measurably slower. The comparison
  knows that `thrpt` is better when higher and `avgt` better when lower, matches on `@Param`
  values, refuses to compare scores recorded in a different mode or unit, and treats a benchmark
  that vanished from the run as a failure — deleting one is otherwise the simplest way to make a
  regression disappear. A regression counts only when it also exceeds the two measurement errors
  combined; without that test the gate fires on ordinary run-to-run variance and is switched off
  within a week. Every run writes a Markdown comparison, passing or failing.
- **`kreateBenchmarkReport`**. kotlinx-benchmark writes its report to a directory named after
  the time of the run, which no task can declare as an output: nothing downstream can depend on
  it, nothing can be up to date against it, and the directory gains an entry per run. This task
  republishes the newest run at a fixed path, which is what makes the gate an ordinary cacheable
  task with declared inputs.
- **A canonical baseline format**. The report JMH writes carries the JVM path, the full argument
  list and a percentile table. The baseline holds the six fields the comparison reads, so a
  committed file does not contain one developer's absolute paths and a diff shows the scores.

### Changed

- **Lock files are no longer ignored by Git**. `*.lockfile` was in `.gitignore`, which is why the
  repository had none. Gradle writes "This file is expected to be part of source control" into
  every lock file it generates, and a lock file that cannot be committed locks nothing.
- **The Trivy workflow writes its locks with `kreateResolveAndLockAll`** rather than
  `:example:dependencies --write-locks`, which did not resolve every locked classpath.
- **The example project uses both new features** instead of the hand-written locking block it
  carried before, and its API dump is checked in CI.
- **The example project benchmarks itself**, with a deliberately wide threshold: it proves the
  pipeline is wired up, not that the machine is fast.
- **A `Benchmark` workflow** runs the gate on a schedule and on demand rather than on every push.
  Shared runners are too noisy for a per-pull-request gate, and the workflow says so.

## 2.0.1

### Fixed

- **GitLab publishing produced no artifacts**. `configureGitlab` registered the repository and
  then configured POM metadata through `publications.withType<MavenPublication>()`, but nothing
  ever created a publication. `publish` is a lifecycle task, so with no
  `PublishToMavenRepository` to depend on it reported `UP-TO-DATE` and the build passed —
  green pipeline, empty registry. Kreate now registers a `maven` publication from the
  project's `java` or `javaPlatform` component. A project that already declares a publication
  of its own, including the one the Maven Central plugin creates, is left untouched.
- **GitLab credentials could not authenticate**. The repository paired `PasswordCredentials`
  with `HttpHeaderAuthentication`, which accepts `HttpHeaderCredentials` and nothing else.
  This never surfaced because the defect above meant the repository was never used; with
  publishing fixed it would have failed every upload. The job token is now passed as
  `HttpHeaderCredentials` under the `Job-Token` header, as GitLab documents.
- **Incomplete registry coordinates failed late and unreadably**. A missing project id or API
  URL was interpolated into the URL as the literal `null`, and the build failed somewhere in
  the transport layer. Both are now validated up front, naming the variables that are unset.
- **Publications were missing outside CI**. The whole GitLab block returned early when no job
  token was present, so a local `publishToMavenLocal` had nothing to publish either. Only the
  remote repository now depends on the token; the publication is always registered.

### Added

- **Sources JAR for published libraries**. Projects with the `java` plugin get `withSourcesJar()`
  when GitLab publishing is enabled. A `java-platform` is skipped — a BOM has no sources.
- **Functional tests for publishing**. Four TestKit tests assert on the task graph rather than
  the exit code, which is what the original defect required: the old build succeeded.

## 2.0.0

### Added

- **JNI header generation**: The new `kreateJniHeaders` task reads the compiled classes, finds every
  method with the `ACC_NATIVE` flag, and emits the exact C declarations the JVM will look up —
  correct mangling, correct types, and long-form disambiguation for overloads. Kotlin has no
  `javac -h` equivalent, so JNI signatures previously had to be transcribed by hand, where a single
  wrong character compiled cleanly on both sides and failed at runtime with `UnsatisfiedLinkError`.
  Enabled by default via `jni { headers { } }`.
- **Native packaging**: `jni { packaging { } }` places the built shared library into the JAR under
  `natives/<os>-<arch>/` and generates a `KreateNativeLoader` object into your sources. The loader
  tries `System.loadLibrary` first and falls back to extracting the packaged copy, so a published
  artifact works without the consumer configuring `java.library.path`.
- **JNI toolchain configuration**: `buildType`, `cmakeExecutable`, and `generator` are now
  configurable rather than fixed.
- **`kreateJniConfigure`**: The CMake configure step is a task of its own, so an ordinary C++ edit
  no longer re-runs the generator.
- **`KreateTasks`**: Every task name the plugin registers is declared in one place and documented.
- **Test suite**: 77 tests where there were none — unit tests for the mangling, naming, version and
  toolchain resolution logic, and TestKit functional tests that drive real Gradle builds, including
  the native pipeline end to end.
- **Gradle compatibility matrix**: The functional suite runs against the declared minimum Gradle
  version and the current one, so the supported range is verified rather than asserted.
- **Binary compatibility validation**: The public DSL is covered by a checked-in API dump; a change
  to any public declaration fails the build until it is recorded.
- **CI**: Workflows for a three-platform, three-JDK build matrix, Detekt with SARIF upload, Trivy
  scanning with SBOM generation, and a reproducible-build check. All actions are pinned to commit
  SHAs and every job declares minimal permissions.
- **Repository hygiene**: `SECURITY.md`, `CODEOWNERS`, and pull request and issue templates.

### Fixed

- **JNI: stale shared libraries**. `kreateJniBuild` declared outputs but no relevant inputs, so
  Gradle considered it up to date indefinitely — edits to C++ sources produced no rebuild and the
  JVM kept loading the previous binary while the build reported success. All native sources,
  generated headers, and the CMake cache are now declared inputs.
- **JNI: unrecoverable CMake cache errors**. The CMake build directory lived inside the source tree,
  so it travelled with the sources. Renaming, moving, or checking the project out at a different
  path produced `CMake Error: The current CMakeCache.txt directory ... is different ...`, which
  `gradle clean` could not repair because it never reached in there. Build output now lives under
  `build/jni/<os>-<arch>/`, and the absolute paths CMake binds to are a declared task input, so a
  relocated project reconfigures automatically.
- **JNI: wrong JDK**. `find_package(JNI)` resolved against whatever JDK the machine defaulted to
  rather than the Gradle toolchain, silently compiling native code against different headers than
  the Kotlin code targeted. The toolchain JDK is now passed to CMake explicitly.
- **JNI: CMake configure failed on Windows**. Paths were handed to CMake with native
  backslashes. A backslash is an escape character in the CMake language, so `FindJNI` re-parsed
  `-DJAVA_HOME=C:\hostedtoolcache\...` as escape sequences and aborted with
  `Invalid character escape '\h'`. Every path passed to CMake now uses forward slashes, which
  are valid on all platforms.
- **JNI: artifacts missing on Windows and macOS**. Multi-configuration generators append the
  configuration name to the output path, so the library landed in `lib/Release/` while
  `java.library.path` pointed at `lib/`. The per-configuration output directories are now pinned.
- **JNI: new source files ignored**. The generated `CMakeLists.txt` globbed without
  `CONFIGURE_DEPENDS`, so a source file added after the first configure was never compiled.
- **JNI: swallowed build failures**. Only the exception message survived a failed CMake invocation.
  The full command, working directory, `JAVA_HOME`, and complete compiler output are now included.
- **JNI in multiplatform projects**: the native build was hooked into every Kotlin compilation task,
  including Kotlin/Native and Kotlin/JS targets, contradicting the documented behaviour. It is now
  wired only where the library is actually needed.
- **Overlapping task inputs and outputs**: `InitializeCppProject` declared the parent directory as
  an input and a directory inside it as an output, making its up-to-date check meaningless.
- **Configuration-time side effects**: directories were created while the build was being
  configured, which did not happen at all on a configuration cache hit.
- **Eager task realization**: `executeTaskBeforeCompile` called `.get()` on a `TaskProvider` and
  `tasks.contains(...)`, defeating configuration avoidance.
- **C-interop: stale native libraries**. `kreateCInteropCompile` declared outputs but no source
  inputs, so an edited Rust or C++ file produced no rebuild — the same defect as the JNI build task.
  The native sources are now declared inputs.
- **C-interop: overlapping task inputs and outputs**. Every task in the pipeline declared the
  native project directory as an input while writing its output into that same directory, which
  made their up-to-date checks meaningless. The directories are now internal and each task
  declares what it actually reads.
- **C-interop: swallowed build failures**. `CompileNative` and `CompileRust` caught every
  exception and replaced it with a generic message, discarding the Cargo or compiler diagnostic
  entirely. Both now use the shared process runner, which attaches the full command, working
  directory, and output to the failure.
- **C-interop: `ConfigureCargo` could never regenerate**. After the input/output overlap was
  removed it had no inputs at all, which would have left an existing project pinned to the
  manifest template of the Kreate version that first generated it. The template is now a declared
  input.
- **Executable resolution**: CMake, Cargo, and Trivy were each resolved by separate logic that
  searched conventional install directories on macOS only. A single resolver now searches the
  `PATH` first — including Windows executable extensions — then the conventional locations, on
  every platform.

- **Example: the vulnerability scan covered the wrong dependencies**. The example locked every
  resolvable configuration, so its lock file described the Kotlin compiler classpath, Dokka's
  HTML generator and Detekt's rule set plugins alongside the two dependencies it actually ships —
  2 shipped entries out of 103. The scan consequently reported CVEs in a documentation tool's XML
  parser as findings against the project. Locking is now restricted to the compile and runtime
  classpaths, and the Trivy documentation explains why.

### Changed

- **Task names are consistent.** The 1.x names followed three conventions at once. All tasks now use
  the `kreate` prefix, the feature, and the action, in camel case:

  | 1.x                             | 2.0.0                          |
  |---------------------------------|--------------------------------|
  | `kreate-jni-initialize`         | `kreateJniInitialize`          |
  | `kreate-jni-build`              | `kreateJniBuild`               |
  | `kreate-c-interop-initialize`   | `kreateCInteropInitialize`     |
  | `kreate-c-interop-dependencies` | `kreateCInteropDependencies`   |
  | `kreate-c-interop-configure`    | `kreateCInteropConfigure`      |
  | `kreate-c-interop-script`       | `kreateCInteropScript`         |
  | `kreate-c-interop-compile`      | `kreateCInteropCompile`        |
  | `kreate-c-interop-definitions`  | `kreateCInteropDefinitions`    |
  | `kreate-build-constants`        | `kreateBuildConstants`         |
  | `trivyScan`                     | `kreateTrivyScan`              |
  | `trivySecretScan`               | `kreateTrivySecretScan`        |
  | `trivyLicenseScan`              | `kreateTrivyLicenseScan`       |
  | `trivyVulnerabilityScan`        | `kreateTrivyVulnerabilityScan` |

- **Repositories are no longer injected.** The plugin added Maven Central, the Gradle Plugin Portal,
  and Google to every project it was applied to. In a build resolving through an internal mirror
  that is at best a warning under `repositoriesMode`, and at worst a silent bypass of the mirror.
  Now opt-in via `project { applyDefaultRepositories = true }`.
- **The serialization plugin is no longer applied unconditionally.** A compiler plugin participates
  in every compilation; projects that never serialize anything were paying for it. Now opt-in via
  `project { applySerializationPlugin = true }`.
- **The JNI pipeline runs after Kotlin compilation.** Headers are derived from compiled `external`
  declarations, so the previous ordering made generating them impossible. It also keeps a native
  build off the critical path of every Kotlin compile; test, run, and packaging tasks depend on the
  library instead.
- **Actionable failure messages.** Missing prerequisite plugins now raise a `GradleException` naming
  the project, the `plugins { }` block to add, and how to disable the integration instead.
- **The version fallback is logged.** Falling back to `1.0.0` when neither the CI environment
  variable nor the project property yields a version is now a warning; a release accidentally
  published as `1.0.0` cannot be withdrawn from a public repository.
- **`java.library.path` is contributed lazily and additively** through a Gradle argument provider,
  rather than by rewriting `jvmArgs` at configuration time — which previously discarded any library
  path the build had configured for its own reasons.
- **The plugin compiles against Kotlin 2.4.0 and Java 17**, the versions embedded in the minimum
  supported Gradle. A plugin built against a newer API fails on the consumer's machine at runtime
  rather than in its own build.
- **Reproducible archives**: pinned timestamps and file order, verified in CI.
- **Documentation rewritten**, including new topics on header generation, native packaging, JNI
  troubleshooting, CI integration, compatibility, and a complete task reference.

### Removed

- **`Process` interface and `Executable` base class.** `Executable` extended `Exec` while also
  declaring an `execute()` task action, giving it two competing actions. It was never used; the
  interface forced every task into a `@TaskAction override fun execute()` shape that bought nothing,
  since Gradle discovers task actions through the annotation.
- **Internal helpers from the public API**: `initializeJni`, `initializeCInterop`, and
  `getProjectVersion` are now `internal`.

### Build

- Gradle 9.7.0, Detekt 2.0.0-alpha.6.
- `buildSrc` replaced by a `build-logic` included build with three convention plugins.
- Strict plugin validation (`failOnWarning`, `enableStricterValidation`) and
  `allWarningsAsErrors` for the plugin's own sources.
- Dependabot now covers the `kreate-plugin` and `build-logic` builds, which as separate Gradle
  builds were never updated before.

## 1.3.1

### Added
- **JNI Library Runtime Paths**: Added `libraryRuntimePaths` option to the JNI configuration block. This allows specifying additional directories to be included in `java.library.path` at runtime, enabling the JVM to resolve external shared libraries that are not part of the primary JNI build.

### Fixed
- **JNI Library Path Merging**: Improved how `java.library.path` is configured for tests and execution tasks. It now correctly merges the default native build output directory with any user-specified runtime paths, preventing issues where external libraries were not correctly resolved.
- **Native Build Error Reporting**: Enhanced the `kreate-jni-build` task to provide more detailed error messages when CMake builds fail, including the underlying cause of the failure.

## 1.3.0

### Added
- **C and C++ Native Interop**: Extended Kotlin Multiplatform C-interop to support C and C++ as first-class native languages alongside Rust. A new `language` option in the `cInterop` block selects the pipeline: `NativeLanguage.RUST` (default) keeps the Cargo/`cbindgen` flow, while `NativeLanguage.C` and `NativeLanguage.CPP` scaffold and build a CMake static-library project that is bridged through a hand-written C header.
- **Multiple JNI Include Paths**: Added a `libraryIncludePaths` option to the JNI configuration block, allowing multiple C++ library include directories to be specified. Each configured path is passed to the compiler via the generated `CMakeLists.txt`, making it easier to depend on multiple external libraries located in different directories.
- **JNI for Multiplatform JVM Targets**: Extended JNI support to Kotlin Multiplatform projects. Native integration can now be configured via `platform.jvm.jni` and is wired into the JVM target's compilation, test, and run tasks without affecting other platform targets.

### Changed
- **C-Interop Pipeline Refactoring**: Internal reorganization of the C-interop initialization logic to support multiple native backends (Cargo for Rust, CMake for C/C++).
- **Task Registration Strategy**: Refined how native tasks are wired into the Kotlin compilation lifecycle to ensure consistent behavior across JVM and Multiplatform projects.

### Fixed
- **JNI Library Path Resolution**: Fixed issues where native libraries were not correctly resolved during tests in Multiplatform projects by ensuring the JVM target's runtime classpath is properly updated.

## 1.2.5

### Changed
- **Task Registration Refactoring**: Replaced property delegates with direct task registrations in JNI and C-Interop initializer classes to optimize configuration time.
- **Dependency Updates**:
  - Updated Kotlin to **2.4.0**.
  - Updated Gradle Wrapper to **9.6.0**.
  - Updated Detekt Gradle plugin.

### Fixed
- **Code Quality**: Cleaned up unused imports in platform-specific initializer classes.

## 1.2.4

### Added
- **Standalone Trivy Module**: Introduced a dedicated `TrivyModule` that operates independently of platform-specific modules (JVM/KMP), allowing security scans to be performed on any project type.

### Changed
- **Trivy DSL Relocation**: Moved the `trivy { }` configuration block from `kreate.project.trivy` to the top-level `kreate.trivy` scope to support platform-agnostic usage.
- **Example Project**: Updated the example `build.gradle.kts` to reflect the new independent Trivy configuration.

### Fixed
- **Module Decoupling**: Resolved the dependency of Trivy features on the `ProjectModule` lifecycle, ensuring security tasks are initialized correctly regardless of other module applications.

## 1.2.3

### Added
- **KDoc Completion**: Completed the KDoc documentation for the `Project.kt` configuration file, ensuring compliance with strict professional standards for all project identity, organization, and legal constants.

### Changed
- **Minimum Java Version**: Updated the minimum required Java version for the plugin and example projects to **Java 17**.
- **Documentation Update**: Synchronized all documentation (README, Getting Started, Platform guides) to reflect Java 17 as the new minimum requirement.

## 1.2.2

### Added
- **Detekt Report Specialization**: Introduced specialized report specifications for HTML, Markdown, Checkstyle, and SARIF formats.
- **Detekt Defaults**: HTML and Markdown reports are now enabled by default (`required = true`).

### Changed
- **Trivy Dependency Locking**: Refactored Trivy integration to require Gradle lockfiles for dependency scanning, removing the `disableDependencyLocking` option to ensure more reliable security audits.
- **Detekt Report Paths**: Standardized default output locations for all Detekt report types under `build/reports/detekt/`.

### Fixed
- **Code Quality**: Removed unused imports in `Initializer.kt` and cleaned up internal configuration logic.
- **Documentation**: Fixed incorrect project group assignments in documentation and updated KDoc to reflect new report specifications.

## 1.2.1

### Added
- **Trivy Configuration**: Added `disableDependencyLocking` property to `TrivyExtension` to allow manual management of Gradle lockfiles.

### Fixed
- **Trivy Initialization**: Fixed a `ConcurrentModificationException` and resolution strategy errors by ensuring dependency locking is only activated for unresolved configurations.

## 1.2.0

### Added
- **Trivy Security Integration**: Integrated [Trivy](https://trivy.dev/) for automated security and compliance scanning.
  - **Vulnerability Scanning**: Automatically scan project dependencies (via lockfiles) for known CVEs.
  - **License Compliance**: Verify dependency licenses against forbidden or restricted lists to ensure legal compliance.
  - **Secret Detection**: Scan source files, configuration files, and environment files for hardcoded secrets and credentials.
- **Detekt Integration**: Integrated [Detekt](https://detekt.dev/) for automated static code analysis to enforce clean code architecture and design patterns.
- **Unified Security & Quality DSL**: New `trivy { }` and `detekt { }` configuration blocks to easily manage security and code quality settings.
- **Optimized Execution**: Trivy scans are optimized to run in a single aggregate process per project, significantly reducing build times compared to file-by-file scanning.
- **Lifecycle Aggregation**: Added a global `trivyScan` task that serves as a single entry point for all enabled security checks.

### Changed
- **Plugin Application (Breaking Change)**: To resolve lifecycle ordering issues, especially in Kotlin Multiplatform projects, `kreate` no longer automatically applies `maven-publish`, `detekt`, or the Vanniktech Maven Publish plugin. These must now be applied manually in the `plugins { }` block.
- **KDoc Standards**: All new components follow strict professional KDoc guidelines, including mandatory `@param`, `@return`, and `@since` tags.
- **Task Logging**: Improved console output for security findings with better formatting and clear error messages.

### Fixed
- **Publishing Lifecycle**: Fixed a critical bug where Maven and GitLab publication settings were not correctly initialized in Kotlin Multiplatform projects because the required plugins were applied too late by the framework.

## 1.1.1

### Changed
- **Task Naming Convention**: Standardized all Gradle tasks to use a consistent `kreate-<module>-<task>` prefix (e.g., `kreate-jni-build`, `kreate-c-interop-compile`).
- **Task Organization**: Organized plugin tasks into specific Gradle groups (`kreate c-interoperation`, `kreate jni`, `kreate build-constants`) for better visibility and navigation.

## 1.1.0

### Added
- **JNI Support**: Added comprehensive support for Java Native Interface (JNI) in JVM modules.
  - **Automated C++ Integration**: Seamlessly bridge C/C++ libraries with JVM projects using CMake.
  - **Project Scaffolding**: Built-in task to initialize new CMake-based C++ projects for JNI.
  - **Automated Build Pipeline**: Native builds are automatically hooked into the Kotlin compilation process.
  - **Runtime Configuration**: Automatic configuration of `java.library.path` for tests and execution tasks to resolve native libraries.
- **Improved Platform DSL**: Added `jvm` configuration block to the platform DSL for better organization of JVM-specific settings.

### Changed
- **Naming Convention**: Standardized internal naming resolution for native features (JNI, C-Interop) to ensure compatibility across different platforms and toolchains.
- **Documentation**: Updated KDoc across all new JNI components to follow strict professional standards.

## 1.0.1

### Added
- **KDoc Documentation**: Added comprehensive KDoc documentation across the entire project for improved clarity and professionalism.
- **Project Configuration**: Added `.gitignore` and copyright configuration files for project management.
- **Dependency Management**: Added Dependabot configuration for automated Gradle and GitHub Actions updates.
- **C-Interop Docs**: Added detailed documentation and examples for integrating Rust with Kotlin Multiplatform via C-Interop.

### Fixed
- **Versioning**: Corrected Kotlin and KSP versions in `libs.versions.toml` to 2.3.0.
- **Legal**: Updated copyright year to 2026 in multiple files and LICENSE.
- **DSL**: Updated `projectName` parameter to be non-nullable in GitLab and MavenCentral configuration functions for better reliability.
- **Build**: Updated Gradle build commands in documentation to use `--no-daemon`.

### Changed
- **Architecture**: Simplified project and publication configuration by removing the `Davils` object.
- **Docs**: Updated README with more detailed installation and configuration instructions.
- **Build**: Updated various dependencies (Kotest, Gradle Wrapper, GitHub Actions, KSP).

## 1.0.0

### Added

#### Core Architecture & Platform Support
- **Intelligent Platform Detection**: Automatic identification and configuration of `org.jetbrains.kotlin.jvm`, `org.jetbrains.kotlin.multiplatform`, and Android projects.
- **Unified Platform DSL**: Simplified configuration for target Java versions (supporting Java 21+ toolchains).
- **Strict Quality Defaults**:
  - Optional `explicitApi()` mode enforcement.
  - `allWarningsAsErrors` enabled by default for cleaner codebases.
- **Native Multiplatform Support**: Pre-configured targets for Linux (x64), macOS (x64, arm64), and Windows (x64).

#### Rust C-Interop (KMP)
- **Automated Rust Integration**: Seamlessly bridge Rust libraries with Kotlin Multiplatform using `cinterop`.
- **Cargo Toolchain Support**: Automated execution of `cargo build` with cross-compilation support.
- **Project Scaffolding**: Built-in task to initialize new Rust library projects within the Kotlin workspace.
- **Header & Definition Management**: Simplified DSL for `.def` files and C-header synchronization.
- **Multi-Arch Compilation**: Support for major architectures including `x86_64-unknown-linux-gnu` and `aarch64-apple-darwin`.

#### Testing Pipeline
- **Kotest Integration**: Deep integration with Kotest for advanced testing capabilities.
- **Execution Engine**:
  - Configurable parallel test execution (max forks based on CPU availability).
  - Customizable timeouts and failure thresholds.
- **Enhanced Test Logging**: Clear, colorized output for test states (Started, Passed, Skipped, Failed).
- **Reporting**: Automated generation of comprehensive XML and HTML test reports for CI/CD pipelines.

#### Publishing & POM Management
- **Declarative POM DSL**: Easy configuration of metadata including licenses, developers, SCM, and issue management.
- **Registry Support**:
  - **Maven Central**: Streamlined publishing with automatic release and GPG signing.
  - **GitLab Package Registry**: Native support for GitLab CI environments using environment variables (`CI_JOB_TOKEN`, etc.).
- **Security**: Integrated GPG signing for all publications.

#### Documentation & Constants
- **Integrated Dokka Support**: Simplified generation of API documentation via Gradle.
- **Build Constants**: Generate type-safe Kotlin constants from Gradle properties to bridge build-time information into runtime code.

#### Project Management
- **Centralized Versioning**: Global management of project group and version across all modules.
- **Standardized Repositories**: Automatic configuration of Maven Central and Google repositories.

### Changed
- Initial stable release. Transitioned from internal development to a public Gradle plugin.
