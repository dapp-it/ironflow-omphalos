# Changelog

What each version brings, newest first. A version is released when its signed tag `v<version>` is in this repository.

## 2.1.0

The first release:

- the parent POM every open Iron-Flow repository builds on;
- the first safe version of each library a consumer gets through another one, where an older one has a published hole;
- the tested versions, `iron-open-bom`, and the GraphQL platform import, `iron-open-dgs-bom`;
- the build guards, `iron-open-guards`: a test-jar that every repository runs through the parent;
- the workflows other repositories call by commit: the tests with a floor on their number, over the parent and the
  guards built from the commit they are called by, human dignity's scan and CodeQL.

All parts carry one version. Nothing in it is certified.
