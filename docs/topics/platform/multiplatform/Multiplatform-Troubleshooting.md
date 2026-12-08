# Multiplatform troubleshooting

<link-summary>Why a build with a Kotlin/Native target fails, and how to fix it.</link-summary>

<card-summary>The toolchain repository, the guard and the verification metadata, explained.</card-summary>

## The install names `kreateSettings.nativeToolchainRepository(this)`

```
The project has a Kotlin/Native target, but the build declares no repository for its toolchain, so
Gradle cannot verify LLVM, the sysroots, libffi and lldb before the compiler uses them. Apply the
plugin com.davils.kreate.settings in settings.gradle.kts and declare the repository inside
dependencyResolutionManagement { repositories { } }: kreateSettings.nativeToolchainRepository(this)
```

**Likely cause.** The project has a native target, declared in `kreate { }` or in `kotlin { }`, and
the settings do not apply `com.davils.kreate.settings`, or apply it without declaring the toolchain
repository.

**Fix.** Apply the settings plugin and add the repository, as
[Multiplatform targets](Multiplatform-Targets.md#the-verified-toolchain) shows, then record its
checksums and locks:

```bash
./gradlew kreateResolveAndLockAll --write-locks --write-verification-metadata pgp,sha256
```

## The install says the host has no verified toolchain

```
Kreate verifies the Kotlin/Native toolchain only on macOS on ARM64, Linux on x86_64 and Windows on
x86_64. This host is none of them, so the compiler would download its toolchain unverified, and no
native task runs here. Build the native targets on one of those hosts.
```

**Likely cause.** The build runs on another host, such as macOS on Intel.

**Fix.** Build the native targets on one of the three hosts. Tasks that compile no native code, such
as the JVM tests, still run here.

## The guard or the audit says the compiler downloaded something itself

```
The Kotlin/Native compiler downloaded <names> itself, past dependency verification. Delete them from
<data directory>/dependencies and run the build again. If they come back, the compiler needs an
archive that Kreate does not resolve yet.
```

**Likely cause.** The dependencies directory in the Kotlin/Native data directory lists an archive
%product% did not install, or the compiler's download cache holds a file. Either the compiler ran
before %product% installed the toolchain, another build without %product% shares the data directory,
or the compiler needed an archive that the toolchain of the declared targets does not contain.

**Diagnose.** The message names each entry. A name such as `cache/<file>` lies in
`dependencies/cache`; any other name is a directory in `dependencies`. The data directory is
`kreate/konan` in the Gradle user home, or the value of `konan.data.dir`.

**Fix.** Delete the named entries and run the build again. If a build without %product% uses the same directory, point one of them at another one
with `konan.data.dir`. If the guard names the same archive again, report it: Kotlin may have added an
archive that %product% does not resolve yet.

## Strict verification fails for a toolchain archive

```
Dependency verification failed for configuration ':kreateNativeToolchainLinuxX64'
```

**Likely cause.** The verification metadata was written before the native target existed, or before
a Kotlin update changed the toolchain.

**Fix.** Write the checksums and the locks again and review what changed:

```bash
./gradlew kreateResolveAndLockAll --write-locks --write-verification-metadata pgp,sha256
```

<seealso>
    <category ref="platform">
        <a href="Multiplatform-Targets.md">Multiplatform targets</a>
        <a href="Testing-Multiplatform.md">Multiplatform testing</a>
    </category>
</seealso>
