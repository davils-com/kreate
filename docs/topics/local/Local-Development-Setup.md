# Setup

<link-summary>What a repository adds to take part: the settings plugin, the local repository, and one trust rule.</link-summary>

<card-summary>Two settings files and, with dependency verification, one line of verification metadata.</card-summary>

## Apply the settings plugin

In `settings.gradle.kts`:

```kotlin
plugins {
    id("org.gradle.toolchains.foojay-resolver-convention") version "1.0.0"
    id("%plugin_id%.settings") version "%version%"
}
```

And in `build-logic/settings.gradle.kts`. This one is easy to skip and is the half that matters
most, because it is where the %product% plugin marker itself is resolved:

```kotlin
pluginManagement {
    repositories {
        exclusiveContent {
            forRepository { maven("https://repo.davils.com/releases") }
            filter { includeGroupAndSubgroups("com.davils") }
        }
        mavenCentral()
        gradlePluginPortal()
    }
}

plugins {
    id("%plugin_id%.settings") version "%version%"
}
```

> The settings plugin is always resolved from its [repository](Installation-Repository.md) at a released version, never from the
> local Maven repository. It substitutes the local build for the *project* plugin; it does not
> substitute itself. The two live on different class paths and never conflict.
>
{style="note"}

## Declare the local repository

A build that lets projects declare repositories (`RepositoriesMode.PREFER_PROJECT`, the Gradle
default) and whose settings script declares **no** repositories needs nothing more: %product% adds
the local repository to every project. As soon as the settings script declares a repository,
Gradle drops every repository of the settings script for a project that declares its own, so
%product% does not add one to the projects and fails instead, with the snippet below.

A Davils repository rejects project repositories with `FAIL_ON_PROJECT_REPOS` and claims
`com.davils` for its own repositories with `exclusiveContent`. A repository added anywhere else is
never asked for a `com.davils` module, so the settings script declares the local repository itself
and hands it to that block. `kreateSettings.localRepository(this)` declares it and returns it, or
declares nothing and returns `null` while local mode is off, which includes every CI build:

```kotlin
dependencyResolutionManagement {
    repositoriesMode = RepositoriesMode.FAIL_ON_PROJECT_REPOS

    repositories {
        val davilsReleases = maven("https://repo.davils.com/releases") { name = "DavilsReleases" }
        val davilsSnapshots = maven("https://repo.davils.com/snapshots") {
            name = "DavilsSnapshots"
            mavenContent { snapshotsOnly() }
        }
        val kreateLocal = kreateSettings.localRepository(this)

        exclusiveContent {
            forRepositories(*listOfNotNull(davilsReleases, davilsSnapshots, kreateLocal).toTypedArray())

            filter {
                includeGroupAndSubgroups("com.davils")
            }
        }

        mavenCentral()
    }
}
```

Do the same in the `dependencyResolutionManagement` block of `build-logic/settings.gradle.kts`. The
repository serves snapshots only, and only the modules a `kreateLocalPublish` recorded, so adding it
to `exclusiveContent` widens nothing else. A `kreateSettings { }` block, where there is one, comes
before the call: the call fixes the settings it reads.

A build that does not declare the local repository fails as soon as local mode is on, and prints
this snippet. A build that declares it but keeps it out of
`exclusiveContent` fails when it resolves a local build, and names the same fix.

## Plugin repositories

`kreateSettings.localRepository(this)` cannot be called inside the `pluginManagement { }` block:
Gradle evaluates that block before it applies any settings plugin, so `kreateSettings` does not
exist there yet. To reach local builds of a plugin, declare the local repository in a
`pluginManagement.repositories { }` block placed after the `plugins { }` block:

```kotlin
plugins {
    id("%plugin_id%.settings") version "%version%"
}

pluginManagement.repositories {
    kreateSettings.localRepository(this)
}
```

A build whose verification metadata carries the trust rule below, and every build of a composite
whose root build carries it, must declare its plugin repositories explicitly. Without a `pluginManagement { repositories { } }` block, Gradle resolves
plugins from a Gradle Plugin Portal it adds on its own, and that implicit repository cannot be told
to refuse a `-local-SNAPSHOT` version. The settings plugin fails such a build and prints the block
to add:

```kotlin
pluginManagement {
    repositories {
        gradlePluginPortal()
    }
}
```

## Admit local builds to dependency verification

A local build is unsigned and its checksums exist on one machine, so strict dependency
verification rejects it. A repository with `gradle/verification-metadata.xml` adds exactly this
rule inside `<configuration>`:

```xml
<trusted-artifacts>
   <trust group="^com[.]davils($|([.].*))" version=".*-local-SNAPSHOT" regex="true" reason="Builds installed by kreateLocalPublish are unsigned and exist on this machine only. Every other com.davils artifact is verified by its signature."/>
</trusted-artifacts>
```

Keep the existing entries of `<trusted-artifacts>` next to it. Copy the line exactly as written,
reason included: the pipeline removes it by its exact text before every CI build (see
[](Local-Development-Safety.md#ci-builds-never-see-the-rule)), and every other form of it, such as
another reason, another attribute order or a broader version, is refused as a variant. What the rule admits, and what it does not, is
spelled out in [](Local-Development-Safety.md#dependency-verification).

Only the root build's metadata decides what is verified. An included build such as `build-logic` is
verified by the file of the build that includes it, so `build-logic/gradle/verification-metadata.xml`
needs the rule only for running `build-logic` on its own.

A root build that carries the rule protects every other build of its composite itself: an included
build, a build an included build includes, a plugin build an included build names in
`pluginManagement { includeBuild() }`, and the `buildSrc` of the root or of any of them. Before
Gradle runs the settings script of such a build, the settings plugin of the root excludes local
versions from the repositories of its `buildscript { }` block, of its plugins, of its dependency
resolution, of its projects and of the build scripts of its projects, and checks that every local
version of `com.davils` the build resolves, script plugins included, was installed by
`kreateLocalPublish` into the local Maven repository, whether that build applies the settings
plugin, an older Kreate or none. Each of them must still declare its
plugin repositories as shown above. The root build itself has to apply the settings plugin.

A plugin build the root names in its own `pluginManagement { includeBuild() }` is configured before
any settings plugin of the root applies. It has to apply the settings plugin 5.7.0 or later itself,
or the build fails once the root's settings plugin applies, after that plugin build's build script
has been resolved. Its own settings plugin does not protect the `buildscript { }` and `plugins { }`
blocks of its settings script, which Gradle resolves before it applies; the settings plugin checks
what they resolved once it applies, after Gradle has loaded it. To protect such a build from the start, apply Kreate in the root through the
settings `buildscript { }` block, with nothing else in the root's `plugins { }` block (see
[](Local-Development-Safety.md#what-the-rails-do-not-cover)).

A repository that adopts the rule, or applies the settings plugin, also takes on what makes the
rule safe. `kreateLocalTrustCheck` requires of it:

- `<verify-metadata>` and `<verify-signatures>` both `true`;
- no trusted artifact broader than the rule (see
  [](Local-Development-Safety.md#dependency-verification) for what is allowed);
- every `<trusted-key>` that covers `com.davils` names the Davils signing key by its full
  fingerprint, `36F578E8AD2D4391E0FA6C18154C625FAD370063`;
- no `<ignored-key>` names that key;
- no `com.davils` component recorded with a checksum or a `<pgp>` of its own;
- no `org.gradle.dependency.verification=lenient` or `off` in `gradle.properties`, and in CI a
  build started in strict mode.

A repository that neither carries the rule nor applies the settings plugin passes the check.

## The project plugin

Nothing to do, provided the **root project** applies `com.davils.kreate`. The tasks are
registered there rather than per module, because a local publish is an act on a whole repository.

If your root project applies no convention of its own, add the plugin to it:

```kotlin
// build.gradle.kts, at the root
plugins {
    id("%plugin_id%") version "%version%"
}
```

## Check it works

```bash
./gradlew kreateLocalStatus
```

```
Local Maven repository: /home/dev/.m2/repository
State directory:        /home/dev/.gradle/kreate/local

Nothing is published locally.

Publish a library with:  cd <library> && ./gradlew kreateLocalPublish

Setup of this build:
  ok   The settings plugin is applied in settings.gradle.kts
  ok   The local repository is declared in the exclusiveContent block of settings.gradle.kts
  ok   The settings plugin is applied in build-logic/settings.gradle.kts
  ok   The local repository is declared in the exclusiveContent block of build-logic/settings.gradle.kts
  ok   gradle/verification-metadata.xml admits local builds and nothing broader
  ok   kreate.local=false is not set
The build is set up for local development.
```

Every gap is printed with the lines that close it. The checks of `build-logic` read the text of
its settings script, so they confirm that the plugin id and the call are there, not that the
script runs them.

## Configuration

Both plugins work without configuration. The knobs exist for the cases that need them.

```kotlin
// settings.gradle.kts
kreateSettings {
    // Never resolve locally published artifacts in this repository, whatever is installed.
    enabled = false

    // The name the local repository is reported under in resolution errors.
    repositoryName = "KreateLocal"

    // Further variables that mean CI when set to anything but an empty value, "false" or "0".
    // CI, GITLAB_CI, GITHUB_ACTIONS, CI_PIPELINE_ID, JENKINS_URL, TEAMCITY_VERSION and TF_BUILD
    // always count; this list can only add to them.
    ciEnvironmentVariables = listOf("BUILDKITE")
}
```

```kotlin
// build.gradle.kts
kreate {
    local {
        // Do not register the local development tasks in this repository.
        // kreateLocalTrustCheck stays registered.
        enabled = false

        // The key every <trusted-key> that covers com.davils must name: a full fingerprint,
        // 40 hexadecimal characters.
        signingKeyFingerprint = "36F578E8AD2D4391E0FA6C18154C625FAD370063"
    }
}
```

## Command line

| Property                      | Effect                                                              |
|-------------------------------|---------------------------------------------------------------------|
| `-Pkreate.local=false`        | switches local mode off for one build                               |
| `-Pkreate.local=true`         | demands it, and fails if nothing is published                       |
| `-Pkreate.local.only=core,net`| narrows it to the named libraries                                    |
| `-Pkreate.local.publish=true` | requests a local publish without naming the task                    |
| `-Pkreate.local.clean.all=true`| widens `kreateLocalClean` into a full sweep                        |
| `-Pkreate.local.state.dir=…`  | relocates the state directory; for tests and unusual setups          |

`KREATE_LOCAL` works as an environment variable equivalent of `kreate.local`, for a machine that
should never take part. Put `kreate.local=false` in `~/.gradle/gradle.properties` for the same
effect.

<seealso>
    <category ref="local">
        <a href="Local-Development-Overview.md">Overview</a>
        <a href="Local-Development-Publishing.md">Publishing</a>
        <a href="Local-Development-Safety.md">Safety rails</a>
    </category>
</seealso>
