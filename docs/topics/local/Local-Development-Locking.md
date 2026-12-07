# Local Mode and Dependency Locking

<link-summary>Why locking gives way where a local build is resolved, and why the lock file never changes.</link-summary>

<card-summary>Only a configuration that resolves a local build is unlocked. The committed file never records one.</card-summary>

A project with dependency locking enabled has a committed `gradle.lockfile` pinning exact
versions. A locally published snapshot is by definition not one of them, so the two features have
to be reconciled.

## The rule

While local mode is on:

- dependency locking is **deactivated** for a configuration that resolves a local build: one that
  declares or constrains a module `kreateLocalPublish` installed, or whose lock state lists one.
  This holds in projects %product% manages and in included builds it does not;
- every other configuration stays **locked**, strictly, exactly as without local mode;
- `--write-locks` is **refused** as soon as a resolution reaches a local build, and names only
  the modules it reached. A build that resolves no local build writes its locks as usual;
- the committed lock files never record a local version — before, during or after.

A local build replaces a module only where the build requests it. %product% does not force it: a
dependency substitution rule picks the local version of the requested variant and gives the
reason, `resolved from a local build`, which `dependencyInsight` shows. An override the build declares itself is still reported as
`DEPENDENCY_OVERRIDE`; the substitution is reported as the notice `LOCAL_BUILD`, which never
blocks.

Only modules of other repositories are replaced. A dependency on a project of the running build
stays that project, also when the repository published itself locally before, so its own modules
are never unlocked, never reported as `LOCAL_BUILD` and never block `--write-locks`. A project
dependency never unlocks a configuration either, even when its name matches a recorded module.

## Why deactivate rather than relax

`--update-locks` has exactly the right selection semantics and the wrong effect: it rewrites the
committed files. `LockMode.LENIENT` still feeds lock state in as version constraints, which is a
second thing that can beat a substitution. Deactivation is the only option that is unambiguous
about what it does, and it is limited to the configurations that need it.

## Why `--write-locks` fails instead of warning

A lock file recording `3.0.0-local-SNAPSHOT` is the worst kind of mistake this feature could enable. It
looks ordinary in a diff, it passes on the machine that produced it, and it fails for everyone
else. Refusing it outright is the only response that is proportionate. The resolution that reaches
the local build fails, so Gradle records nothing for it:

```bash
# Clear the local publications first…
./gradlew kreateLocalClean
./gradlew kreateResolveAndLockAll --write-locks

# …or write the locks with local mode switched off.
./gradlew kreateResolveAndLockAll --write-locks -Pkreate.local=false
```

## Regenerating locks after a real release

Nothing changes. Once the library is released and the catalog moved on, run
`kreateResolveAndLockAll --write-locks` as usual — with no local publications present, local mode
is off and locking behaves exactly as it did before 3.2.0.

<seealso>
    <category ref="local">
        <a href="Local-Development-Safety.md">Safety rails</a>
    </category>
    <category ref="project">
        <a href="Dependency-Locking.md">Dependency locking</a>
    </category>
</seealso>
