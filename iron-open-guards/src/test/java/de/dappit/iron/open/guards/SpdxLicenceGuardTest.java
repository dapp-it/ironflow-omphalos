// SPDX-License-Identifier: Apache-2.0
// Copyright (c) Dapp-IT Solutions GmbH in der Gründung

package de.dappit.iron.open.guards;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * <b>One repository, one licence, and it is the open one.</b> Every Java source carries an SPDX header in its first lines,
 * every source of the repository names the same identifier, and every pom publishes that licence (its own
 * {@code <licenses>}, else its parent's). An open Iron-Flow repository is Apache-2.0 throughout.
 *
 * <p>Rewritten for a repository of its own from Iron-Flow's SpdxHeader, ModuleLicenceMetadata and LicenceScope guards.
 * There, one repository held two editions, so a path decided the licence and the floors counted dozens of modules; here a
 * repository holds one licence, and the floor is the one module a guard runs in: a walk that read no source or no pom fails.
 */
class SpdxLicenceGuardTest {

    /** What the walk read and what it found wrong. */
    record Verdict(int sources, int poms, List<String> faults) {
    }

    @Test
    void theRepositoryHasOneLicenceAndItIsTheOpenOne() throws IOException {
        Verdict verdict = judge(Repository.root(), Repository.mavenRepositories());

        assertThat(verdict.sources()).as("Java sources read (the module this guard runs in has some)").isPositive();
        assertThat(verdict.poms()).as("poms read").isPositive();
        assertThat(verdict.faults())
                .as("sources and poms whose licence is not the repository's one open licence (" + Licences.OPEN + ")")
                .isEmpty();
    }

    static Verdict judge(Path root, List<Path> mavenRepositories) throws IOException {
        List<String> faults = new ArrayList<>();
        List<Path> sources = Repository.javaSources(root);
        Map<String, List<String>> byId = new TreeMap<>();
        for (Path source : sources) {
            String id = Licences.spdx(source);
            String rel = Repository.relative(root, source);
            if (id.isEmpty()) {
                faults.add(rel + ": no SPDX-License-Identifier in its first five lines");
            } else {
                byId.computeIfAbsent(id, k -> new ArrayList<>()).add(rel);
            }
        }
        if (byId.size() > 1) {
            faults.add("the sources name " + byId.size() + " licences, a repository has one: " + byId);
        }
        for (Map.Entry<String, List<String>> one : byId.entrySet()) {
            if (!one.getKey().equals(Licences.OPEN)) {
                faults.add(one.getValue().size() + " sources name " + one.getKey() + ", not " + Licences.OPEN + ": "
                        + one.getValue().subList(0, Math.min(3, one.getValue().size())));
            }
        }
        List<Path> poms = Repository.poms(root);
        for (Path pom : poms) {
            try {
                String licence = Licences.effective(pom, root, mavenRepositories);
                if (!licence.equals(Licences.OPEN)) {
                    faults.add(Repository.relative(root, pom) + ": publishes " + licence + ", not " + Licences.OPEN);
                }
            } catch (IOException e) {
                faults.add(Repository.relative(root, pom) + ": " + e.getMessage());
            }
        }
        return new Verdict(sources.size(), poms.size(), faults);
    }

    // ---- the guard proves each verdict on a planted repository --------------------------------------------------------

    @TempDir
    Path tmp;

    @Test
    void aCleanRepositoryIsClean() throws IOException {
        Path root = planted("clean", Planted.APACHE_NAME, "");

        Verdict verdict = judge(root, List.of());
        assertThat(verdict.faults()).isEmpty();
        assertThat(verdict.sources()).isEqualTo(2);
        assertThat(verdict.poms()).isEqualTo(2);
    }

    @Test
    void aSourceWithoutAHeaderFails() throws IOException {
        Path root = planted("no-header", Planted.APACHE_NAME, "");
        Files.writeString(root.resolve("lib/src/main/java/b/B.java"), "package b;\nclass B {}\n");

        assertThat(judge(root, List.of()).faults()).singleElement().asString()
                .contains("lib/src/main/java/b/B.java").contains("no SPDX");
    }

    @Test
    void aSourceInAPackageCalledTargetIsJudgedLikeAnyOther() throws IOException {
        Path root = planted("target-package", Planted.APACHE_NAME, "");
        Planted.write(root.resolve("lib/src/main/java/b/target/B.java"), Planted.source("BUSL-1.1", "b.target", "B"));

        assertThat(judge(root, List.of()).faults()).anyMatch(f -> f.contains("1 sources name BUSL-1.1") && f.contains("b/target/B.java"));
    }

    @Test
    void aHeaderBelowTheFirstFiveLinesDoesNotCount() throws IOException {
        Path root = planted("late-header", Planted.APACHE_NAME, "");
        Files.writeString(root.resolve("lib/src/main/java/b/B.java"),
                "package b;\n\n\n\n\n// SPDX-License-Identifier: Apache-2.0\nclass B {}\n");

        assertThat(judge(root, List.of()).faults()).singleElement().asString().contains("no SPDX");
    }

    @Test
    void twoLicencesInOneRepositoryFail() throws IOException {
        Path root = planted("mixed", Planted.APACHE_NAME, "");
        Files.writeString(root.resolve("lib/src/main/java/b/B.java"), Planted.source("BUSL-1.1", "b", "B"));

        assertThat(judge(root, List.of()).faults())
                .anyMatch(f -> f.contains("2 licences"))
                .anyMatch(f -> f.contains("1 sources name BUSL-1.1"));
    }

    @Test
    void aHeaderIsReadAsAWholeAndNotOnlyItsFirstLicence() throws IOException {
        Path root = planted("expression", Planted.APACHE_NAME, "");
        Path source = root.resolve("lib/src/main/java/b/B.java");
        String label = "SPDX-License-Identifier: ";
        Map<String, String> says = new LinkedHashMap<>();
        says.put("// " + label + "Apache-2.0 AND BUSL-1.1\n", "Apache-2.0 AND BUSL-1.1");
        says.put("// " + label + "Apache-2.0 OR GPL-3.0-only\n", "Apache-2.0 OR GPL-3.0-only");
        says.put("// " + label + "Apache-2.0  WITH\tLLVM-exception\r\n", "Apache-2.0 WITH LLVM-exception");
        says.put("// " + label + "Apache-2.0+\n", "Apache-2.0+");
        says.put("// " + label + "Apache-2.0, BUSL-1.1\n", "Apache-2.0, BUSL-1.1");
        says.put("// " + label + "(BUSL-1.1 OR Apache-2.0)\n", "(BUSL-1.1 OR Apache-2.0)");
        says.put("/* " + label + "Apache-2.0 AND BUSL-1.1 */\n", "Apache-2.0 AND BUSL-1.1");
        says.put("// " + label + "Apache-2.0\n// " + label + "BUSL-1.1\n", "Apache-2.0 and also BUSL-1.1");
        says.put("/* " + label + "Apache-2.0 */ /* " + label + "BUSL-1.1 */\n", "Apache-2.0 and also BUSL-1.1");
        says.put("// " + label + "\n// " + label + "Apache-2.0\n", "nothing and also Apache-2.0");
        for (Map.Entry<String, String> one : says.entrySet()) {
            Files.writeString(source, one.getKey() + "package b;\nclass B {}\n");

            assertThat(judge(root, List.of()).faults()).as(one.getKey())
                    .anyMatch(f -> f.startsWith("1 sources name " + one.getValue() + ", not Apache-2.0: "));
        }
    }

    @Test
    void theOpenLicenceIsReadInEveryKindOfComment() throws IOException {
        Path root = planted("comments", Planted.APACHE_NAME, "");
        Path source = root.resolve("lib/src/main/java/b/B.java");
        String label = "SPDX-License-Identifier: Apache-2.0";
        for (String head : List.of("// " + label + "\n", "// " + label + "  \r\n", "/* " + label + " */\n", "/*" + label + "*/\n",
                "/*\n * " + label + "\n */\n", "// " + label + "\n// " + label + "\n")) {
            Files.writeString(source, head + "package b;\nclass B {}\n");

            assertThat(judge(root, List.of()).faults()).as(head).isEmpty();
        }
    }

    @Test
    void aPomThatPublishesAnotherLicenceFails() throws IOException {
        Path root = planted("busl-pom", Planted.APACHE_NAME,
                "<licenses><license><name>Business Source License 1.1</name></license></licenses>");

        assertThat(judge(root, List.of()).faults()).singleElement().asString()
                .contains("lib/pom.xml").contains("publishes BUSL-1.1");
    }

    @Test
    void aLicenceNameNobodyKnowsFailsAndSoDoesAProperty() throws IOException {
        Path unknown = planted("unknown", "The MIT License", "");
        assertThat(judge(unknown, List.of()).faults()).anyMatch(f -> f.contains("'The MIT License', which no guard knows"));

        Path property = planted("property", "${licence.name}", "");
        assertThat(judge(property, List.of()).faults()).anyMatch(f -> f.contains("never a property"));
    }

    @Test
    void anInstalledParentIsReadFromTheMavenRepositoryAndAMissingOneFails() throws IOException {
        Path root = planted("installed-parent", null, "");
        Path maven = Files.createDirectories(tmp.resolve("m2"));
        Planted.install(maven, "de.dappit", "iron-open-parent", "2.1.0", Planted.APACHE_NAME, null);

        assertThat(judge(root, List.of(maven)).faults()).isEmpty();
        assertThat(judge(root, List.of()).faults()).hasSize(2)
                .allMatch(f -> f.contains("de.dappit:iron-open-parent:2.1.0") && f.contains("neither in the repository"));
    }

    /**
     * A repository of two poms under the temp dir: a root holding module {@code lib}, and in each a Java source with an
     * Apache-2.0 header. {@code rootLicence} is the root's licence name; null gives it the installed parent
     * {@code de.dappit:iron-open-parent:2.1.0} instead. {@code libLicences} is put into the module's pom.
     */
    private Path planted(String name, String rootLicence, String libLicences) throws IOException {
        Path root = Files.createDirectories(tmp.resolve(name));
        String parent = rootLicence == null ? Planted.externalParent("de.dappit", "iron-open-parent", "2.1.0") : "";
        String licences = rootLicence == null ? "" : Planted.licences(rootLicence);
        Planted.pom(root, parent + "<groupId>org.example</groupId><artifactId>root</artifactId><version>1</version>"
                + "<packaging>pom</packaging>" + licences + "<modules><module>lib</module></modules>");
        Planted.pom(root.resolve("lib"), Planted.parentInRepo("org.example", "root") + "<artifactId>lib</artifactId>"
                + libLicences);
        Planted.write(root.resolve("src/main/java/a/A.java"), Planted.source(Licences.OPEN, "a", "A"));
        Planted.write(root.resolve("lib/src/main/java/b/B.java"), Planted.source(Licences.OPEN, "b", "B"));
        return root;
    }
}
