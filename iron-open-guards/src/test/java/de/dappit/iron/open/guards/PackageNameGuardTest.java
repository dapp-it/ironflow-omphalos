// SPDX-License-Identifier: Apache-2.0
// Copyright (c) Dapp-IT Solutions GmbH in der Gründung

package de.dappit.iron.open.guards;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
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
 * <p>Read is the package each source declares, the tests' too, and the module a {@code module-info.java} declares: what stands in a
 * comment or in a text is no package. A resource that lies in a package's folder ({@code src/main/resources/com/dappit/...}) is
 * found by that name on the class path, so its folder is held to the same rule.
 *
 * <p>The name says whose a package is, not that it is open: Iron-Flow's main repository, which holds the enterprise edition, names its
 * packages the same way. So a jar on the test class path that holds a package of ours must be an artifact of the list of the open
 * ones ({@link OpenArtifacts}), under whatever coordinates it was installed, or one a module of this repository packed. A source that somebody copied from there into this
 * repository is not found here: its package is one of ours.
 */
class PackageNameGuardTest {

    static final String OURS = "de.dappit";

    /** The domain that is not ours: a resource folder under it is refused. */
    private static final String THEIRS = "com/dappit/";

    private static final String WORD = "\\p{javaJavaIdentifierPart}++";
    private static final String NAME = WORD + "(?:\\s*+\\.\\s*+" + WORD + ")*+";

    /** The declaration of a package, and of the module a module-info.java declares in its place. */
    private static final Pattern PACKAGE = Pattern.compile("package\\s++(" + NAME + ")\\s*+;");
    private static final Pattern MODULE = Pattern.compile("(?:open\\s++)?module\\s++(" + NAME + ")\\s*+\\{");

    /** What may stand before it: white space, a module's imports, and annotations; what is in an annotation's brackets is skipped by hand. */
    private static final Pattern BLANK = Pattern.compile("\\uFEFF?\\s*+");
    private static final Pattern IMPORT = Pattern.compile("import\\s[^;]*+;\\s*+");
    private static final Pattern ANNOTATION = Pattern.compile("@\\s*+" + NAME + "\\s*+");

    private static final Pattern RESOURCE = Pattern.compile("(?:^|/)src/[^/]+/resources/" + THEIRS);

    /** A package of ours in a jar, wherever in it: at its top, below a version, in an application's own classes. */
    private static final Pattern HELD = Pattern.compile("(?:^|/)(?:de|com)/dappit/");

    @Test
    void everyJarWithAPackageOfOursIsAnOpenArtifact() throws IOException {
        OwnModules own = OwnModules.ofThisBuild();
        Jars jars = jars(Repository.testClassPath(), OpenArtifacts.all(own), own);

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
            String kind = source.endsWith("module-info.java") ? "module" : "package";
            String declared = declared(Files.readString(source), kind.equals("module"));
            String rel = Repository.relative(root, source);
            if (declared == null) {
                faults.add(rel + ": declares no " + kind);
            } else if (!declared.equals(OURS) && !declared.startsWith(OURS + ".")) {
                faults.add(rel + ": " + kind + " " + declared + " is not in " + OURS);
            }
        }
        for (Path resource : Repository.files(root, p -> RESOURCE.matcher(Repository.relative(root, p)).find())) {
            faults.add(Repository.relative(root, resource) + ": lies in the folder of a package that is not in " + OURS);
        }
        return faults;
    }

    /** The name of the package, or of the module, a source declares; null when it declares none. */
    private static String declared(String source, boolean module) {
        String code = JavaSource.code(source); // no comment and no text is left in it, so a bracket is a bracket
        Matcher at = BLANK.matcher(code);
        int from = at.lookingAt() ? at.end() : 0;
        while (true) {
            if (module && at.usePattern(IMPORT).region(from, code.length()).lookingAt()) {
                from = at.end();
            } else if (at.usePattern(ANNOTATION).region(from, code.length()).lookingAt()) {
                from = afterBrackets(code, at.end());
            } else {
                boolean found = at.usePattern(module ? MODULE : PACKAGE).region(from, code.length()).lookingAt();
                return found ? at.group(1).replaceAll("\\s", "") : null;
            }
        }
    }

    /** Where the code goes on after the round brackets that open at {@code from}, and after the white space behind them; none open: from. */
    private static int afterBrackets(String code, int from) {
        int open = 0;
        for (int i = from; i < code.length(); i++) {
            char c = code.charAt(i);
            open += c == '(' ? 1 : c == ')' ? -1 : 0;
            if (open <= 0) {
                Matcher blank = BLANK.matcher(code).region(open == 0 && c == ')' ? i + 1 : i, code.length());
                return blank.lookingAt() ? blank.end() : i;
            }
        }
        return code.length();
    }

    /** What was read of the class path and what was refused. */
    record Jars(int read, List<String> faults) {
    }

    static Jars jars(List<String> classPath, Set<String> open, OwnModules own) throws IOException {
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
            String refusal = found != null ? OpenArtifacts.refusal(found.group(), found.artifact(), found.version(), open)
                    : own.packed(jar) ? null // this build has just packed it, and its sources are read above
                    : "it lies in no Maven repository layout, so it is no artifact of the list of the open ones";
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

    /** The arguments of an annotation are read to their own end: one may hold another, and a text may hold a parenthesis. */
    @Test
    void whatAnAnnotationSaysBeforeThePackageIsSkippedWhole() throws IOException {
        for (String before : List.of("@Def(info = @Info(title = \"x\"))", "@Generated(\"by (somebody) else\")", "@A(')') @B({@C(1), @C(2)})",
                "@A(\"\"\"\n  ) package com.dappit.b;\n  \"\"\")", "@a . b . C (/* ) */ 1)", "@A(// )\n 1)")) {
            source("src/main/java/package-info.java", before + "\npackage de.dappit.iron.a;\n");
            assertThat(faults(root)).as(before).isEmpty();

            source("src/main/java/package-info.java", before + "\npackage com.dappit.iron.a;\n");
            assertThat(faults(root)).as(before).containsExactly("src/main/java/package-info.java: package com.dappit.iron.a is not in de.dappit");
        }

        source("src/main/java/package-info.java", "@A((1)\npackage de.dappit.iron.a;\n");
        assertThat(faults(root)).as("an annotation that never ends").containsExactly("src/main/java/package-info.java: declares no package");

        source("src/main/java/package-info.java", "package de /* x */ . dappit\n. prüfung ;\n");
        assertThat(faults(root)).as("a name in pieces, with a letter of its own").isEmpty();
    }

    /** A module descriptor declares a module and no package: its name is held to the same rule. */
    @Test
    void aModuleIsNamedAfterADomainOfOursToo() throws IOException {
        String file = "src/main/java/module-info.java";
        for (String before : List.of("", "// module com.dappit.b {}\n", "import de.dappit.iron.a.Marked;\n@Marked(\"module com.dappit.b {}\")\nopen ",
                "/** Words. */\n@Deprecated(since = \"1\")\n")) {
            source(file, before + "module de.dappit.iron.a {\n    requires java.base;\n}\n");
            assertThat(faults(root)).as(before).isEmpty();

            source(file, before + "module com.dappit.iron.a {\n    exports de.dappit.iron.a;\n}\n");
            assertThat(faults(root)).as(before).containsExactly(file + ": module com.dappit.iron.a is not in de.dappit");
        }

        source(file, "module de.dappitx.a {}\n");
        assertThat(faults(root)).containsExactly(file + ": module de.dappitx.a is not in de.dappit");

        source(file, "package de.dappit.a;\nclass A {}\n");
        assertThat(faults(root)).containsExactly(file + ": declares no module");

        source(file, "");
        source("src/main/java/A.java", "module de.dappit.a {}\n");
        assertThat(faults(root)).containsExactly("src/main/java/A.java: declares no package", file + ": declares no module");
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
                OpenArtifacts.all(), OwnModules.of(root, Map.of())).faults()).satisfiesExactly(
                        one -> assertThat(one).isEqualTo(internal + ": holds de/dappit/iron/auth/A.class, and de.dappit:iron-auth is not on the list"
                                + " of the open artifacts (open-artifacts.txt of iron-open-guards), and in version 2.1.0 it is no module of this repository: one the root's <modules> name, in the root's version"),
                        one -> assertThat(one).contains("holds META-INF/versions/25/de/dappit/iron/auth/A.class, and org.example:lib is not on"),
                        one -> assertThat(one).contains("holds com/dappit/iron/dto/Dto.class, a package that is not in de.dappit"),
                        one -> assertThat(one).contains("libs/thing.zip: holds de/dappit/iron/auth/A.class, and it lies in no Maven repository layout"),
                        one -> assertThat(one).contains("libs/broken.jar: cannot be read"));
    }

    /** Maven hands a module the jar another module of the same build has just packed: it lies beside that module's pom. */
    @Test
    void aJarThisRepositoryBuiltItselfPasses() throws IOException {
        Planted.pom(root, "<groupId>de.dappit</groupId><artifactId>suite</artifactId><version>1</version><modules><module>lib</module></modules>");
        Planted.pom(root.resolve("lib"), Planted.parentInRepo("de.dappit", "suite") + "<artifactId>suite-lib</artifactId>");
        Planted.pom(root.resolve("stray"), Planted.parentInRepo("de.dappit", "suite") + "<artifactId>stray</artifactId>");
        OwnModules own = OwnModules.of(root, Map.of());
        Path main = Planted.zip(root.resolve("lib/target/suite-lib-1.jar"), "de/dappit/lib/A.class");
        Path tests = Planted.zip(root.resolve("lib/target/suite-lib-1-tests.jar"), "de/dappit/lib/ATest.class");
        assertThat(jars(List.of(main.toString(), tests.toString()), OpenArtifacts.all(own), own)).isEqualTo(new Jars(2, List.of()));

        Path former = Planted.zip(root.resolve("lib/target/suite-lib-1-former.jar"), "com/dappit/lib/A.class");
        Path other = Planted.zip(root.resolve("lib/target/iron-auth-2.1.0.jar"), "de/dappit/iron/auth/A.class");
        Path below = Planted.zip(root.resolve("lib/target/x/suite-lib-1.jar"), "de/dappit/iron/auth/A.class");
        Path loose = Planted.zip(root.resolve("lib/suite-lib-1.jar"), "de/dappit/iron/auth/A.class");
        Path nobodys = Planted.zip(root.resolve("tools/target/suite-lib-1.jar"), "de/dappit/iron/auth/A.class");
        Path stray = Planted.zip(root.resolve("stray/target/stray-1.jar"), "de/dappit/iron/auth/A.class");
        Path longer = Planted.zip(root.resolve("lib/target/suite-lib-10.jar"), "de/dappit/iron/auth/A.class");
        assertThat(jars(List.of(stray.toString(), longer.toString()), OpenArtifacts.all(own), own).faults()).as("of no module, and of another version")
                .hasSize(2).allMatch(f -> f.contains("it lies in no Maven repository layout"));
        Path older = Planted.jarOf(root.resolve("m2"), "de.dappit", "suite-lib", "0.9", "de/dappit/iron/auth/A.class");
        Path same = Planted.jarOf(root.resolve("m2"), "de.dappit", "suite-lib", "1", "de/dappit/lib/A.class");
        assertThat(jars(List.of(older.toString(), same.toString()), OpenArtifacts.all(own), own).faults()).as("installed").singleElement().asString()
                .startsWith(older + ": holds de/dappit/iron/auth/A.class, and de.dappit:suite-lib is not on the list");

        assertThat(jars(List.of(former.toString(), other.toString(), below.toString(), loose.toString(), nobodys.toString()), OpenArtifacts.all(own), own).faults())
                .hasSize(5).allMatch(f -> f.contains("it lies in no Maven repository layout") || f.contains("suite-lib-1-former.jar: holds com/dappit/lib/A.class, a package"));
    }

    @Test
    void anOpenArtifactAndAThirdPartysJarPassAndAFolderIsNoJar() throws IOException {
        Path open = Planted.jarOf(root, "de.dappit", "iron-common-dto", "2.1.0", "de/dappit/iron/dto/Dto.class");
        Path third = Planted.jarOf(root, "org.example", "lib", "1", "org/example/de.dappit/A.class");

        assertThat(jars(List.of(open.toString(), third.toString(), root.toString()), OpenArtifacts.all(), OwnModules.of(root, Map.of()))).isEqualTo(new Jars(2, List.of()));
    }

    private void source(String rel, String text) throws IOException {
        Planted.write(root.resolve(rel), text);
    }
}
