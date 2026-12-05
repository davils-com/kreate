# Troubleshooting

<link-summary>Why a fix is not being picked up, and what to check first.</link-summary>

<card-summary>Start with kreateLocalStatus. It answers most of these by itself.</card-summary>

```bash
./gradlew kreateLocalStatus
```

It reports what is published, verifies each recorded coordinate is really installed, and — when
local mode is off — says why.

## My change is not being picked up

**Is anything published?** `kreateLocalStatus` says so if not. Publishing is what switches local
mode on; there is no separate flag.

**Did the consumer apply the settings plugin?** Check both `settings.gradle.kts` and
`build-logic/settings.gradle.kts`. The second is the one that gets forgotten, and it is the one
that decides which %product% the repository's conventions compile against.

**Did you republish after the last edit?** The banner shows an age for exactly this reason:

```
    core            3.0.0-local-SNAPSHOT 2 h ago        4 module(s)  /workspace/libraries/core
```

**Is the library name right?** In a workspace declaration the name has to match the root project
name of the library's build.

## The consumer resolves the released version instead

Check the banner appeared at all. If it did not, local mode is off — `kreateLocalStatus` names the
reason.

If it did appear but the library is not listed, the coordinate was not part of the publication.
`kreateLocalStatus` lists every coordinate a publication installed; substitution matches those
exactly and nothing else.

## Could not find `com.example:…:3.0.0-local-SNAPSHOT`

The record and the artifacts disagree — usually a `kreateLocalClean` in another shell, or a manual
`rm` under `~/.m2`. Republish:

```bash
cd libraries/core && ./gradlew kreateLocalPublish
```

If `maven.repo.local` is set for one shell and not another, the publish and the resolution are
looking at different directories. `kreateLocalStatus` prints the repository it resolved.

## The build cannot reach the local repository

```
Kreate local mode is on, but this build cannot reach the local repository.
```

The build rejects project repositories (`FAIL_ON_PROJECT_REPOS`) or ignores them
(`PREFER_SETTINGS`), or prefers them (`PREFER_PROJECT`) while its settings script declares
repositories of its own, which Gradle would drop for every project that declares one. Its settings
script does not declare the local repository. Declare it
with `kreateSettings.localRepository(this)` and hand it to the `exclusiveContent` block, as in
[](Local-Development-Setup.md#declare-the-local-repository). The message prints the snippet.

```
Kreate local mode resolves these local builds, but no repository of this build may serve them
```

The local repository is declared, but `exclusiveContent` claims the group for other repositories
only. Add `kreateLocal` to its `forRepositories(...)`.

## Dependency verification rejects a local build

```
Kreate local mode is on, but /workspace/http/gradle/verification-metadata.xml
has no trust rule for local builds.
```

Add the rule the message prints inside `<trusted-artifacts>`. A rule with a different group, a
different version pattern, no `regex="true"` or another reason is a variant, and is refused: copy it
as printed, on one line, because the pipeline removes it by its exact text. Switch local
mode off for a single build with `-Pkreate.local=false`.

## kreateLocalStatus lists records "written by a Kreate older than 5.7.0"

Before 5.7.0 a local build was installed at a plain `-SNAPSHOT`. Those records are no longer
resolved. Publish the library again with the command the status prints, or remove the old records
with `./gradlew kreateLocalClean`.

## Everything is stale after switching branches

```bash
./gradlew kreateLocalClean
```

Local publications survive a branch switch, because they live outside the repository. After a
rebase or a branch change, clearing and republishing is faster than working out what is current.

## A build fails only in CI

Almost always a lock file that was regenerated while local mode was on — which 3.2.0 refuses, but
a file committed before the upgrade can still carry it. Check for a `-local-SNAPSHOT` (or, from
before 5.7.0, a `-SNAPSHOT`) in any `gradle.lockfile` and in `gradle/verification-metadata.xml`, and
regenerate with `-Pkreate.local=false`.

A pipeline that fails with "Kreate refuses to resolve a local build in CI" resolved a
`-local-SNAPSHOT` version from somewhere. `./gradlew dependencyInsight --dependency <group:name>`
names what requested it.

A pipeline that fails with "Kreate refuses to build in CI" at settings time checked out
`gradle/verification-metadata.xml` with the trust rule for local builds, or a variant of it, still
in place. The pipeline step that removes the rule by its exact text did not run before Gradle, or
the file carries the rule in a form that step cannot remove. Run that step first, and run
`./gradlew kreateLocalTrustCheck` locally to see why the rule cannot be removed.

## My own tests drive a local publish and fail only on CI

A test harness that runs Gradle builds — Gradle TestKit, or anything that shells out to a wrapper —
hands the **current** environment to the build it starts. On a CI agent that environment contains
`CI` and `GITHUB_ACTIONS`, so the generated build concludes it is a pipeline: `kreateLocalPublish`
refuses to run and local mode never activates. The symptom is a suite that is green on a laptop and
red on the agent, for a reason that is the feature working as designed.

Strip the CI variables from the environment you hand to the build, and put them back only in the
tests that are *about* CI detection. With TestKit:

```kotlin
runner.withEnvironment(
    System.getenv().filterKeys { it !in setOf("CI", "GITLAB_CI", "GITHUB_ACTIONS", "CI_PIPELINE_ID") }
)
```

Point `-Pkreate.local.state.dir` at a temporary directory in the same place, so that a test's
publications cannot leak into the developer's own workspace.

## I want this machine to never take part

```properties
# ~/.gradle/gradle.properties
kreate.local=false
```

## Undo everything

```bash
./gradlew kreateLocalClean

# If the repository is inconsistent because records were removed before the artifacts:
./gradlew kreateLocalClean -Pkreate.local.clean.all=true
```

<seealso>
    <category ref="local">
        <a href="Local-Development-Overview.md">Overview</a>
        <a href="Local-Development-Setup.md">Setup</a>
        <a href="Local-Development-Safety.md">Safety rails</a>
    </category>
</seealso>
