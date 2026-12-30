# Changelog

What each version brings, newest first. A version is released when its signed tag `v<version>` is in this repository.

## 2.1.2, not released yet

Stricter:

- **A repository's own modules are the ones its root's `<modules>` name**, followed down, in the root's version. An artifact
  of our group that is no such module, or is named in another version, needs its entry on the list of open artifacts.

## 2.1.1

Security repairs, details follow in the advisory.

Stricter: a repository that was green with 2.1.0 can be red with 2.1.1.

- **OpenTelemetry stays on exactly one release line.** The enforcer let an artifact newer than the line pass; it refuses
  it now, like an older one (#2).
- **A licence header is read whole, and every header of a file.** `Apache-2.0 AND …`, `Apache-2.0 OR …`, a second header
  and an empty one are refused; the file has to say `Apache-2.0` and nothing else (#6).
- **The floor of `maven-verify.yml` counts the caller's own tests**, no longer the guards' tests that run beside them. A
  caller whose floor was read with the guards in it lowers it once, to the number the run prints (#1).
- **Human dignity: every form of a switch in a settings file is read**, a name over several levels, in a list or beside its
  value too, by the guard and by `dignity-scan.yml` alike (#5).
- **A folder called `target` or `node_modules` is left out only where Maven or npm puts it**, beside a `pom.xml` or a
  `package.json`. Anywhere else it is read like any other folder (#4).

Less strict, where the guards refused what is right:

- A repository's own modules need no entry on the list of open artifacts, and an `<exclusion>` may name what it keeps
  out (#10).
- A `module-info.java` and a package whose annotation holds brackets of its own are read; a module's name begins with
  `de.dappit` like a package's (#9).

Repaired:

- The check for third-party texts judges every file git holds, whatever its name and its encoding (#3).
- The scan before a push reads the commits that go out and not the checkout beside them (#7), and leaves no file
  behind that the next build refuses (#8).
- Every security floor the poms name is held by a test, PostgreSQL's driver and aircompressor among them (#11).
- Every commit pushed to `dev` or `main` gets a result of its own from the tests and the scans (#18).
- README, CODEOWNERS and the file registry say which rules hold on `main` today (#13). The scanners are this repository's
  own; they are no longer copies of Iron-Flow's.

## 2.1.0

The first release:

- the parent POM every open Iron-Flow repository builds on;
- the first safe version of each library a consumer gets through another one, where an older one has a published hole;
- the tested versions, `iron-open-bom`, and the GraphQL platform import, `iron-open-dgs-bom`;
- the build guards, `iron-open-guards`: a test-jar that every repository runs through the parent;
- the workflows other repositories call by commit: the tests with a floor on their number, over the parent and the
  guards built from the commit they are called by, human dignity's scan and CodeQL.

All parts carry one version. Nothing in it is certified.
