# Local Development

<link-summary>Test a change in one repository from another, without tagging a release.</link-summary>

<card-summary>Publish locally, build the consumer, done. Nothing in either repository changes per change.</card-summary>

A fix in a library can only be tried in the library above it once it exists somewhere both builds
can resolve. Until %product% 3.2.0 that meant tagging a version and waiting for a pipeline to push
it to a registry — which made the cost of testing a one line change the same as the cost of
shipping one, and produced a registry full of versions that existed only to be thrown away.

The local development workflow closes that loop:

```bash
cd libraries/core && ./gradlew kreateLocalPublish
cd ../http       && ./gradlew build
```

The second build resolves the `core` that was just built. Nothing in either repository is edited —
not the version catalog, not `gradle.properties`, not a lock file. A repository that takes part has
been set up once, as [](Local-Development-Setup.md) describes: the settings plugin, and in a build
that rejects project repositories or verifies signatures, the local repository and one trust rule.

Every repository that takes part needs %product% 5.7.0 or later, the one that publishes and every
one that resolves: the safety rails are enforced by the plugins of the build that runs, and a
repository on an older %product% applies none of them.

## The two halves

The feature is two plugins, and a repository needs both.

| Plugin                       | Applied to                                       | Does                                                  |
|------------------------------|--------------------------------------------------|-------------------------------------------------------|
| `com.davils.kreate`          | projects                                         | publishes, and registers the tasks that manage it     |
| `com.davils.kreate.settings` | `settings.gradle.kts`, `build-logic/settings.gradle.kts` | resolves what was published                   |

Resolution needs a settings plugin for two reasons. Dependency substitution has to be installed
before anything resolves, and it has to reach `build-logic` — which is where the %product% plugin
marker itself is resolved, and which never applies the project plugin. A project plugin can do
neither.

## Nothing happens until you publish

There is no switch to turn on. Applying the plugins changes nothing about how a build resolves; a
`kreateLocalPublish` does, and a `kreateLocalClean` undoes it. That is deliberate — an opt-in flag
is a thing to forget, and forgetting it looks exactly like the feature not working.

Each publish is announced, so a build that resolves something other than its catalog says explains
itself:

```
Kreate local mode is ON — 1 library resolved from /home/dev/.m2/repository:
    core            3.0.0-local-SNAPSHOT 4 min ago      4 module(s)  /workspace/libraries/core
  A configuration that resolves one of them is not locked; every other one is.
  Switch off with -Pkreate.local=false; clear with ./gradlew kreateLocalClean.
```

## What makes it safe

- **Local versions.** A local build of `3.0.0` is installed as `3.0.0-local-SNAPSHOT`, and the
  local repository is declared `snapshotsOnly()`. A local build can never be served in place of
  a release or a remote snapshot of the same version.
- **No remote poses as local.** Every other repository of a build that applies the settings
  plugin is barred from serving a `-local-SNAPSHOT` version of `com.davils`, and every local version
  the build resolves has to be one `kreateLocalPublish` installed, so the one trust rule that admits
  unsigned local builds to dependency verification admits nothing from a remote. The limits are
  listed in [](Local-Development-Safety.md#what-the-rails-do-not-cover).
- **Exact coordinates.** Only what a publish actually installed is substituted, and the local
  repository is filtered to those modules. A sibling artefact in the same group still resolves the
  way it always did.
- **Never a build of itself.** A project of the running build stays the project, and a library
  published by the running build, by a build included in it or under the name of one of its
  projects is never substituted; only other repositories' local builds are.
- **Never in CI.** The state lives under `GRADLE_USER_HOME`, which every pipeline recreates per
  job. A runner that somehow carries it fails rather than resolving from it.
- **Never published onward.** A build resolving local artefacts refuses to push its output to a
  shared registry, and a `-local-SNAPSHOT` version is never uploaded anywhere.
- **Never written to a lock file or verification metadata.** `--write-locks` and
  `--write-verification-metadata` are refused outright once a resolution reaches a local build.

See [](Local-Development-Safety.md) for each of those in full.

## Tasks

| Task                     | Does                                                             |
|--------------------------|------------------------------------------------------------------|
| `kreateLocalPublish`     | installs this repository locally and records it                  |
| `kreateLocalPublishAll`  | runs the above across a declared workspace, in dependency order   |
| `kreateLocalStatus`      | reports what is published, or why local mode is off              |
| `kreateLocalClean`       | removes the publications and the records                         |
| `kreateLocalTrustCheck`  | checks the trust rule for local builds; part of `check`          |

<seealso>
    <category ref="local">
        <a href="Local-Development-Setup.md">Setup</a>
        <a href="Local-Development-Publishing.md">Publishing</a>
        <a href="Local-Development-Workspace.md">Workspaces</a>
        <a href="Local-Development-Safety.md">Safety rails</a>
        <a href="Local-Development-Troubleshooting.md">Troubleshooting</a>
    </category>
</seealso>
