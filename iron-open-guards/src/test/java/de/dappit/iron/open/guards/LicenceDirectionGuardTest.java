// SPDX-License-Identifier: Apache-2.0
// Copyright (c) Iron-Flow contributors

package de.dappit.iron.open.guards;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * <b>An open repository resolves only open Iron-Flow artifacts, test scope included.</b> Whoever takes an Apache module
 * must never be forced to take a jar under another licence, and its tests are part of what it publishes.
 *
 * <p>The tree judged is the one Maven resolved: every jar on this test JVM's class path. An Iron-Flow jar ({@code de.dappit})
 * must publish Apache-2.0 (its installed pom's {@code <licenses>}, else its parent's). A {@code com.dappit} jar is a build of
 * the Iron-Flow main repository, which holds the enterprise edition: an open repository depends on releases of open
 * repositories, never on it. Third-party licences are the dependency gate's, not this guard's.
 *
 * <p>Rewritten from Iron-Flow's LicenceDirection guard, which read the edges between the modules of one reactor and whose
 * floors counted dozens of them. A repository of its own has its dependencies as released jars, so this one reads what was
 * resolved; its floor is that the class path was read at all and that its layout was understood.
 */
class LicenceDirectionGuardTest {

    private static final List<String> OURS = List.of("de.dappit", "com.dappit");

    /** What was read and what was refused. */
    record Verdict(int entries, int installedJars, int oursJudged, List<String> faults) {
    }

    @Test
    void everyIronFlowArtifactThisBuildResolvedIsOpen() throws IOException {
        Verdict verdict = judge(Repository.testClassPath(), Repository.mavenRepositories());

        assertThat(verdict.entries()).as("entries of the test class path").isPositive();
        assertThat(verdict.installedJars()).as("jars read in a Maven repository layout (JUnit's among them)").isPositive();
        assertThat(verdict.faults()).as("Iron-Flow artifacts on the test class path that are not open releases").isEmpty();
    }

    /** Judges every class path entry that is an installed jar; an Iron-Flow one must be an open release. */
    static Verdict judge(List<String> classPath, List<Path> mavenRepositories) throws IOException {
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
                if (OURS.stream().anyMatch(g -> entry.contains("/" + g.replace('.', '/') + "/"))) {
                    faults.add(jar + ": an Iron-Flow jar that is not in a Maven repository layout, so its licence cannot be read");
                }
                continue;
            }
            installed++;
            if (OURS.stream().noneMatch(g -> found.group().equals(g) || found.group().startsWith(g + "."))) {
                continue;
            }
            ours++;
            String gav = found.group() + ":" + found.artifact() + ":" + found.version();
            if (found.group().equals("com.dappit") || found.group().startsWith("com.dappit.")) {
                faults.add(gav + ": a build of the Iron-Flow main repository; an open repository depends on releases of open"
                        + " repositories (de.dappit) only");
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

    @Test
    void anOpenIronFlowJarAndAThirdPartyJarPass() throws IOException {
        Path open = Planted.jar(maven, "de.dappit", "deucalion", "2.1.0", null);
        Planted.install(maven, "de.dappit", "deucalion", "2.1.0", Planted.APACHE_NAME, null);
        Path tests = Planted.jar(maven, "de.dappit", "deucalion", "2.1.0", "tests");
        Path third = Planted.jar(maven, "org.example", "lib", "1.0", null);
        Planted.install(maven, "org.example", "lib", "1.0", "Some Licence Nobody Here Knows", null);

        Verdict verdict = judge(List.of(open.toString(), tests.toString(), third.toString(), maven.toString()), List.of());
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

        assertThat(judge(List.of(busl.toString(), inherited.toString()), List.of()).faults())
                .containsExactly("de.dappit:mycenae-lib:2.1.0: publishes BUSL-1.1; an open repository resolves Apache-2.0 only",
                        "de.dappit:child:2.1.0: publishes BUSL-1.1; an open repository resolves Apache-2.0 only");
    }

    @Test
    void aBuildOfTheMainRepositoryFailsWhateverItsLicence() throws IOException {
        Path main = Planted.jar(maven, "com.dappit", "iron-common-domain", "2.0.0", null);
        Planted.install(maven, "com.dappit", "iron-common-domain", "2.0.0", Planted.APACHE_NAME, null);

        assertThat(judge(List.of(main.toString()), List.of()).faults()).singleElement().asString()
                .startsWith("com.dappit:iron-common-domain:2.0.0: a build of the Iron-Flow main repository");
    }

    @Test
    void anIronFlowJarWhoseLicenceCannotBeReadFails() throws IOException {
        Path noLicence = Planted.jar(maven, "de.dappit", "bare", "2.1.0", null);
        Planted.install(maven, "de.dappit", "bare", "2.1.0", null, null);
        Path loose = Files.createDirectories(maven.resolve("loose/de/dappit/x")).resolve("x.jar");
        Files.write(loose, new byte[0]);

        assertThat(judge(List.of(noLicence.toString(), loose.toString()), List.of()).faults())
                .anyMatch(f -> f.startsWith("de.dappit:bare:2.1.0") && f.contains("publishes no licence"))
                .anyMatch(f -> f.contains("not in a Maven repository layout"));
    }
}
