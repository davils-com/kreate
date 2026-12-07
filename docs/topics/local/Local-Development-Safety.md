# Safety Rails

<link-summary>What the feature refuses to do, and why each refusal is a failure rather than a warning.</link-summary>

<card-summary>A local build must never reach CI, a registry, a lock file or verification metadata, and no remote may pose as one.</card-summary>

A feature that changes dependency resolution behind the scenes has one way to be genuinely
dangerous: producing something shippable from artifacts that exist on one machine. Every rail here
exists for that, and every one of them is a build failure rather than a warning — a warning during a
long build is a line nobody reads, and by the time anyone would, the damage is committed.

## Local artifacts never reach CI

The state that switches local mode on lives at `$GRADLE_USER_HOME/kreate/local`. A pipeline that
points `GRADLE_USER_HOME` inside its own workspace — the usual arrangement, so that the dependency
cache is scoped to the job — recreates that directory empty every time, so it **cannot** carry
local state into a build. That is a structural guarantee rather than a check that can be
forgotten.

A runner that somehow carries it anyway fails:

```
Kreate found local development state while running in CI.

    State directory: /builds/acme/http/.gradle/kreate/local
    Detected by:     CI_PIPELINE_ID
    Libraries:       core, net

A CI build must never resolve from the local Maven repository: the artefacts there exist on
one machine only, so anything built against them cannot be reproduced and must not be released.
```

A CI build also refuses to resolve a local version that reaches it some other way, through a
repository or a version typed by hand. In a build that applies the settings plugin, every
dependency graph Gradle resolves once the plugin has applied is checked when it has resolved: the
configurations of its projects, detached ones included, the build scripts of its projects, and the
build scripts of script plugins applied with `apply(from = ...)`. The guard holds even with local
mode switched off. A variable counts as set unless it is empty,
`false` or `0`, so `CI=false` is no CI. The seven default variables always count: a
`ciEnvironmentVariables` list can add variables, never remove one:

```
Kreate refuses to resolve a local build in CI.

    Configuration: :app:runtimeClasspath
    Detected by:   GITHUB_ACTIONS
    Resolved:      com.davils:kore-core:3.1.0-local-SNAPSHOT

A version ending in -local-SNAPSHOT is installed by kreateLocalPublish on one
developer's machine. A pipeline that resolves one builds something nobody can reproduce,
and must not test, sign or release it.
```

Add a guard job as well, cheap and explicit:

```yaml
local-state:
  stage: security
  needs: []
  script:
    - test ! -d "$GRADLE_USER_HOME/kreate/local"
```

## Local artifacts are never published onward

A build resolving local artifacts refuses to push its output to a shared registry:

```
Refusing to publish to a remote repository while resolving from the local Maven repository.

This build resolves: core:3.0.0-local-SNAPSHOT
```

A local build itself is never uploaded either. Every upload to a Maven or Ivy repository, and
`publishPlugins` to the Gradle Plugin Portal, checks the version it is about to publish, in any
build that applies the project plugin and in %product%'s own build. A version containing `-local`
is refused:

```
Refusing to publish com.davils:kore-core:3.1.0-local-SNAPSHOT to the repository 'DavilsSnapshots'.

A version ending in -local-SNAPSHOT is a local build. It exists to be installed
into the local Maven repository by kreateLocalPublish, and nowhere else:
a shared repository that served it would hand one machine's working copy to everyone.
```

Only remote targets are blocked. `publishToMavenLocal` — the publication local mode exists to
produce — is a different task type and is unaffected.

## Lock files never record a local build

This is the rail worth the most. A lock file pinning `3.0.0-local-SNAPSHOT` looks entirely plausible in
review, passes on the machine that wrote it, and breaks every pipeline and every colleague.

`--write-locks` is refused as soon as a resolution reaches a local build, and the message names the
modules it reached. The resolution fails, so Gradle records nothing for it. A build that resolves
no local build writes its locks as usual, local mode or not.

```
Refusing --write-locks while resolving from the local Maven repository.

These versions would have been recorded into a committed lock file:

    com.example:core:3.0.0-local-SNAPSHOT

They exist on this machine only, so the committed file would break every pipeline and
every other checkout.
```

Locking is also deactivated for a configuration that resolves a local build — a lock file records
released versions and cannot contain a machine-local snapshot, so enforcing it against one would
be enforcing a constraint that can never be satisfied. Every other configuration stays locked.

## Verification metadata is never written

`--write-verification-metadata` is refused as soon as a resolution reaches a local build, for the
same reason as `--write-locks`: the checksums of a local build would be committed, and break every
other checkout. A build that resolves no local build writes its metadata as usual.

```bash
./gradlew kreateLocalClean
./gradlew --write-verification-metadata sha256 help

# …or with local mode switched off.
./gradlew --write-verification-metadata sha256 help -Pkreate.local=false
```

## Dependency verification

A local build is unsigned, so a repository that verifies signatures admits it with exactly one rule,
shown in [](Local-Development-Setup.md#admit-local-builds-to-dependency-verification):

```xml
<trust group="^com[.]davils($|([.].*))" version=".*-local-SNAPSHOT" regex="true" reason="…"/>
```

The rule is the whole line, reason included, exactly as written in
[](Local-Development-Setup.md#admit-local-builds-to-dependency-verification). Both plugins read
the file with the same parser, which reads it as Gradle does and refuses what Gradle would read
differently from a plain reading: a DOCTYPE, prefixed elements or attributes, unknown elements,
unknown attributes on a `<trust>`, a repeated `<configuration>`, `<trusted-artifacts>` or
`<components>`, a nested `<trusted-artifacts>`, and a processing instruction other than the XML
declaration. It also refuses a file that is not UTF-8, and a
`<trust>` that may cover `com.davils` artifacts with a character or entity reference such as `&#36;`
anywhere but in its `reason`, because the pipeline removes the rule by its exact UTF-8 text. A
reference in a `reason`, or in an entry whose group stays outside `com.davils`, is read as Gradle
reads it. A file it refuses fails the build.

What the rule allows: any artifact of `com.davils` or one of its subgroups whose version ends in
`-local-SNAPSHOT` is accepted without a signature and without a checksum, from whichever repository
serves it.

What it does not allow: a release or an ordinary `-SNAPSHOT` of `com.davils` is verified by its
signature exactly as before, and nothing outside `com.davils` is touched. The rule is safe only
because no remote may serve a `-local-SNAPSHOT` version, which the next rail enforces; it is not a
statement that local builds can be trusted in general, only that the one place they can come from
is this machine.

Two checks keep it narrow:

- While local mode is on, the settings plugin fails the build when the root build's
  `gradle/verification-metadata.xml` lacks the rule, carries a variant of it, or cannot be read,
  and prints the rule. This happens before anything resolves, even in a build that would not
  request a local build.
- `kreateLocalTrustCheck`, part of `check` and so of every pipeline, applies the rules below. It
  stays registered with `local { enabled = false }`. It is a plain verification task, not an
  assurance finding: a finding can be baselined, ignored or filtered by severity, and a safety rail
  must fail every time.

A repository *adopts* the rule when its metadata carries the rule or a variant of it, or when it
applies the settings plugin.

| Rule                                                                                       | Applies to     |
|--------------------------------------------------------------------------------------------|----------------|
| UTF-8, readable, unambiguous, no reference in a `<trust>` that may cover `com.davils`      | every build    |
| The rule is present, but only while local mode is on; otherwise the status reports it     | every build    |
| No variant of the rule: another reason, attribute, value or a broader version              | every build    |
| Removing the rule by its exact text leaves neither the rule nor a variant (see below)      | every build    |
| No `-local-SNAPSHOT` text outside the rule                                                 | every build    |
| No `<component>` at a `-local-` version                                                    | every build    |
| Every `<trust>` is the rule, a safe form, or a group outside `com.davils` (below)          | adopted builds |
| `<verify-metadata>` and `<verify-signatures>` are `true`                                   | adopted builds |
| `signingKeyFingerprint` is a full fingerprint, 40 hexadecimal characters                   | adopted builds |
| Every `<trusted-key>` covering `com.davils` names that fingerprint, not a long id           | adopted builds |
| No `<ignored-key>`, global or per artifact, names that key or a suffix of it               | adopted builds |
| No `com.davils` `<component>` records a checksum or a `<pgp>` of its own                   | adopted builds |
| `org.gradle.dependency.verification` in `gradle.properties` is not `lenient` or `off`      | adopted builds |
| In CI, the build runs with strict verification                                             | adopted builds |

A `com.davils` artifact is verified by the trusted Davils key alone. Gradle accepts an artifact on a
per-component `<pgp>` or checksum, and on its checksum once the signing key is ignored, so any of
these would let an artifact signed by another key, or not signed at all, through.

The rule passes the removal check when it is written exactly as printed, outside any comment,
`CDATA` section or processing instruction, once for every entry Gradle reads as the rule, when the
file without that text reads exactly as before minus those entries, and when it then admits no
local build any more.

A `<trust>` entry of an adopted repository passes only when it is one of these:

- the rule itself;
- an entry whose `group` is a literal outside `com.davils`, or a regular expression that starts
  with a literal prefix outside `com.davils`, such as `org[.]jetbrains.*`;
- one of the known safe forms, matched attribute for attribute with any reason:
  `file=".*-javadoc[.]jar" regex="true"`, `file=".*-sources[.]jar" regex="true"`,
  `group="gradle" name="gradle" file="gradle-.*-src[.]zip" regex="true"`, and
  `group="^(?!com[.]davils).*"` with either of the two `file` patterns and `regex="true"`.

An entry without a `group` trusts every group and fails, unless it is a safe form. A missing
`reason` does not make an entry broader.

The default fingerprint is the Davils signing key, `36F578E8AD2D4391E0FA6C18154C625FAD370063`,
compared ignoring case. A `<trusted-key>` that names it by its 16-character long id is refused with
the full fingerprint to use instead. A repository that neither carries the rule nor applies the
settings plugin passes the check.

The check reads `gradle/verification-metadata.xml` and `gradle.properties` of the settings
directory, which Gradle reads, even when the root project is relocated. It audits the build it is
registered in: when that build runs as an included build, the metadata of the root build governs
verification, and the root build's own check is the one that counts.

## CI builds never see the rule

The pipeline of kotlin-workflow removes the rule from `gradle/verification-metadata.xml` before a CI
build, by its exact text, and fails when any other `-local-SNAPSHOT` text remains in the file.
A CI build therefore verifies every `com.davils` artifact by its signature, whatever the
repository's copy admits on a developer's machine. This is why the rule has to be copied verbatim:
a variant would survive the removal, and is refused by both checks for that reason.
`kreateLocalTrustCheck` passes on the file without the rule, because local mode is never active in
CI.

The settings plugin checks the result once the root build's settings script has been evaluated:
when the root build's metadata still carries the rule, a variant of it, or cannot be read, it fails
there, before Gradle loads the builds the root includes and before any project is configured. The
same holds for the root of a build tree that a `GradleBuild` task starts. What Gradle resolves
before that point, the settings script's own `buildscript { }` and `plugins { }` blocks and the
plugin builds the root names in `pluginManagement { includeBuild() }`, is listed under
[](#what-the-rails-do-not-cover).

A CI job that regenerates the file with `--write-verification-metadata` restores the committed file,
rule included, before it runs Gradle. The settings plugin lets such a run through, so that the job
can record the checksums of an update. Everything else stays in force: no remote serves a local
version, and a local version that reaches the build any other way still fails it.

## No remote serves a local version

A local publication carries the suffix `-local-SNAPSHOT`, which no shared repository may serve. The
settings plugin excludes every local version of `com.davils` and its subgroups, the version ending
in `-local-SNAPSHOT` as well as its timestamped form such as `1.1.0-local-20261206.123456-1`, from
every other repository of `pluginManagement` and `dependencyResolutionManagement`, and from the
repositories and build script repositories of every project, whenever it is applied and whether
local mode is on or not. The project plugin does the same for repositories its projects declare. A
`mavenLocal()` the build declares itself is excluded as well: only the repository %product% declared
may serve a local version, and it serves nothing else. A remote that served such a version, by
mistake or on purpose, is never asked for it, so the trust rule above can only ever admit what
`kreateLocalPublish` installed on this machine.

The exclusion does not rely on seeing a repository when it is declared. Right before every
resolution its build runs, the settings plugin applies it again to each repository that resolution
uses, so it also reaches repositories no rule above names, such as those of the `buildscript { }`
block of a script plugin applied with `apply(from = ...)`, and resolutions of detached
configurations. A resolution that then asks for a local version from such a repository finds
nothing. Gradle allows no change to a repository it has used once, so a repository it used before
%product% saw it, such as one in the `buildscript { }` block of a settings script, keeps whatever it
was declared with; for these only the check below stands.

Local versions of other groups are left alone. The trust rule admits unsigned artifacts of
`com.davils` only, so a version such as `org.example:thing:1.0-local-SNAPSHOT` is verified like any
other artifact of its group, and fails dependency verification when it is unsigned.

Behind the exclusion stands a second check that does not depend on how a repository was declared.
The settings plugin inspects every dependency graph its build resolves once the plugin has applied.
Every local version of `com.davils` in it has to be one `kreateLocalPublish` installed: %product%'s
local state has to record its module at that version, each of its artifacts has to lie in the local
Maven repository, and a component without artifacts, such as a platform, has to be installed there.
Gradle hands out some artifacts from a copy in its own cache under the name the Gradle module
metadata gives them, such as the metadata variant of a multiplatform library. Such a copy counts
only when its SHA-256 equals that of a file of the same module and version in the local Maven
repository; content found nowhere there is refused.
The local Maven repository is shared with Maven itself, which may download a version ending in
`-local-SNAPSHOT` into it; the record is what tells such a download from a local build. A timestamped
version is refused wherever it came from, since `kreateLocalPublish` never installs one. In CI the
check refuses every local version, recorded or not.

The check also covers a resolution that fails, for example under `failOnVersionConflict()`,
`failOnNonReproducibleResolution()` or `failOnChangingVersions()`, which every local version
triggers because it is a changing version. Gradle then hides the components it selected from the
result, yet a lenient artifact view or a lenient configuration still hands out their files, from
whichever variant a view reselects. The check therefore reads the components Gradle selected from
Gradle's internal record of the graph, and fails the build when this Gradle version no longer keeps
that record where %product% expects it. Every local version of `com.davils` among them is held to the
rules above; for one whose files the check cannot see, it can only confirm that the local Maven
repository holds the version Kreate recorded, as for a component without artifacts. When it
refuses, it fails the resolution, so the request that started it receives no file. The artifacts
Gradle fetched for it may already sit in Gradle's cache by then.

When the root build's metadata carries the rule, the settings plugin protects the other builds of
the composite itself, whether they apply it or not: an included build, a build an included build
includes, a plugin build an included build names in `pluginManagement { includeBuild() }`, and the
`buildSrc` of the root or of any of them. The first build of the tree that applies the settings
plugin, usually the root, starts the protection. Before Gradle runs the settings script of each
later build, it excludes local versions from the repositories of that script's `buildscript { }`
block, of its `pluginManagement` and `dependencyResolutionManagement`, and of its projects and the
build scripts of those projects, and it installs the second check above in that build, which also
covers its script plugins. In CI both refuse any local version the build resolves. A build on an
older %product%, or with a plugin of its own under the same id, is protected all the same.

The root build has to apply the settings plugin itself. When it carries the rule but only another
build of the composite applies the plugin, that plugin fails the build as soon as it applies, or
once the root build has loaded its projects, and names the root build.

Once the settings script of such a build has been evaluated, it has to declare its plugin
repositories rather than leave them to the implicit Gradle Plugin Portal, which cannot be told to
exclude anything. A build that leaves them implicit fails there, before Gradle loads its projects;
the plugins its settings script requested itself were resolved before that, as for the root.

A plugin build the root itself names in `pluginManagement { includeBuild() }` is the exception.
Gradle configures it while it resolves the root's settings plugins, before %product% runs at all, so
nothing can protect it from outside. It has to apply the settings plugin 5.7.0 or later itself,
which then protects it and everything it includes; one that does not fails the build as soon as the
root's settings plugin applies, after its build script has been resolved. A plugin class of that
name counts only when it is this very plugin, or carries version 5.7.0 or later in its manifest.
When it is a local build of the plugin, the jar it was loaded from also has to match, byte for
byte, one of the local versions of `com.davils` that the settings script of that build resolved,
which the second check then vouches for; any other local build of the plugin in that build, one
loaded from a file on its settings classpath for example, fails it with a message saying so. Gradle
loads such a jar from a copy in its own cache, so the location of the class alone says nothing about
where it came from. A local build of the plugin that an init script applies is not checked at all,
since it is the very plugin that runs the checks; see the init scripts below.

When the settings plugin applies, and when it starts protecting a composite, it also runs the
second check over what the settings scripts of the root and of the plugin builds Gradle has already
configured resolved, their `buildscript { }` and `plugins { }` blocks included. A local version
another repository served to them fails the build there, though only after Gradle has loaded it.
When an init script applies the settings plugin before the settings script runs, the classpath of
that script holds nothing yet; the plugin leaves it to the script to add to it, and checks it once
the settings script has been evaluated.

To protect such a build
anyway, the root can apply the settings plugin before Gradle resolves any plugin build, through the
`buildscript { }` block of its settings script, and keep its `plugins { }` block empty:

```kotlin
buildscript {
    repositories { gradlePluginPortal() }
    dependencies { classpath("com.davils:kreate-settings:5.7.0") }
}
apply(plugin = "com.davils.kreate.settings")
```

To see each build as Gradle adds it, the settings plugin uses two internals of Gradle: the build
registry, and the listener manager of the build tree, which it reaches through the parent of the
root build's listener manager. When a Gradle version no longer offers either, a root build that
carries the rule fails with a message saying so, rather than leave its composite unprotected. Once
the root build has loaded its projects, the settings plugin also checks that Gradle told it about
every build in the registry, and fails the build when it did not.

The exclusion exempts only the very repository object %product% declared, and only while it still
points where %product% pointed it. Since the exclusion is applied again before every resolution, a
build that points the repository elsewhere afterwards gets the exclusion on it like on any other
repository; when Gradle had already used the repository, so that its content can no longer change,
the resolution fails instead. When the copy of %product% that protects a build differs from the copy
that build applies, the protecting copy asks the copy that declared the repository; a value a build
sets on a repository exempts nothing.

A plain `-SNAPSHOT` would not do: Davils publishes real snapshots, so a remote snapshot of the same
version would compete with the local build, and could win.

## A release is never shadowed

Two independent mechanisms, and either alone would do:

- A local publication always carries `-local-SNAPSHOT`, so it is a different coordinate from the
  release and from the remote snapshot of the same version.
- The local repository is declared `mavenContent { snapshotsOnly() }`, so it cannot serve a
  release whatever ends up in the directory.

`kreateLocalPublish` refuses outright if the version does not carry the suffix. A record written
before 5.7.0, at a plain `-SNAPSHOT`, is no longer resolved: `kreateLocalStatus` lists it with the
command that publishes it again, and `kreateLocalClean` removes it.

## Only what was published is substituted

Substitution matches exact `group:name` pairs recorded by a publish, never a group wildcard, and
the local repository is filtered with `includeModule` to the same set, and to versions ending in
`-local-SNAPSHOT`. A sibling artifact in the
same group that was not published locally resolves exactly as it always did, and no request for an
unrelated artifact is ever sent to the local repository.

A build never resolves a local build of itself. The rule looks at what a dependency asks for: a
dependency on a project of the running build stays that project and is never touched. A recorded
library is left out as a whole, every module of it, when its record was published from the root
directory of the running build or of a build included in it, when it carries the name of the root
project, or when one of its modules carries the name of a project of the running build. A record
without a known origin is left out as well. A repository that ran `kreateLocalPublish` before
therefore keeps compiling, testing and publishing its modules against each other, never against the
copies it installed, also from a second checkout of it; only other repositories get those copies. A
library whose module is named like a project of the build is left alone even when another
repository published it, because the settings plugin cannot tell the group of a project before the
projects are configured, and leaving it alone resolves the release as without local mode.

The substituted module keeps the variant the dependency asked for: a `platform(...)` stays a
platform, and `testFixtures(...)` still resolves the test fixtures of the local build.

## A missing artifact is named

If a recorded coordinate is not actually installed — most often because a `kreateLocalClean` ran in
another shell — the build says so and names the fix, rather than failing much later with a "could
not find" naming a version nobody typed. When the build is installed but no repository of the build
may serve it, most often because `exclusiveContent` claims `com.davils` for other repositories
only, the failure prints the snippet that declares the local repository and hands it to that
block.

## What the rails do not cover

- **The build script of a settings script.** Gradle resolves the repositories of a `buildscript { }`
  block in the root build's `settings.gradle.kts`, or in that of a plugin build the root names in
  `pluginManagement { includeBuild() }`, before it applies any settings plugin of that build, and
  does not allow them to be changed afterwards. Nothing excludes local versions from them. The
  second check runs over what they resolved once the settings plugin applies, which fails the
  build, but only after Gradle has loaded it. Keep that block free of `com.davils` dependencies, or
  out of the settings script.
- **Init scripts.** An init script in `~/.gradle/init.d` or passed with `--init-script` runs
  before any settings plugin, and Gradle resolves the classpath of its `initscript { }` block from
  repositories %product% never sees. It belongs to the machine rather than the repository; keep
  `com.davils` local versions out of it. An init script may apply the settings plugin itself, in
  `beforeSettings { }`, which protects the build as the settings script would; a local build of
  %product% applied that way runs unchecked, recorded or not, since it is the plugin that checks.
- **Local versions without artifacts.** For a component without artifacts, such as a platform, the
  second check can only confirm that the local Maven repository holds the same version, not that it
  served it. The exclusion still keeps every remote from serving one.
- **A settings script's own `plugins { }` block.** Gradle resolves the `plugins { }` block of the root
  build's settings script, and that of a plugin build the root names, before any settings plugin of
  that build applies, from repositories %product% cannot reach yet. A plugin build is not protected
  by its own %product% there either. The second check runs over what they resolved once the settings
  plugin applies, after Gradle has loaded it; before that, only the explicit plugin repositories and
  the CI failure at settings time stand between it and a local version.
- **Builds outside a governed composite.** The builds of a composite are protected only when its
  root build carries the rule. A build that applies neither plugin outside such a composite is not
  protected at all.
- **Plugin builds of the root.** A build the root names in `pluginManagement { includeBuild() }` is
  configured before the root's settings plugin applies. %product% fails the build when it does not
  apply the settings plugin 5.7.0 or later itself, but only after Gradle has resolved its build
  script, so a local version a remote served to that build script has been loaded by then. Its own
  settings plugin does not protect the `buildscript { }` and `plugins { }` blocks of its settings
  script either, as listed above. Apply the settings plugin in the root through its settings build
  script, as shown above, to protect such a build before Gradle configures it.
- **Artifact resolution queries.** `dependencies.createArtifactResolutionQuery()`, which IDEs use to
  fetch sources and javadoc, does not resolve a dependency graph, so the second check never sees
  it. Only the exclusion stands between it and a local version, and only on repositories it has
  already been applied to.
- **Gradle's cache.** The second check runs once a resolution has finished, and asks for the
  artifacts it inspects. An artifact it refuses may therefore already lie in Gradle's cache, where
  nothing of the build uses it.
- **Local versions of other groups.** Only `com.davils` and its subgroups are excluded and checked,
  as only they are admitted unsigned. A local version of another group is left to dependency
  verification.
- **Javadoc and sources of `com.davils`.** The safe forms `file=".*-javadoc[.]jar"` and
  `file=".*-sources[.]jar"` trust every group, `com.davils` included, so these jars are accepted
  unsigned. This is accepted because they are never on a compile or runtime classpath.
- **Every repository needs 5.7.0.** The rails are enforced by the plugins of the repository that
  builds, not by the one that published. A repository on an older %product% applies none of them.

## Clean refuses to go wide

`kreateLocalClean` deletes exactly the coordinates the records name, at the recorded versions. A
release sitting in the same repository was put there by something else and is never touched. It
also refuses to run in CI.

<seealso>
    <category ref="local">
        <a href="Local-Development-Overview.md">Overview</a>
        <a href="Local-Development-Locking.md">Dependency locking</a>
    </category>
    <category ref="reference">
        <a href="CI-Integration.md">CI integration</a>
    </category>
</seealso>
