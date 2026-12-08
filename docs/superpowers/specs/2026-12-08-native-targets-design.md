# Kotlin/Native Targets: Design

## Intent

The Davils libraries gain the Kotlin/Native targets `linuxX64`, `macosArm64` and `mingwX64`, in the order
kotlin-workflow (done, 1.3.0), Kreate, Kore, then Konfetti, Kollect, knot and klix. klix ships a native command line
binary later, so the whole chain needs these targets. Kreate is the only place a library declares its build, so the
targets, and everything that keeps a native build as strict as a JVM build, go into Kreate first.

Kreate is security first. A native build has a gap a JVM build does not have: the Kotlin/Native compiler downloads
LLVM, the sysroots, libffi and lldb from `download.jetbrains.com` into `~/.konan` by itself, over HTTPS and without
any checksum, past Gradle's dependency verification. Verified on Kotlin 2.4.21: the compiler distribution
`kotlin-native-prebuilt` is resolved through Gradle and verified; the toolchain archives are not, and the
downloader in `kotlin-native-utils` has no checksum support, only `airplaneMode`. The user decided that Kreate
closes this gap.

## Goals

- `kreate { platform { multiplatform { targets { native = setOf(NativeTarget.LINUX_X64, NativeTarget.MACOS_ARM64,
  NativeTarget.MINGW_X64) } } } }` declares the targets, like `jvm`, `js` and `wasmJs` today.
- Every archive of the Kotlin/Native toolchain is resolved by Gradle, so strict dependency verification checks its
  SHA-256. The compiler never downloads anything itself; if it would, the build fails before any compilation.
- One `--write-verification-metadata` run, on any host, records the checksums of the compiler distribution and the
  toolchain for every host the CI uses: macOS on ARM64, Linux on x86_64 and Windows on x86_64. A CI leg on another
  host must not fail strict verification for a missing entry.
- The dependency locks cover the native compilations. Today they would be left unlocked without notice, because the
  locking wiring builds configuration names from the target name, and native compilations use other names.
- API validation records and checks the klib ABI of the native targets on every host, including the targets the
  host cannot build.
- Tests of the native targets run in the existing test suites (`nonJvmTargets`), on the hosts that can run them.

## Non-goals

- `linuxArm64`. Kotlin/Native has no Linux ARM64 host, so the Davils chain dropped the target; `NativeTarget`
  offers only the three targets above. Adding one later is not breaking.
- Native executables, their DSL and their publication; klix needs them later and they get their own design.
- Apple targets other than `macosArm64`, and anything that needs Xcode beyond what the Kotlin plugin uses.
  `remote:internal` entries of `konan.properties`, the Xcode sysroots, are never downloaded; macOS uses its Xcode.
- Changes to the C interoperation feature. It keeps declaring its own targets.
- Legal files inside klibs; Kreate adds them to no klib today, Wasm included.
- Coverage of native code. Kover measures the JVM only; the documentation says so.

## Approaches

For the toolchain, the decision of the user:

1. **Kreate resolves and verifies the toolchain (chosen).** Kreate reads the list of archives from
   `konan.properties` of the verified compiler distribution, resolves them as Gradle dependencies, extracts them
   and lets the compiler find them already installed. Verified by a spike on Kotlin 2.4.21: with the archives
   resolved through an Ivy repository on `download.jetbrains.com`, their SHA-256 land in `verification-metadata.xml`;
   extracted into `<konan data dir>/dependencies` and listed in its `.extracted` file before
   `downloadKotlinNativeDistribution` runs, the compiler downloads nothing, and `linuxX64` and `mingwX64` compile
   and link test binaries on a macOS host.
2. **A documented trust exception.** Leave the downloads as they are and record that HTTPS to JetBrains is trusted.
   Rejected: a tampered archive on the CDN would reach every build and every published klib unseen, and LLVM
   produces every binary.
3. **Let the compiler download, then check the cached archives.** Rejected: the compiler extracts and uses an
   archive in the same step that downloads it, so a check afterwards comes too late.

## Design

### Targets

- `NativeTarget`, a public enum with `LINUX_X64`, `MACOS_ARM64` and `MINGW_X64`, in `com.davils.kreate.platform`.
- `MultiplatformTargetsExtension.native: SetProperty<NativeTarget>`, empty by convention. `declareTargets` calls
  `linuxX64()`, `macosArm64()` and `mingwX64()` for the members of the set, in the same early phase as the other
  targets. `rejectTargets` counts native targets too, so a Kotlin JVM project that asks for them fails as it does
  for the others.
- The default hierarchy of the Kotlin plugin stays, so `nativeMain`, `linuxMain`, `macosMain` and `mingwMain` exist
  for the actuals of a library.

### The verified toolchain

A new feature of the plugin. It is active for every project that has at least one Kotlin/Native target, whether
Kreate or `kotlin { }` declared it, because the gap is the same.

- **The repository.** The consumer declares the repository in its settings, as it already declares Node.js and
  Yarn, so `RepositoriesMode.FAIL_ON_PROJECT_REPOS` keeps working: an exclusive Ivy repository on
  `https://download.jetbrains.com/kotlin/native` for one group of Kreate's choosing. The settings plugin offers a
  helper that declares it with the right layout, in the style of `kreateSettings.localRepository(this)`; the layout
  must serve both `<name>.tar.gz` and `<path>/<name>.tar.gz`, because `konan.properties` places the LLVM archives
  below `resources/llvm/<version>-<host>` (`<name>.default = remote:public:<path>`). A project that has a native
  target but no such repository fails with a message that names the helper.
- **The list.** Kreate reads `konan.properties` from the `kotlin-native-prebuilt` archive that Gradle resolved and
  verified, with the bounded TAR reading of `archive`. For a host it collects `llvmHome.<host>`, `libffiDir.<host>`,
  `dependencies.<host>` and `dependencies.<host>-<target>` for each declared target, resolves the `$name`
  references and maps each archive to its remote path. `remote:internal` entries are skipped. The parsing is a
  domain package without Gradle types and is unit tested against a fixture copied from the 2.4.21 distribution.
- **Resolving.** The archives of the current host resolve through a detached configuration and strict verification.
  When verification metadata is written, Kreate's resolve task also resolves the compiler distribution and the
  toolchain archives of the other two CI hosts, so their checksums are recorded too. The archive format of a host
  follows `konan.properties` and the Kotlin/Native downloader; the builder verifies whether the Windows host uses
  `.zip`, and the ZIP reader of `archive` covers it if so.
- **Configurations.** Named configurations per host rather than a detached one, so the locks and the assurance gate
  see them (builder's call, recorded here).
- **Installing.** A task extracts the verified archives into the dependencies directory of the Kotlin/Native data
  directory with the bounded readers of `archive`, which refuse paths that leave the target, writes the names into
  `.extracted` and records what it installed, with the SHA-256 of each archive, in a marker of its own. It runs
  before `downloadKotlinNativeDistribution`. A directory whose marker does not match the archives is extracted
  again; Kreate never trusts content it did not install.
  Two facts the installer must handle (my calls): the limits of `archive` (512 MB, 65,535 entries) are too small for
  the LLVM archives, whose macOS essentials alone extract to 497 MB and whose Linux and Windows "dev" variants are
  larger, so the toolchain gets limits of its own; and the Linux gcc sysroot holds relative symbolic links with `..`
  that stay inside their directory, so the path check judges where a link resolves to, not the segments of its
  target. `airplaneMode` is overridden as a second guard where the compiler takes it.
- **The data directory.** Kreate uses a Kotlin/Native data directory of its own, so content that the compiler
  downloaded into `~/.konan` without verification is never used. The Kotlin plugin reads the Gradle property
  `kotlin.native.konan.data.dir` (seen in the spike). How Kreate sets it, through the settings plugin or by
  requiring it in `gradle.properties` and checking it, is for the builder to verify; the result must hold for
  every project of a build and in the configuration cache.
- **Failing closed.** A task between `downloadKotlinNativeDistribution` and the first native compilation checks
  that the dependencies directory holds exactly what Kreate installed: no other entry in `.extracted` and no file
  in its download cache. Anything else fails the build and names the archive the compiler fetched itself.

### Locking, API validation and the assurance gate

- `DependencyLockingWiring` takes the dependency configuration names from each compilation instead of building them
  from the target name, so `<target>CompileKlibraries` and the native test compilations are locked.
- `KotlinAbiValidation` keeps the klib dumps of targets the host cannot build, inferred from the others, so a check
  on Linux or Windows passes against a dump recorded on macOS and the reverse.
- The assurance gate (decided by the user): the toolchain configurations are verified by checksum and locked, but
  they are left out of the advisory and the inspection sources, which cannot assess archives without upstream
  identity and would otherwise report a false clean result or an incomplete document. The documentation states
  plainly that vulnerabilities in the toolchain (LLVM, the gcc and glibc sysroot, msys2, libffi, lldb) are not
  tracked. Mapping the archives to upstream identities for real advisory coverage is a non-goal of this design.

### Activation and version (decided by the user)

- The verified toolchain is mandatory for every project with a Kotlin/Native target, however the target was
  declared, and has no opt-out.
- A missing toolchain repository fails when the toolchain is resolved or installed, never while Gradle configures
  the project, so IDE sync and tasks that compile nothing keep working.
- It ships as Kreate 5.8.0. The changelog names the new requirement for projects with native targets.

### Documentation, tests, version

- `Multiplatform-Targets.md` documents `native`, the repository helper, the data directory, the fail-closed check,
  the hosts and that Kover measures only the JVM. A troubleshooting entry names the message of the fail-closed
  check and of a missing repository.
- Unit tests for the targets, the parsing of `konan.properties`, the list per host, the locking names and the
  installer, including an archive whose entries leave the target. Functional tests in TestKit for declaring the
  targets and the fail-closed check; a functional test that downloads the real toolchain is gated by an
  environment variable, as `KREATE_REQUIRE_CMAKE` is today.
- Kreate 5.8.0, with `CHANGELOG.md` entries and `kreate-plugin` and `kreate-settings` API dumps.

## Left to the builder

- The names of the group, the tasks, the settings helper and the marker file, following Kreate's naming.
- The mechanism for the data directory, within the constraint above.
- Whether the Windows host uses ZIP archives.
- The split into commits.
