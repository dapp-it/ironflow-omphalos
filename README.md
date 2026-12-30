# ironflow-omphalos

[![tests](https://github.com/dapp-it/ironflow-omphalos/actions/workflows/ci.yml/badge.svg?branch=main)](https://github.com/dapp-it/ironflow-omphalos/actions/workflows/ci.yml)
<!-- With codeql.yml in the repository, once code scanning is available to it:
[![codeql](https://github.com/dapp-it/ironflow-omphalos/actions/workflows/codeql.yml/badge.svg?branch=main)](https://github.com/dapp-it/ironflow-omphalos/actions/workflows/codeql.yml)
-->

The open parent build of Iron-Flow's repositories. Every open Iron-Flow library and service names this parent,
imports its bill of materials and runs its build guards, so all of them are built, versioned and checked the same way.
Omphalos is the navel stone of Delphi, from which every road was measured.

## What it is

- **The parent POM:** plugin management, the third-party dependency management, the Apache-2.0 licence metadata,
  one version written once (`${revision}`, flattened on release) and the enforcer rules (exact versions only, no
  SNAPSHOT in a release, dependency convergence).
- **`iron-open-bom`:** the tested set of versions every open Iron-Flow repository builds against.
- **`iron-open-dgs-bom`:** the GraphQL (DGS) platform import, only for the repositories that serve GraphQL.
- **`iron-open-guards`:** a test-jar of build guards that every repository runs through the parent: licence
  direction, no artifact of ours but the open ones on its list and the repository's own modules, licence headers,
  no Java package outside `de.dappit`, the file registry, human dignity first with nothing that turns it off, a DGS
  user's Netflix repository failing closed and filtered to DGS alone, no test that reads outside its own module, a test that cannot find its
  input fails instead of passing, English only, pinned versions, no service that depends on another service.
- **The reusable workflows** in `.github/workflows/`: `maven-verify.yml` (the tests, with a floor on the number of
  tests that ran; for another repository it first builds the parent and the guards from the commit that repository names,
  so no registry is asked for them), `dignity-scan.yml` (human dignity's scan) and `codeql-analysis.yml` (GitHub's CodeQL). Other
  repositories call them by commit sha; this repository calls the first two as its own on every push to
  `main` or `dev` and every pull request into them.

## What it is not

- Not an application and not a service: nothing here runs on its own.
- No code under the Business Source License: the enterprise edition's parent is not part of this repository.
- Not a copy of Iron-Flow's history: this repository starts from one snapshot of its files.
- No secret, key or credential is kept here, and no workflow publishes to a public transparency log.
- Nothing in this repository is called secure, certified or compliant.

## Build and test

You need JDK 25 (the workflows use Eclipse Temurin) and Maven 3.10.0 or later, which the parent's enforcer requires.
This repository ships no Maven wrapper.

```bash
mvn -B -ntp verify
```

This builds the parent and both BOMs and runs the guards kit's own tests. On GitHub, the `tests` workflow does the
same through `maven-verify.yml`, which downloads Maven 3.10.0 from Maven Central over https only and runs it only when
its sha512 equals the digest written in the workflow, which a person copied from the published one. A run that
executed fewer tests than the floor in `.github/workflows/ci.yml` is red, even when Maven reports success. Every
action a workflow uses is pinned to one commit, and the workflow token can only read, except in `codeql-analysis.yml`,
whose job uploads CodeQL's results when a repository calls it. This repository's own CodeQL comes in when code
scanning is available to it.

Releases follow semantic versioning. A version is released when its signed tag `v<version>` is in this repository.
[CHANGELOG.md](CHANGELOG.md) says what each one brings.

## Licence

Apache License 2.0. The full text is in [LICENSE](LICENSE) and the notices are in [NOTICE](NOTICE).

## Reporting a vulnerability

Please do not open a public issue for a security problem. Report it privately through GitHub's private vulnerability
reporting, as [SECURITY.md](SECURITY.md) describes.

## Contributing

Work happens on `dev`. Changes reach `main` only through a pull request: its branch is up to date, the required checks
(`tests / verify`, `dignity / scan`, `scans` and CodeQL's results) are green, and every review thread is resolved. No approval
is required today, because there is one maintainer and nobody can approve their own pull request; a code owner's review
becomes required once there is a second one. Nobody force-pushes `main` or deletes it. Release tags are signed, and a
`v*` tag can be neither moved nor deleted.
