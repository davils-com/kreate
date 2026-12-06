# Publishing Locally

<link-summary>What kreateLocalPublish installs, and what it records.</link-summary>

<card-summary>publishToMavenLocal at a -local-SNAPSHOT version, plus a record consumers read.</card-summary>

```bash
cd libraries/core && ./gradlew kreateLocalPublish
```

```
Published core:3.0.0-local-SNAPSHOT to /home/dev/.m2/repository.
    com.example:core
    com.example:core-android
    com.example:core-jvm
    com.example:core-wasm-js

Other checkouts will now resolve these instead of the released versions.
Undo with ./gradlew kreateLocalClean. Recorded in /home/dev/.gradle/kreate/local/com.example.core.properties.
```

## What it does

1. Runs `publishToMavenLocal` in every project of the build.
2. Verifies every coordinate really landed in the local Maven repository.
3. Writes a record naming the coordinates and the version.

The publishing itself is Gradle's, not %product%'s. What %product% adds is the version suffix, the
verification, and the record — the last of which is what makes a *different* checkout resolve the
result.

## The version

The version comes from wherever it normally comes from — the configured environment variable, then
the configured project property — and then carries `-local-SNAPSHOT`:

| `core.version` | `./gradlew build` | `./gradlew kreateLocalPublish` |
|---------------|-------------------|--------------------------------|
| `3.0.0`       | `3.0.0`           | `3.0.0-local-SNAPSHOT`         |

The suffix is applied while the build is configured, not by the task, because `maven-publish` reads
the version to fix the coordinates before any task runs.

The suffix is `-local-SNAPSHOT` rather than `-SNAPSHOT` because Davils publishes real snapshots: a
remote snapshot of the same version could otherwise compete with the local build. No remote is ever
asked for a `-local-SNAPSHOT` version (see [](Local-Development-Safety.md#no-remote-serves-a-local-version)),
and an upload of one to any repository but the local one is refused.

A build that resolves its version to nothing usable refuses rather than publishing
`unspecified-local-SNAPSHOT`, which would install and resolve perfectly well and mean nothing.

## Multiplatform and multi-module

Both are handled without being configured. The record is written from the publications the build
actually declares, so a multiplatform library contributes one coordinate per target and a
multi-module library contributes one per module — including its BOM.

`kreateLocalPublish` is registered on the **root project only**. A local publish is an act on a
whole repository, and one record per module would be both racy to write and impossible to remove as
a unit.

## Requesting it another way

`-Pkreate.local.publish=true` requests the same thing without naming the task. This is what
`kreateLocalPublishAll` passes to each repository it drives, and what to use from a script.

## Publishing %product% itself

%product% cannot apply itself — `build-logic` compiles the conventions that build the plugin — so it
carries a hand-written copy of the task:

```bash
./gradlew kreateLocalPublish
```

That installs `com.davils:kreate` with the `com.davils.kreate` plugin marker, `com.davils:kreate-settings`
with the `com.davils.kreate.settings` marker, and `com.davils:kreate-detekt-rules`, all at
`%version%-local-SNAPSHOT`, and records each of them. All three are needed: the plugin depends on the
settings module and adds the rule set to Detekt at its own version. A repository whose `build-logic`
applies the settings plugin then compiles its conventions against the working copy without any edit
to its catalog. `:kreate-plugin:kreateLocalPublish` alone installs the plugin only.

Apply a settings plugin at least as new as the working copy: the settings plugin is loaded first,
and the plugin shares its classes.

<seealso>
    <category ref="local">
        <a href="Local-Development-Workspace.md">Publishing a whole workspace</a>
        <a href="Local-Development-Safety.md">Safety rails</a>
    </category>
    <category ref="project">
        <a href="Project-Version-Resolution.md">Version resolution</a>
        <a href="Publishing-Overview.md">Publishing</a>
    </category>
</seealso>
