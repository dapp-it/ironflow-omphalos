// SPDX-License-Identifier: Apache-2.0
// Copyright (c) Dapp-IT Solutions GmbH in der Gründung

package de.dappit.iron.open.guards;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * <b>Every Java package is named after a domain that is ours.</b> A package begins with {@code de.dappit}, as the Maven group
 * does: dappit.de is ours, and dappit.com belongs to somebody else. A package can never be renamed after a release without
 * breaking everyone who imports it, so a wrong one is refused before the first.
 *
 * <p>Read is the package each source declares, the tests' too: what stands in a comment or in a text is no package. A resource
 * that lies in a package's folder ({@code src/main/resources/com/dappit/...}) is found by that name on the class path, so its
 * folder is held to the same rule.
 *
 * <p>The name says whose a package is, not that it is open: Iron-Flow's main repository, which holds the enterprise edition, names its
 * packages the same way. So a jar on the test class path that holds a package of ours must be an artifact of the list of the open
 * ones ({@link OpenArtifacts}), under whatever coordinates it was installed. A source that somebody copied from there into this
 * repository is not found here: its package is one of ours.
 */
class PackageNameGuardTest {

    static final String OURS = "de.dappit";

    /** The domain that is not ours: a resource folder under it is refused. */
    private static final String THEIRS = "com/dappit/";

    /** What may stand before the declaration: white space, comments, and the annotations of a package-info. */
    private static final Pattern DECLARED = Pattern.compile(
            "\\A\\uFEFF?(?:\\s++|//[^\\n]*+|/\\*(?s:.*?)\\*/|@[\\w.]++(?:\\s*+\\([^)]*+\\))?)*+package\\s++([\\w.]++)\\s*+;");

    private static final Pattern RESOURCE = Pattern.compile("(?:^|/)src/[^/]+/resources/" + THEIRS);

    /** A package of ours in a jar, wherever in it: at its top, below a version, in an application's own classes. */
    private static final Pattern HELD = Pattern.compile("(?:^|/)(?:de|com)/dappit/");

    @Test
    void everyJarWithAPackageOfOursIsAnOpenArtifact() throws IOException {
        Jars jars = jars(Repository.testClassPath(), OpenArtifacts.all());

        assertThat(jars.read()).as("jars read (JUnit's among them)").isPositive();
        assertThat(jars.faults()).as("jars on the test class path with a package of ours that are not open artifacts").isEmpty();
    }

    @Test
    void everyPackageIsNamedAfterADomainOfOurs() throws IOException {
        Path root = Repository.root();

        assertThat(Repository.javaSources(root)).as("Java sources read (the module this guard runs in has some)").isNotEmpty();
        assertThat(faults(root)).as("packages outside " + OURS).isEmpty();
    }

    static List<String> faults(Path root) throws IOException {
        List<String> faults = new ArrayList<>();
        for (Path source : Repository.javaSources(root)) {
            Matcher declared = DECLARED.matcher(Files.readString(source));
            String rel = Repository.relative(root, source);
            if (!declared.find()) {
                faults.add(rel + ": declares no package");
            } else if (!declared.group(1).equals(OURS) && !declared.group(1).startsWith(OURS + ".")) {
                faults.add(rel + ": package " + declared.group(1) + " is not in " + OURS);
            }
        }
        for (Path resource : Repository.files(root, p -> RESOURCE.matcher(Repository.relative(root, p)).find())) {
            faults.add(Repository.relative(root, resource) + ": lies in the folder of a package that is not in " + OURS);
        }
        return faults;
    }

    /** What was read of the class path and what was refused. */
    record Jars(int read, List<String> faults) {
    }

    static Jars jars(List<String> classPath, Set<String> open) throws IOException {
        List<String> faults = new ArrayList<>();
        int read = 0;
        for (String entry : classPath) {
            Path jar = Path.of(entry).toAbsolutePath().normalize();
            if (!Files.isRegularFile(jar)) {
                continue; // a directory of classes: this repository's own module, whose sources are read above
            }
            read++;
            List<String> held;
            try (ZipFile zip = new ZipFile(jar.toFile())) {
                held = zip.stream().map(ZipEntry::getName).filter(name -> HELD.matcher(name).find()).sorted().toList();
            } catch (IOException e) {
                faults.add(jar + ": cannot be read, so nobody knows whose packages it holds: " + e.getMessage());
                continue;
            }
            if (held.isEmpty()) {
                continue;
            }
            LicenceDirectionGuardTest.Installed found = LicenceDirectionGuardTest.installed(jar);
            String refusal = found == null ? "it lies in no Maven repository layout, so it is no artifact of the list of the open ones"
                    : OpenArtifacts.refusal(found.group(), found.artifact(), open);
            if (refusal != null) {
                faults.add(jar + ": holds " + held.get(0) + ", and " + (found == null ? "" : found.group() + ":" + found.artifact() + " ") + refusal);
            } else {
                held.stream().filter(name -> name.contains(THEIRS)).findFirst()
                        .ifPresent(name -> faults.add(jar + ": holds " + name + ", a package that is not in " + OURS));
            }
        }
        return new Jars(read, faults);
    }

    // ---- the guard proves each verdict on a planted repository --------------------------------------------------------

    @TempDir
    Path root;

    @Test
    void aPackageOfOursIsCleanWhateverStandsBeforeIt() throws IOException {
        source("src/main/java/A.java", Planted.source(Licences.OPEN, "de.dappit.iron.a", "A"));
        source("src/main/java/B.java", "/* package com.dappit.b; */\n// package com.dappit.b;\npackage de.dappit;\nclass B {}\n");
        source("src/main/java/package-info.java", "/** Words. */\n@Marked(\"x\")\n@Other\npackage de.dappit.iron.a;\n");
        source("src/test/java/T.java", "package de.dappit.t;\nclass T { String planted = \"package com.dappit; class X {}\"; }\n");
        source("src/main/resources/de/dappit/iron/a/words.txt", "com.dappit\n");

        assertThat(faults(root)).isEmpty();
    }

    @Test
    void aPackageOutsideOursIsRefusedInTheCodeAndInTheTests() throws IOException {
        source("lib/src/main/java/A.java", Planted.source(Licences.OPEN, "com.dappit.iron.a", "A"));
        source("lib/src/test/java/T.java", Planted.source(Licences.OPEN, "org.example", "T"));

        assertThat(faults(root)).containsExactly(
                "lib/src/main/java/A.java: package com.dappit.iron.a is not in de.dappit",
                "lib/src/test/java/T.java: package org.example is not in de.dappit");
    }

    @Test
    void aNameThatOnlyBeginsLikeOursAndASourceWithoutAPackageAreRefused() throws IOException {
        source("src/main/java/A.java", Planted.source(Licences.OPEN, "de.dappitx.a", "A"));
        source("src/main/java/B.java", "// package de.dappit.b;\nclass B {}\n");

        assertThat(faults(root)).containsExactly(
                "src/main/java/A.java: package de.dappitx.a is not in de.dappit", "src/main/java/B.java: declares no package");
    }

    /** Maven's own output is beside a pom, never in the folders of the sources; a package may be called as its folder is. */
    @Test
    void aPackageCalledTargetIsReadAndMavensOutputIsNot() throws IOException {
        String foreign = Planted.source(Licences.OPEN, "com.dappit.target", "A");
        source("pom.xml", "<project/>");
        source("lib/pom.xml", "<project/>");
        source("lib/src/main/java/com/dappit/target/A.java", foreign);
        source("lib/src/main/java/com/dappit/node_modules/B.java", foreign);
        source("lib/src/test/java/x/pom.xml", "<project/>");
        source("lib/src/test/java/x/target/C.java", foreign);
        source("tools/target/src/main/java/D.java", foreign);
        source("target/src/main/java/E.java", foreign);
        source("lib/target/generated/src/F.java", foreign);
        source("web/package.json", "{}");
        source("web/node_modules/x/src/G.java", foreign);

        assertThat(faults(root)).extracting(fault -> fault.substring(0, fault.indexOf(':'))).containsExactly(
                "lib/src/main/java/com/dappit/node_modules/B.java", "lib/src/main/java/com/dappit/target/A.java",
                "lib/src/test/java/x/target/C.java", "tools/target/src/main/java/D.java");
    }

    @Test
    void aResourceInTheFolderOfAForeignPackageIsRefused() throws IOException {
        source("src/main/resources/com/dappit/iron/a/words.txt", "a\n");

        assertThat(faults(root)).singleElement().asString().startsWith("src/main/resources/com/dappit/iron/a/words.txt: lies in the folder");
    }

    /** An internal jar of ours is told by the packages in it, under whatever coordinates it was installed. */
    @Test
    void aJarWithAPackageOfOursThatIsNoOpenArtifactIsRefused() throws IOException {
        Path internal = Planted.jarOf(root, "de.dappit", "iron-auth", "2.1.0", "de/dappit/iron/auth/A.class");
        Path renamed = Planted.jarOf(root, "org.example", "lib", "1", "META-INF/versions/25/de/dappit/iron/auth/A.class");
        Path former = Planted.jarOf(root, "de.dappit", "iron-common-dto", "2.1.0", "com/dappit/iron/dto/Dto.class");
        Path loose = Planted.zip(root.resolve("libs/thing.zip"), "de/dappit/iron/auth/A.class");
        Path broken = Planted.write(root.resolve("libs/broken.jar"), "no jar");

        assertThat(jars(List.of(internal.toString(), renamed.toString(), former.toString(), loose.toString(), broken.toString()),
                OpenArtifacts.all()).faults()).satisfiesExactly(
                        one -> assertThat(one).isEqualTo(internal + ": holds de/dappit/iron/auth/A.class, and de.dappit:iron-auth is not on the list"
                                + " of the open artifacts (open-artifacts.txt of iron-open-guards)"),
                        one -> assertThat(one).contains("holds META-INF/versions/25/de/dappit/iron/auth/A.class, and org.example:lib is not on"),
                        one -> assertThat(one).contains("holds com/dappit/iron/dto/Dto.class, a package that is not in de.dappit"),
                        one -> assertThat(one).contains("libs/thing.zip: holds de/dappit/iron/auth/A.class, and it lies in no Maven repository layout"),
                        one -> assertThat(one).contains("libs/broken.jar: cannot be read"));
    }

    @Test
    void anOpenArtifactAndAThirdPartysJarPassAndAFolderIsNoJar() throws IOException {
        Path open = Planted.jarOf(root, "de.dappit", "iron-common-dto", "2.1.0", "de/dappit/iron/dto/Dto.class");
        Path third = Planted.jarOf(root, "org.example", "lib", "1", "org/example/de.dappit/A.class");

        assertThat(jars(List.of(open.toString(), third.toString(), root.toString()), OpenArtifacts.all())).isEqualTo(new Jars(2, List.of()));
    }

    private void source(String rel, String text) throws IOException {
        Planted.write(root.resolve(rel), text);
    }
}
