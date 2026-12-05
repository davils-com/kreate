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
default) needs nothing more: %product% adds the local repository to every project.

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

A build that rejects project repositories and does not declare the local repository fails as soon
as local mode is on, and prints this snippet. A build that declares it but keeps it out of
`exclusiveContent` fails when it resolves a local build, and names the same fix.

## Admit local builds to dependency verification

A local build is unsigned and its checksums exist on one machine, so strict dependency
verification rejects it. A repository with `gradle/verification-metadata.xml` adds exactly this
rule inside `<configuration>`:

```xml
<trusted-artifacts>
   <trust group="^com[.]davils($|([.].*))" version=".*-local-SNAPSHOT" regex="true" reason="Builds installed by kreateLocalPublish are unsigned and exist on this machine only. Every other com.davils artifact is verified by its signature."/>
</trusted-artifacts>
```

Keep the existing entries of `<trusted-artifacts>` next to it. The reason is free text; the group,
the version and `regex="true"` are checked exactly. What the rule admits, and what it does not, is
spelled out in [](Local-Development-Safety.md#dependency-verification).

Only the root build's metadata counts. An included build such as `build-logic` is verified by the
file of the build that includes it, so `build-logic/gradle/verification-metadata.xml` needs the
rule only for running `build-logic` on its own.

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

    // The variables whose presence means CI. Must match the project plugin's list.
    ciEnvironmentVariables = listOf(
        "CI", "GITLAB_CI", "GITHUB_ACTIONS", "CI_PIPELINE_ID", "JENKINS_URL", "TEAMCITY_VERSION", "TF_BUILD"
    )
}
```

```kotlin
// build.gradle.kts
kreate {
    local {
        // Do not register the local development tasks in this repository.
        enabled = false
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
