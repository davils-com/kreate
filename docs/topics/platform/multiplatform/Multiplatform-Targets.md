# Multiplatform targets

<link-summary>Declare the JVM, JavaScript, Wasm and Kotlin/Native targets from the kreate block.</link-summary>

<card-summary>jvm, js, wasmJs and native from conventions, with Node.js and a verified Kotlin/Native toolchain from
the settings.</card-summary>

```kotlin
plugins {
    id("org.jetbrains.kotlin.multiplatform")
    id("com.davils.kreate")
}

kreate {
    platform {
        multiplatform {
            toolsFromSettingsRepositories = true

            targets {
                jvm = true
                js = setOf(WebEnvironment.NODE)
                wasmJs = setOf(WebEnvironment.NODE)
                native = setOf(NativeTarget.LINUX_X64, NativeTarget.MACOS_ARM64, NativeTarget.MINGW_X64)
            }
        }
    }
}
```

## Why declare targets here

A convention plugin of a library holds the `kreate { }` block and nothing else. The targets used to be
the one thing it still had to program in `kotlin { }`. Kreate now declares them itself as soon as the
`targets { }` block has run, while the build script is still evaluated, so the Kotlin plugin applies
compiler plugins such as KSP or kotlinx-serialization to them, and the
[Java module](Platform-Java-Modules.md), the [test suites](Testing-Multiplatform.md), API validation
and publishing see them like targets declared in `kotlin { }`.

| Property | Default | Declares |
|----------|---------|----------|
| `jvm`    | `false` | `jvm()` |
| `js`     | empty   | `js { }` with the IR compiler, one call per environment |
| `wasmJs` | empty   | `wasmJs { }`, one call per environment |
| `native` | empty   | `linuxX64()`, `macosArm64()` and `mingwX64()`, one call per target |

`WebEnvironment.NODE` calls `nodejs()`, `WebEnvironment.BROWSER` calls `browser()`. The klib of a
library is the same for both, so a library that only tests on Node.js still works in the browser.
Browser tests run through Karma and need a headless browser on the machine.

Targets declared in `kotlin { }` stay as they are; declaring the same target in both places configures
the one target. A value set outside the `targets { }` block, such as `targets.jvm = true`, is taken
up only after the build script is evaluated, too late for compiler plugins, so keep the block. A
project with the Kotlin JVM plugin that asks for targets fails the build; a project without a Kotlin
plugin ignores them.

## Kotlin/Native targets

`NativeTarget.LINUX_X64`, `NativeTarget.MACOS_ARM64` and `NativeTarget.MINGW_X64` declare Linux on
x86_64, macOS on Apple silicon and Windows on x86_64 through MinGW. Every host compiles the klibs of
all three, but the tests of a target run only on a host of the same operating system, and
`macosArm64` links only where Xcode is installed. API validation keeps the klib dump of a target the
host cannot build, so a check on Linux or Windows passes against a dump recorded on macOS and the
reverse. Kover measures the JVM only; native code has no coverage.

### The verified toolchain

The Kotlin/Native compiler downloads LLVM, the sysroots, libffi and lldb on its first run, past
Gradle's dependency verification. %product% closes that gap for every project with a native target,
whether %product% or `kotlin { }` declared the target: Gradle resolves the archives the compiler would
download, checks them against `gradle/verification-metadata.xml` and records them in the locks, and
%product% extracts them before the compiler starts. The compiler then runs with `airplaneMode`, so it
never downloads anything itself.

The archives come from a repository the settings declare. Add it where the build declares its other
repositories; the helper comes with the `com.davils.kreate.settings` plugin:

```kotlin
plugins {
    id("com.davils.kreate.settings") version "%version%"
}

dependencyResolutionManagement {
    repositoriesMode = RepositoriesMode.FAIL_ON_PROJECT_REPOS

    repositories {
        mavenCentral()
        kreateSettings.nativeToolchainRepository(this)
    }
}
```

It declares an Ivy repository on `https://download.jetbrains.com/kotlin/native` inside
`exclusiveContent`: it serves the group `kotlin-native-toolchain` and nothing else. The verified
toolchain has no opt-out, and it needs the settings plugin, which also chooses the data directory
below. Without the plugin or the repository the project still configures, so IDE sync and tasks that
compile nothing keep working, but `kreateNativeToolchainInstall` fails and names what to add.

After adding a native target, record the checksums and the locks once:

```bash
./gradlew kreateResolveAndLockAll --write-locks --write-verification-metadata pgp,sha256
```

One run on any host records the compiler distribution and the toolchain of all three hosts, so a CI
leg on another host finds every entry it needs.

### Where the toolchain lives

%product% installs the toolchain into `kreate/konan` in the Gradle user home, apart from the
`~/.konan` that other builds fill with archives nobody verified. The Kotlin plugin reads its data
directory from `konan.data.dir` once, while it is applied, so the settings plugin sets that property on
every project before any plugin of the project applies. Set `konan.data.dir` as a Gradle property, in
`gradle.properties` or with `-P`, to move the directory; %product% keeps that value and installs there
instead.

`kreateNativeToolchainInstall` hashes every archive on each run and extracts only what changed. It
removes a directory the compiler listed in the data directory without %product% having installed it,
and says so in a warning. It holds a lock on the directory, so two builds that share it install one
after the other.

### The guard and the audit

`kreateNativeToolchainGuard` runs after the Kotlin plugin prepared its distribution and before every
native compile, link and cinterop task; `kreateNativeToolchainAudit` checks again after them. Each
fails the build when the dependencies directory lists an archive %product% did not install, or when
the compiler's download cache holds a file. Either means the compiler fetched part of its toolchain
itself, past dependency verification, and the message names what to delete.

### Hosts

%product% installs the toolchain on macOS on ARM64, Linux on x86_64 and Windows on x86_64. On any
other host, such as macOS on Intel, `kreateNativeToolchainInstall` fails, so no native task runs with a
toolchain nobody verified; build the native targets on one of the three hosts. The configurations
still resolve on every host, so the locks stay complete.

### What the advisories do not cover

The toolchain archives are verified by checksum and locked, but the
[assurance gate](Assurance-Overview.md) leaves them out of its advisory and inspection sources: they
carry no upstream identity that an advisory database could match. Vulnerabilities in LLVM, the gcc and
glibc sysroot, msys2, libffi and lldb are therefore not tracked. A Kotlin update brings a new
toolchain; update Kotlin to pick up its fixes.

## Node.js and Yarn from the settings

The Kotlin plugin downloads Node.js and Yarn for the JavaScript and Wasm targets and adds a repository
for each of them to the project. A build that sets `RepositoriesMode.FAIL_ON_PROJECT_REPOS` refuses
that:

```
Build was configured to prefer settings repositories over project repositories but repository
'Distributions at https://nodejs.org/dist' was added by unknown code
```

With `toolsFromSettingsRepositories = true`, Kreate keeps the Kotlin plugin from adding them, and the
settings declare where the tools come from:

```kotlin
dependencyResolutionManagement {
    repositoriesMode = RepositoriesMode.FAIL_ON_PROJECT_REPOS

    repositories {
        mavenCentral()

        exclusiveContent {
            forRepository {
                ivy("https://nodejs.org/dist") {
                    name = "Node.js"
                    patternLayout {
                        artifact("v[revision]/[artifact](-v[revision]-[classifier]).[ext]")
                    }
                    metadataSources {
                        artifact()
                    }
                }
            }
            filter {
                includeModule("org.nodejs", "node")
            }
        }

        exclusiveContent {
            forRepository {
                ivy("https://github.com/yarnpkg/yarn/releases/download") {
                    name = "Yarn"
                    patternLayout {
                        artifact("v[revision]/[artifact](-v[revision]).[ext]")
                    }
                    metadataSources {
                        artifact()
                    }
                }
            }
            filter {
                includeModule("com.yarnpkg", "yarn")
            }
        }
    }
}
```

The Kotlin plugin installs the npm packages of every project in the root project, so the root project
of a multi-project build sets `toolsFromSettingsRepositories = true` as well.

## Pinning npm packages

The Kotlin plugin runs the tests of JavaScript and Wasm through Mocha, which it installs with Yarn
and records in `kotlin-js-store/yarn.lock` and `kotlin-js-store/wasm/yarn.lock`. A Trivy scan of
the repository reads those lock files. When it finds a vulnerable package there, pin its fixed
version:

```kotlin
kreate {
    platform {
        multiplatform {
            npmResolutions = mapOf(
                "serialize-javascript" to "7.1.3",
                "glob" to "14.0.2",
            )
        }
    }
}
```

Each entry becomes a Yarn resolution of both toolchains and wins over the range the depending
package asks for, so run the JavaScript and Wasm tests after pinning a new major version. Set the
same entries on the root project of a multi-project build, where the Kotlin plugin installs the
packages, and refresh the lock files with `kotlinUpgradeYarnLock` and `kotlinWasmUpgradeYarnLock`.

## One Yarn process at a time

`kotlinNpmInstall`, `kotlinWasmNpmInstall` and `kotlinWasmToolingSetup` each start Yarn, and with the
configuration cache Gradle runs them side by side. Yarn guards its shared cache with a network mutex
that does not hold on every machine, and on Windows a Yarn process could end successfully without
writing `yarn.lock`, so `kotlinStoreYarnLock` or `kotlinWasmStoreYarnLock` failed. Kreate lets these
tasks of the project it is applied to run one at a time; apply Kreate to the root project of a
multi-project build, where the Kotlin plugin registers them.

<seealso>
    <category ref="platform">
        <a href="Platform-Overview.md">Platform overview</a>
        <a href="Platform-Java-Modules.md">Java modules</a>
        <a href="Testing-Multiplatform.md">Multiplatform testing</a>
        <a href="Multiplatform-Troubleshooting.md">Multiplatform troubleshooting</a>
    </category>
</seealso>
