# Multiplatform troubleshooting

<link-summary>Why a build with a Kotlin/Native target fails, and how to fix it.</link-summary>

<card-summary>The toolchain repository, the guard and the verification metadata, explained.</card-summary>

## The install names `kreateSettings.nativeToolchainRepository(this)`

```
The project has a Kotlin/Native target, but the build declares no repository for its toolchain, so
Gradle cannot verify LLVM, the sysroots, libffi and lldb before the compiler uses them. Declare it in
settings.gradle.kts, inside dependencyResolutionManagement { repositories { } }:
kreateSettings.nativeToolchainRepository(this)
```

**Likely cause.** The project has a native target, declared in `kreate { }` or in `kotlin { }`, and
the settings apply `com.davils.kreate.settings` without declaring the toolchain repository.

**Fix.** Add the repository to the settings, as
[Multiplatform targets](Multiplatform-Targets.md#the-verified-toolchain) shows, then record its
checksums and locks:

```bash
./gradlew kreateResolveAndLockAll --write-locks --write-verification-metadata pgp,sha256
```

## Gradle cannot find a `kotlin-native-toolchain` archive

```
Could not find kotlin-native-toolchain:llvm-...:2.4.21.
```

**Likely cause.** The settings do not apply `com.davils.kreate.settings`, so %product% cannot tell
that the repository is missing, and Gradle looks for the archive in the repositories the build has.

**Fix.** Apply `com.davils.kreate.settings` and declare the repository as above.

## The guard says the compiler downloaded something itself

```
The Kotlin/Native compiler downloaded <names> itself, past dependency verification. Declare
kreateSettings.nativeToolchainRepository(this) in the settings and run the build again.
```

**Likely cause.** The dependencies directory in the Kotlin/Native data directory lists an archive
%product% did not install, or the compiler's download cache holds a file. Either the compiler ran
before %product% installed the toolchain, another build without %product% shares the data directory,
or the compiler needed an archive that the toolchain of the declared targets does not contain.

**Diagnose.** The message names each entry. A name such as `cache/<file>` lies in
`dependencies/cache`; any other name is a directory in `dependencies`. The data directory is
`kreate/konan` in the Gradle user home, or the value of `konan.data.dir`.

**Fix.** Make sure the settings declare the toolchain repository, delete the named entries and run the
build again. If a build without %product% uses the same directory, point one of them at another one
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
