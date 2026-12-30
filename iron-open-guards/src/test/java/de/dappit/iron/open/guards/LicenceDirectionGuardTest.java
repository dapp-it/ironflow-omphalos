// SPDX-License-Identifier: Apache-2.0
// Copyright (c) Dapp-IT Solutions GmbH in der Gründung

package de.dappit.iron.open.guards;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * <b>An open repository resolves only open Iron-Flow artifacts, test scope included.</b> Whoever takes an Apache module
 * must never be forced to take a jar under another licence, and its tests are part of what it publishes.
 *
 * <p>The tree judged is the one Maven resolved: every jar on this test JVM's class path. An Iron-Flow jar ({@code de.dappit})
 * must stand on the list of the open artifacts ({@link OpenArtifacts}), or be a module of this repository, and publish Apache-2.0 (its installed pom's
 * {@code <licenses>}, else its parent's). The Iron-Flow main repository, which holds the enterprise edition, builds under the same
 * group, before under {@code com.dappit}, and much of it under Apache-2.0: an open repository depends on releases of open
 * repositories, never on it. Third-party licences are the dependency gate's, not this guard's.
 *
 * <p>Rewritten from Iron-Flow's LicenceDirection guard, which read the edges between the modules of one reactor and whose
 * floors counted dozens of them. A repository of its own has its dependencies as released jars, so this one reads what was
 * resolved; its floor is that the class path was read at all and that its layout was understood.
 */
class LicenceDirectionGuardTest {

    /** What was read and what was refused. */
    record Verdict(int entries, int installedJars, int oursJudged, List<String> faults) {
    }

    @Test
    void everyIronFlowArtifactThisBuildResolvedIsOpen() throws IOException {
        Verdict verdict = judge(Repository.testClassPath(), Repository.mavenRepositories(), OpenArtifacts.all(OwnModules.ofThisBuild()));

        assertThat(verdict.entries()).as("entries of the test class path").isPositive();
        assertThat(verdict.installedJars()).as("jars read in a Maven repository layout (JUnit's among them)").isPositive();
        assertThat(verdict.faults()).as("Iron-Flow artifacts on the test class path that are not open releases").isEmpty();
    }

    /** Judges every class path entry that is an installed jar; an Iron-Flow one must be an open release. */
    static Verdict judge(List<String> classPath, List<Path> mavenRepositories) throws IOException {
        return judge(classPath, mavenRepositories, OpenArtifacts.all());
    }

    static Verdict judge(List<String> classPath, List<Path> mavenRepositories, Set<String> open) throws IOException {
        List<String> faults = new ArrayList<>();
        int installed = 0;
        int ours = 0;
        for (String entry : classPath) {
            Path jar = Path.of(entry).toAbsolutePath().normalize();
            if (!jar.getFileName().toString().endsWith(".jar") || !Files.isRegularFile(jar)) {
                continue; // a directory of classes: this repository's own module, judged by SpdxLicenceGuardTest
            }
            Installed found = installed(jar);
            if (found == null) {
                if (Stream.of(OpenArtifacts.GROUP, OpenArtifacts.FORMER).anyMatch(g -> entry.contains("/" + g.replace('.', '/') + "/"))) {
                    faults.add(jar + ": an Iron-Flow jar that is not in a Maven repository layout, so its licence cannot be read");
                }
                continue;
            }
            installed++;
            if (!OpenArtifacts.ours(found.group())) {
                continue;
            }
            ours++;
            String gav = found.group() + ":" + found.artifact() + ":" + found.version();
            String refusal = OpenArtifacts.refusal(found.group(), found.artifact(), found.version(), open);
            if (refusal != null) {
                faults.add(gav + ": " + refusal);
                continue;
            }
            List<Path> repositories = new ArrayList<>();
            repositories.add(found.repository());
            repositories.addAll(mavenRepositories);
            try {
                String licence = Licences.effective(found.pom(), found.repository(), repositories);
                if (!licence.equals(Licences.OPEN)) {
                    faults.add(gav + ": publishes " + licence + "; an open repository resolves " + Licences.OPEN + " only");
                }
            } catch (IOException e) {
                faults.add(gav + ": " + e.getMessage());
            }
        }
        return new Verdict(classPath.size(), installed, ours, faults);
    }

    /** An installed jar: its coordinates, its pom and the Maven repository it lies in. */
    record Installed(String group, String artifact, String version, Path pom, Path repository) {
    }

    /**
     * The coordinates of a jar that lies in a Maven repository layout ({@code <repo>/<group path>/<artifact>/<version>/
     * <artifact>-<version>[-<classifier>].jar}, with its pom beside it), or null for any other jar.
     */
    static Installed installed(Path jar) throws IOException {
        Path versionDir = jar.getParent();
        if (versionDir == null || versionDir.getParent() == null) {
            return null;
        }
        String version = versionDir.getFileName().toString();
        String artifact = versionDir.getParent().getFileName().toString();
        String name = jar.getFileName().toString();
        if (!name.startsWith(artifact + "-" + version)) {
            return null;
        }
        Path pom = versionDir.resolve(artifact + "-" + version + ".pom");
        if (!Files.isRegularFile(pom)) {
            return null;
        }
        String group = Poms.read(pom).groupId();
        if (group == null) {
            return null;
        }
        Path groupDir = versionDir.getParent().getParent();
        String[] parts = group.split("\\.");
        for (int i = parts.length - 1; i >= 0; i--) {
            if (groupDir == null || !groupDir.getFileName().toString().equals(parts[i])) {
                return null;
            }
            groupDir = groupDir.getParent();
        }
        return groupDir == null ? null : new Installed(group, artifact, version, pom, groupDir);
    }

    // ---- the guard proves each verdict on a planted Maven repository --------------------------------------------------

    @TempDir
    Path maven;

    /** The planted names, as if all of them were open: these cases are about the licence. */
    private static final Set<String> PLANTED = Set.of("deucalion", "mycenae-lib", "child", "bare", "a", "two", "orphan");

    @Test
    void anOpenIronFlowJarAndAThirdPartyJarPass() throws IOException {
        Path open = Planted.jar(maven, "de.dappit", "deucalion", "2.1.0", null);
        Planted.install(maven, "de.dappit", "deucalion", "2.1.0", Planted.APACHE_NAME, null);
        Path tests = Planted.jar(maven, "de.dappit", "deucalion", "2.1.0", "tests");
        Path third = Planted.jar(maven, "org.example", "lib", "1.0", null);
        Planted.install(maven, "org.example", "lib", "1.0", "Some Licence Nobody Here Knows", null);

        Verdict verdict = judge(List.of(open.toString(), tests.toString(), third.toString(), maven.toString()), List.of(), PLANTED);
        assertThat(verdict.faults()).isEmpty();
        assertThat(verdict.installedJars()).isEqualTo(3);
        assertThat(verdict.oursJudged()).as("the third-party jar is not ours to judge").isEqualTo(2);
    }

    @Test
    void anIronFlowJarUnderAnotherLicenceFailsAndSoDoesOneInheritingIt() throws IOException {
        Path busl = Planted.jar(maven, "de.dappit", "mycenae-lib", "2.1.0", null);
        Planted.install(maven, "de.dappit", "mycenae-lib", "2.1.0", Planted.BUSL_NAME, null);
        Path inherited = Planted.jar(maven, "de.dappit", "child", "2.1.0", null);
        Planted.install(maven, "de.dappit", "child", "2.1.0", null, "de.dappit:mycenae:2.1.0");
        Planted.install(maven, "de.dappit", "mycenae", "2.1.0", Planted.BUSL_NAME, null);

        assertThat(judge(List.of(busl.toString(), inherited.toString()), List.of(), PLANTED).faults())
                .containsExactly("de.dappit:mycenae-lib:2.1.0: publishes BUSL-1.1; an open repository resolves Apache-2.0 only",
                        "de.dappit:child:2.1.0: publishes BUSL-1.1; an open repository resolves Apache-2.0 only");
    }

    @Test
    void aBuildOfTheMainRepositoryFailsWhateverItsLicence() throws IOException {
        Path main = Planted.jar(maven, "com.dappit", "iron-common-domain", "2.0.0", null);
        Planted.install(maven, "com.dappit", "iron-common-domain", "2.0.0", Planted.APACHE_NAME, null);

        assertThat(judge(List.of(main.toString()), List.of()).faults()).singleElement().asString()
                .isEqualTo("com.dappit:iron-common-domain:2.0.0: is of the Iron-Flow main repository's build");
    }

    /** The main repository builds under our group too, and much of it under Apache-2.0: neither makes a jar an open release. */
    @Test
    void aJarOfOursThatIsNotOnTheListOfTheOpenOnesFailsWhateverItsLicence() throws IOException {
        Path internal = Planted.jar(maven, "de.dappit", "iron-auth", "2.1.0", null);
        Planted.install(maven, "de.dappit", "iron-auth", "2.1.0", Planted.APACHE_NAME, null);
        Path below = Planted.jar(maven, "de.dappit.iron", "iron-common-dto", "2.1.0", null);
        Planted.install(maven, "de.dappit.iron", "iron-common-dto", "2.1.0", Planted.APACHE_NAME, null);
        Path open = Planted.jar(maven, "de.dappit", "iron-common-dto", "2.1.0", null);
        Planted.install(maven, "de.dappit", "iron-common-dto", "2.1.0", Planted.APACHE_NAME, null);

        Verdict verdict = judge(List.of(internal.toString(), below.toString(), open.toString()), List.of());
        assertThat(verdict.oursJudged()).isEqualTo(3);
        assertThat(verdict.faults()).containsExactly(
                "de.dappit:iron-auth:2.1.0: is not on the list of the open artifacts (open-artifacts.txt of iron-open-guards), and in version 2.1.0 it is no module of this repository: one the root's <modules> name, in the root's version",
                "de.dappit.iron:iron-common-dto:2.1.0: is not on the list of the open artifacts (open-artifacts.txt of iron-open-guards), and in version 2.1.0 it is no module of this repository: one the root's <modules> name, in the root's version");
    }

    /** An installed module of the repository under test is known by its own poms; its licence is judged like any other's. */
    @Test
    void anInstalledModuleOfThisRepositoryPassesByItsOwnPomAndItsLicenceCounts() throws IOException {
        Path root = maven.resolve("suite");
        Planted.pom(root, "<groupId>de.dappit</groupId><artifactId>suite-lib</artifactId><version>1</version>");
        OwnModules own = OwnModules.of(root, Map.of());
        Path same = Planted.jarOf(maven, "de.dappit", "suite-lib", "1");
        Path older = Planted.jarOf(maven, "de.dappit", "suite-lib", "0.9");
        assertThat(judge(List.of(same.toString(), older.toString()), List.of(), OpenArtifacts.all(own)).faults()).as("the same name in another version")
                .singleElement().asString().startsWith("de.dappit:suite-lib:0.9: is not on the list of the open artifacts");
        Path other = Planted.jarOf(maven, "de.dappit", "iron-auth", "1");
        assertThat(judge(List.of(same.toString(), other.toString()), List.of(), OpenArtifacts.all(own)).faults())
                .singleElement().asString().startsWith("de.dappit:iron-auth:1: is not on the list of the open artifacts");

        Planted.install(maven, "de.dappit", "suite-lib", "1", Planted.BUSL_NAME, null);
        assertThat(judge(List.of(same.toString()), List.of(), OpenArtifacts.all(own)).faults()).singleElement().asString().contains("publishes BUSL-1.1");
    }

    @Test
    void anIronFlowJarWhoseLicenceCannotBeReadFails() throws IOException {
        Path noLicence = Planted.jar(maven, "de.dappit", "bare", "2.1.0", null);
        Planted.install(maven, "de.dappit", "bare", "2.1.0", null, null);
        Path loose = Files.createDirectories(maven.resolve("loose/de/dappit/x")).resolve("x.jar");
        Files.write(loose, new byte[0]);

        assertThat(judge(List.of(noLicence.toString(), loose.toString()), List.of(), PLANTED).faults())
                .anyMatch(f -> f.startsWith("de.dappit:bare:2.1.0") && f.contains("publishes no licence"))
                .anyMatch(f -> f.contains("not in a Maven repository layout"));
    }

    /** An Iron-Flow jar whose place does not say what it is: no licence is read from a pom that may be another's. */
    @Test
    void anIronFlowJarWhoseFolderNamePomOrGroupDoNotFitFails() throws IOException {
        Planted.install(maven, "de.dappit", "deucalion", "2.1.0", Planted.APACHE_NAME, null);
        Path folder = Planted.jar(maven, "de.dappit", "deucalion", "2.1.0", null).getParent();
        Path otherName = Files.write(folder.resolve("mycenae-2.1.0.jar"), new byte[0]);
        Path noPom = Planted.jar(maven, "de.dappit", "deucalion", "2.2.0", null);
        Path noGroup = Planted.jar(maven, "de.dappit", "nameless", "1", null);
        Planted.write(noGroup.resolveSibling("nameless-1.pom"), "<project><artifactId>nameless</artifactId>" + Planted.licences(Planted.APACHE_NAME) + "</project>\n");
        Path otherGroup = Planted.jar(maven, "de.dappit", "strange", "1", null);
        Planted.write(otherGroup.resolveSibling("strange-1.pom"), "<project><groupId>org.example</groupId><artifactId>strange</artifactId><version>1</version>"
                + Planted.licences(Planted.APACHE_NAME) + "</project>\n");

        for (Path jar : List.of(otherName, noPom, noGroup, otherGroup)) {
            Verdict verdict = judge(List.of(jar.toString()), List.of(), PLANTED);
            assertThat(verdict.faults()).as(jar.toString()).containsExactly(jar + ": an Iron-Flow jar that is not in a Maven repository layout, so its licence cannot be read");
            assertThat(verdict.installedJars()).as(jar.toString()).isZero();
        }
    }

    @Test
    void aJarAtTheTopLiesInNoMavenRepository() throws IOException {
        assertThat(installed(Path.of("/x.jar"))).isNull();
    }

    @Test
    void aParentChainThatNamesNoOneLicenceFails() throws IOException {
        Path circle = Planted.jar(maven, "de.dappit", "a", "1", null);
        Planted.install(maven, "de.dappit", "a", "1", null, "de.dappit:b:1");
        Planted.install(maven, "de.dappit", "b", "1", null, "de.dappit:a:1");
        Path two = Planted.jar(maven, "de.dappit", "two", "1", null);
        Planted.write(two.resolveSibling("two-1.pom"), "<project><groupId>de.dappit</groupId><artifactId>two</artifactId><version>1</version><licenses><license><name>"
                + Planted.APACHE_NAME + "</name></license><license><name>" + Planted.BUSL_NAME + "</name></license></licenses></project>\n");
        Path orphan = Planted.jar(maven, "de.dappit", "orphan", "1", null);
        Planted.install(maven, "de.dappit", "orphan", "1", null, "de.dappit:gone:7");

        assertThat(assertTimeoutPreemptively(Duration.ofSeconds(20), () -> judge(List.of(circle.toString()), List.of(), PLANTED).faults()))
                .singleElement().asString().startsWith("de.dappit:a:1: the parent chain of ").contains(" returns to ");
        assertThat(judge(List.of(two.toString()), List.of(), PLANTED).faults()).singleElement().asString()
                .startsWith("de.dappit:two:1: ").endsWith("two-1.pom declares 2 licences; an open repository publishes one");
        assertThat(judge(List.of(orphan.toString()), List.of(), PLANTED).faults()).singleElement().asString()
                .startsWith("de.dappit:orphan:1: the parent de.dappit:gone:7 of ").contains("is neither in the repository nor installed in");
    }

    /** A parent beside the checkout is on this machine only: whoever clones the repository does not have it. */
    @Test
    void aParentThatLiesOutsideTheRepositoryIsNotRead() throws IOException {
        Planted.pom(maven.resolve("outside"), "<groupId>de.dappit</groupId><artifactId>p</artifactId><version>1</version>" + Planted.licences(Planted.APACHE_NAME));
        Path root = maven.resolve("repo");
        Path pom = Planted.pom(root, "<parent><groupId>de.dappit</groupId><artifactId>p</artifactId><version>1</version><relativePath>../outside/pom.xml</relativePath></parent>"
                + "<artifactId>lib</artifactId>");
        assertThatThrownBy(() -> Licences.effective(pom, root, List.of())).isInstanceOf(IOException.class)
                .hasMessageStartingWith("the parent de.dappit:p:1 of ").hasMessageContaining("is neither in the repository nor installed in");
        assertThat(Licences.effective(pom, maven, List.of())).as("inside the repository it is read").isEqualTo(Licences.OPEN);
    }
}
