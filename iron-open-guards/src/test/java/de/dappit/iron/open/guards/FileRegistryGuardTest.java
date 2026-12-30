// SPDX-License-Identifier: Apache-2.0
// Copyright (c) Dapp-IT Solutions GmbH in der Gründung

package de.dappit.iron.open.guards;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.yaml.snakeyaml.LoaderOptions;
import org.yaml.snakeyaml.Yaml;
import org.yaml.snakeyaml.constructor.SafeConstructor;

/**
 * <b>Every file of the repository has exactly one entry in its file registry</b>, {@value #REGISTRY}: a family (a folder
 * pattern and the kinds of file it takes), or a line of its own with its digest for a file that can hide something or is
 * somebody else's (an archive, a certificate, a font). The registry says what git cannot: what a file is for, who made it,
 * whose licence it has. A file whose first five lines name a licence names its family's.
 *
 * <p>The same rules as Iron-Flow's {@code scripts/file-registry.mjs check}, written in Java so that a repository of its own
 * needs no Node to keep them. The files are the ones git holds or would add ({@code git ls-files --cached --others
 * --exclude-standard}): a new file needs its entry before it is committed. No git, no registry, no family or no file fails.
 *
 * <p>Where a family may take its files from is pinned by one set of vectors, {@value #PLACES}: Iron-Flow's own, staged into every
 * repository byte for byte by its {@code scripts/security/split_scanners.py}, so that two lists never drift apart. The guard
 * reads that copy and keeps no list of its own, and it checks its rule against the vectors before it judges a registry, as
 * Iron-Flow's does: a copy it cannot read, or one without a place of each verdict, is a fault.
 */
class FileRegistryGuardTest {

    static final String REGISTRY = "docs/registry/files.yaml";
    static final String PLACES = "docs/registry/places.yaml";


    @Test
    void everyFileOfTheRepositoryHasOneEntry() throws IOException, InterruptedException {
        Path root = Repository.root();
        List<String> files = gitFiles(root);

        assertThat(files).as("files git holds or would add under " + root).isNotEmpty();
        assertThat(faults(root, files)).as("where " + REGISTRY + " and the files differ").isEmpty();
    }

    /** The repository's files, relative to its root, as git sees them; fails when git cannot say. */
    static List<String> gitFiles(Path root) throws IOException, InterruptedException {
        Process git = new ProcessBuilder("git", "-C", root.toString(), "-c", "core.quotePath=false", "ls-files", "-z",
                "--cached", "--others", "--exclude-standard").redirectErrorStream(false).start();
        byte[] out;
        byte[] err;
        try (InputStream stdout = git.getInputStream(); InputStream stderr = git.getErrorStream()) {
            out = stdout.readAllBytes();
            err = stderr.readAllBytes();
        }
        if (!git.waitFor(60, TimeUnit.SECONDS) || git.exitValue() != 0) {
            throw new IOException("git ls-files in " + root + " failed: " + new String(err, StandardCharsets.UTF_8).trim());
        }
        List<String> files = new ArrayList<>();
        for (String one : new String(out, StandardCharsets.UTF_8).split("\0")) {
            if (!one.isEmpty() && Files.isRegularFile(root.resolve(one))) {
                files.add(one);
            }
        }
        return files;
    }

    /** A family as the registry writes it, its patterns made ready. */
    private record Family(String id, Map<String, Object> raw, List<Pattern> in, List<Pattern> but, Set<String> kinds) {

        boolean takes(String file) {
            return kinds.contains(kind(file)) && in.stream().anyMatch(p -> p.matcher(file).matches())
                    && but.stream().noneMatch(p -> p.matcher(file).matches());
        }
    }

    /** A family names its folder: a place that begins with {@code *} takes files from everywhere. The bare {@code *} is the top's own files. */
    static boolean fromEverywhere(String place) {
        return place.startsWith("*") && !place.equals("*");
    }

    /** The rule against the vectors ({@value #PLACES}) of the repository it judges, before it judges; one it cannot check says so. */
    @SuppressWarnings("unchecked")
    static List<String> rulesHold(Path root) {
        Object vectors;
        try {
            vectors = new Yaml(new SafeConstructor(new LoaderOptions())).load(Files.readString(root.resolve(PLACES)));
        } catch (IOException | RuntimeException e) {
            return List.of(PLACES + " cannot be read: the rule is not checked (" + e.getClass().getSimpleName() + ")");
        }
        Object listed = vectors instanceof Map<?, ?> m ? m.get("places") : null;
        List<Map<String, Object>> places = new ArrayList<>();
        if (listed instanceof List<?> list) {
            list.stream().filter(Map.class::isInstance).forEach(one -> places.add((Map<String, Object>) one));
        }
        if (places.stream().noneMatch(one -> Boolean.TRUE.equals(one.get("everywhere")))
                || places.stream().noneMatch(one -> Boolean.FALSE.equals(one.get("everywhere")))) {
            return List.of(PLACES + " holds no place of one verdict or the other: the rule is not checked");
        }
        List<String> out = new ArrayList<>();
        for (Map<String, Object> one : places) {
            String place = String.valueOf(one.get("place"));
            if (!Boolean.valueOf(fromEverywhere(place)).equals(one.get("everywhere"))) {
                out.add(PLACES + ": the rule reads " + place + " as " + (fromEverywhere(place) ? "from everywhere" : "naming its folder")
                        + ", its vector does not");
            }
        }
        return out;
    }

    /** Every place where the registry and the files differ. */
    @SuppressWarnings("unchecked")
    static List<String> faults(Path root, List<String> files) throws IOException {
        List<String> out = new ArrayList<>(rulesHold(root));
        Path at = root.resolve(REGISTRY);
        if (!Files.isRegularFile(at)) {
            out.add(REGISTRY + " is missing: every file of an open repository has an entry in it");
            return out;
        }
        Map<String, Object> registry = new Yaml(new SafeConstructor(new LoaderOptions())).load(Files.readString(at));
        Map<String, Object> licences = map(registry, "licences");
        Map<String, Object> makers = map(registry, "makers");
        Set<String> ofItsOwn = new HashSet<>(strings(registry.get("of_its_own")));
        List<Family> families = new ArrayList<>();
        Set<String> ids = new HashSet<>();
        for (Map<String, Object> one : (List<Map<String, Object>>) registry.getOrDefault("families", List.of())) {
            String id = String.valueOf(one.get("id"));
            String what = "the family " + id;
            for (String field : List.of("is", "by", "licence", "answers")) {
                if (String.valueOf(one.getOrDefault(field, "")).isBlank()) {
                    out.add(what + " does not say: " + field);
                }
            }
            if (one.get("licence") != null && !licences.containsKey(String.valueOf(one.get("licence")))) {
                out.add(what + " names the licence " + one.get("licence") + ", which the registry does not know");
            }
            if (one.get("by") != null && !makers.containsKey(String.valueOf(one.get("by")))) {
                out.add(what + " says it is made by " + one.get("by") + ", which the registry does not know");
            }
            if ("a program".equals(one.get("by")) && String.valueOf(one.getOrDefault("again", "")).isBlank()) {
                out.add(what + " is made by a program and does not say how it is made again");
            }
            if (!ids.add(id)) {
                out.add(what + " stands there twice");
            }
            for (String place : strings(one.get("in"))) {
                if (fromEverywhere(place)) {
                    out.add(what + " takes files from everywhere (" + place + "): a family names its folder");
                }
            }
            for (String each : strings(one.get("kinds"))) {
                if (ofItsOwn.contains(each)) {
                    out.add(what + " takes ." + each + " files: each of those needs a line of its own");
                } else if (each.contains("*") || each.contains("{")) {
                    out.add(what + " takes the kind " + each + ": a kind is named, not guessed");
                }
            }
            families.add(new Family(id, one, strings(one.get("in")).stream().map(FileRegistryGuardTest::shape).toList(),
                    strings(one.get("but")).stream().map(FileRegistryGuardTest::shape).toList(),
                    new HashSet<>(strings(one.get("kinds")))));
        }
        Map<String, Map<String, Object>> own = new LinkedHashMap<>();
        for (Map<String, Object> one : (List<Map<String, Object>>) registry.getOrDefault("own", List.of())) {
            String file = String.valueOf(one.get("file"));
            if (own.put(file, one) != null) {
                out.add(file + " has two lines of its own");
            }
            for (String field : List.of("is", "from", "licence", "models", "sha256")) {
                if (String.valueOf(one.getOrDefault(field, "")).isBlank()) {
                    out.add(file + " does not say: " + field);
                }
            }
            if (one.get("licence") != null && !licences.containsKey(String.valueOf(one.get("licence")))) {
                out.add(file + " names the licence " + one.get("licence") + ", which the registry does not know");
            }
            if (!files.contains(file)) {
                out.add(file + " has a line of its own and is not in the repository");
            } else if (!digest(root.resolve(file)).equals(String.valueOf(one.get("sha256")))) {
                out.add(file + " is not the file that was looked into: its digest has changed");
            }
        }
        Map<String, List<String>> takes = new LinkedHashMap<>();
        families.forEach(f -> takes.put(f.id(), new ArrayList<>()));
        for (String file : files) {
            if (own.containsKey(file)) {
                continue;
            }
            List<Family> found = families.stream().filter(f -> f.takes(file)).toList();
            if (found.size() == 1) {
                Family family = found.get(0);
                takes.get(family.id()).add(file);
                String says = spdx(root.resolve(file));
                if (says != null && !says.equals(String.valueOf(family.raw().get("licence")))) {
                    out.add(file + " says " + says + ", its family " + family.id() + " says " + family.raw().get("licence"));
                }
            } else if (found.size() > 1) {
                out.add(file + " belongs to " + found.size() + " families: " + found.stream().map(Family::id).toList());
            } else if (ofItsOwn.contains(kind(file))) {
                out.add(file + " has no line of its own: look into it, then give it one with its sha256");
            } else {
                out.add(file + " belongs to no family");
            }
        }
        takes.forEach((id, taken) -> {
            if (taken.isEmpty()) {
                out.add("the family " + id + " has no file any more");
            }
        });
        if (families.isEmpty()) {
            out.add(REGISTRY + " names no family");
        }
        return out;
    }

    /** The kind of a file: its ending, or its whole name when it has none ({@code Dockerfile}, {@code .gitignore}). */
    static String kind(String file) {
        String name = file.substring(file.lastIndexOf('/') + 1);
        int dot = name.lastIndexOf('.');
        return dot > 0 ? name.substring(dot + 1).toLowerCase(java.util.Locale.ROOT) : name;
    }

    /** {@code **} any folders, {@code *} anything inside one name, {@code {a,b}} one of them; nothing else is special. */
    static Pattern shape(String glob) {
        StringBuilder regex = new StringBuilder("^");
        int i = 0;
        while (i < glob.length()) {
            if (glob.startsWith("**/", i)) {
                regex.append("(?:[^/]+/)*");
                i += 3;
            } else if (glob.startsWith("**", i)) {
                regex.append(".+");
                i += 2;
            } else if (glob.charAt(i) == '*') {
                regex.append("[^/]*");
                i++;
            } else if (glob.charAt(i) == '{' && glob.indexOf('}', i) > i) {
                int end = glob.indexOf('}', i);
                List<String> options = new ArrayList<>();
                for (String one : glob.substring(i + 1, end).split(",", -1)) {
                    options.add(Pattern.quote(one));
                }
                regex.append("(?:").append(String.join("|", options)).append(")");
                i = end + 1;
            } else {
                regex.append(Pattern.quote(String.valueOf(glob.charAt(i))));
                i++;
            }
        }
        return Pattern.compile(regex.append("$").toString());
    }

    /** What a text file says about its licence in its first five lines, or null; a binary file says nothing. */
    private static String spdx(Path file) throws IOException {
        byte[] all = Files.readAllBytes(file);
        for (int i = 0; i < Math.min(2048, all.length); i++) {
            if (all[i] == 0) {
                return null;
            }
        }
        String says = Licences.spdx(new String(all, StandardCharsets.UTF_8));
        return says.isEmpty() ? null : says;
    }

    private static String digest(Path file) throws IOException {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(file)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("this JVM has no SHA-256", e);
        }
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> map(Map<String, Object> registry, String key) {
        Object value = registry.get(key);
        return value instanceof Map<?, ?> m ? (Map<String, Object>) m : Map.of();
    }

    private static List<String> strings(Object value) {
        if (value == null) {
            return List.of();
        }
        if (value instanceof List<?> list) {
            return list.stream().map(String::valueOf).toList();
        }
        return List.of(String.valueOf(value));
    }

    // ---- the guard proves each verdict on a planted repository --------------------------------------------------------

    @TempDir
    Path tmp;

    private static final String HEAD = """
            makers:
              a person or an agent: "written by hand"
              somebody else: "made outside this project"
            licences:
              Apache-2.0: {means: "open source", models: "yes"}
            of_its_own: [jar, pem]
            """;
    private static final String FAMILIES = """
            families:
              - {id: build, is: "the poms", in: ["pom.xml", "lib/pom.xml"], kinds: [xml], by: a person or an agent, licence: Apache-2.0, answers: the maintainers}
              - {id: code, is: "the sources", in: ["lib/src/**"], but: ["lib/src/test/**"], kinds: [java], by: a person or an agent, licence: Apache-2.0, answers: the maintainers}
            """;

    private Path planted(String name, String registry) throws IOException, InterruptedException {
        Path root = Files.createDirectories(tmp.resolve(name));
        Process init = new ProcessBuilder("git", "init", "-q", root.toString()).redirectErrorStream(true).start();
        byte[] said = init.getInputStream().readAllBytes();
        assertThat(init.waitFor()).as("git init: %s", new String(said, StandardCharsets.UTF_8)).isZero();
        Planted.write(root.resolve("pom.xml"), "<!-- SPDX-License-Identifier: Apache-2.0 -->\n<project/>\n");
        Planted.write(root.resolve("lib/pom.xml"), "<project/>\n");
        Planted.write(root.resolve("lib/src/main/java/A.java"), Planted.source("Apache-2.0", "a", "A"));
        Planted.write(root.resolve(REGISTRY), registry);
        Files.copy(Repository.root().resolve(PLACES), root.resolve(PLACES));
        return root;
    }

    /** The planted repository's registry needs a family for itself: the yaml file is a file of the repository too. */
    private static final String REGISTRY_FAMILY =
            "  - {id: registry, is: \"this list\", in: [\"docs/registry/*\"], kinds: [yaml], by: a person or an agent, licence: Apache-2.0, answers: the maintainers}\n";

    private List<String> judge(Path root) throws IOException, InterruptedException {
        return faults(root, gitFiles(root));
    }

    @Test
    void aRepositoryWhoseFilesEachHaveOneEntryIsClean() throws IOException, InterruptedException {
        Path root = planted("clean", HEAD + FAMILIES + REGISTRY_FAMILY);

        assertThat(gitFiles(root)).as("untracked files count: a new file needs its entry before it is committed")
                .containsExactlyInAnyOrder("pom.xml", "lib/pom.xml", "lib/src/main/java/A.java", REGISTRY, PLACES);
        assertThat(judge(root)).isEmpty();
    }

    @Test
    void aFileWithoutAFamilyAFileInTwoAndAnEmptyFamilyFail() throws IOException, InterruptedException {
        Path root = planted("orphans", HEAD + FAMILIES + REGISTRY_FAMILY
                + "  - {id: twice, is: \"overlaps code\", in: [\"lib/**\"], kinds: [java], by: a person or an agent, licence: Apache-2.0, answers: the maintainers}\n"
                + "  - {id: empty, is: \"nothing\", in: [\"none/*\"], kinds: [md], by: a person or an agent, licence: Apache-2.0, answers: the maintainers}\n");
        Planted.write(root.resolve("notes.txt"), "a stray file\n");

        assertThat(judge(root)).containsExactlyInAnyOrder(
                "lib/src/main/java/A.java belongs to 2 families: [code, twice]",
                "notes.txt belongs to no family",
                "the family code has no file any more",
                "the family twice has no file any more",
                "the family empty has no file any more");
    }

    @Test
    void aFileOfItsOwnKindNeedsALineWithItsDigest() throws IOException, InterruptedException {
        Path root = planted("own", HEAD + FAMILIES + REGISTRY_FAMILY);
        Planted.write(root.resolve("lib/key.pem"), "-----BEGIN NOTHING-----\n");
        assertThat(judge(root)).containsExactly("lib/key.pem has no line of its own: look into it, then give it one with its sha256");

        String good = digest(root.resolve("lib/key.pem"));
        Files.writeString(root.resolve(REGISTRY), HEAD + FAMILIES + REGISTRY_FAMILY + "own:\n  - {file: lib/key.pem, sha256: "
                + good + ", is: \"a planted file\", from: \"this test\", licence: Apache-2.0, models: \"yes\"}\n");
        assertThat(judge(root)).isEmpty();

        Files.writeString(root.resolve("lib/key.pem"), "-----BEGIN SOMETHING ELSE-----\n");
        assertThat(judge(root)).containsExactly("lib/key.pem is not the file that was looked into: its digest has changed");
    }

    @Test
    void aHeaderThatContradictsItsFamilyAndAnUnknownLicenceOrMakerFail() throws IOException, InterruptedException {
        Path root = planted("contradiction", HEAD + FAMILIES + REGISTRY_FAMILY
                + "  - {id: strange, is: \"x\", in: [\"x/*\"], kinds: [md], by: a robot, licence: Unknown-1.0, answers: nobody}\n");
        Planted.write(root.resolve("lib/src/main/java/B.java"), Planted.source("BUSL-1.1", "b", "B"));
        Planted.write(root.resolve("x/y.md"), "# y\n");

        assertThat(judge(root)).containsExactlyInAnyOrder(
                "the family strange names the licence Unknown-1.0, which the registry does not know",
                "the family strange says it is made by a robot, which the registry does not know",
                "lib/src/main/java/B.java says BUSL-1.1, its family code says Apache-2.0");
    }

    @Test
    void aHeaderIsReadAsAWholeInAFileOfAnyKind() throws IOException, InterruptedException {
        Path root = planted("expression", HEAD + FAMILIES + REGISTRY_FAMILY);
        Path pom = root.resolve("lib/pom.xml");
        String label = "SPDX-License-Identifier: ";

        for (String head : List.of("<!-- " + label + "Apache-2.0 -->\n", "<!--" + label + "Apache-2.0-->\n",
                "<?x y=\"" + label + "Apache-2.0\" z=\"1\"?>\n", "<!--\n  " + label + "Apache-2.0\n-->\n",
                "<!-- the line `SPDX-License-Identifier:` is missing here -->\n", "")) {
            Files.writeString(pom, head + "<project/>\n");
            assertThat(judge(root)).as(head).isEmpty();
        }

        Files.writeString(pom, "<!-- " + label + "Apache-2.0 AND BUSL-1.1 -->\n<project/>\n");
        assertThat(judge(root)).containsExactly("lib/pom.xml says Apache-2.0 AND BUSL-1.1, its family build says Apache-2.0");

        Files.writeString(pom, "<!-- " + label + "Apache-2.0 -->\n<!-- " + label + "BUSL-1.1 -->\n<project/>\n");
        assertThat(judge(root)).containsExactly("lib/pom.xml says Apache-2.0 and also BUSL-1.1, its family build says Apache-2.0");

        Files.writeString(pom, "<!-- " + "a long first line ".repeat(200) + label + "BUSL-1.1 -->\n<project/>\n");
        assertThat(judge(root)).containsExactly("lib/pom.xml says BUSL-1.1, its family build says Apache-2.0");
    }

    @Test
    void aMissingRegistryAndAFamilyFromEverywhereFail() throws IOException, InterruptedException {
        Path root = planted("missing", HEAD + FAMILIES + REGISTRY_FAMILY);
        Files.delete(root.resolve(REGISTRY));
        assertThat(judge(root)).containsExactly(REGISTRY + " is missing: every file of an open repository has an entry in it");

        Path wide = planted("wide", HEAD + FAMILIES + REGISTRY_FAMILY
                + "  - {id: all, is: \"x\", in: [\"**/*.md\"], kinds: [md], by: a person or an agent, licence: Apache-2.0, answers: x}\n");
        assertThat(judge(wide)).contains("the family all takes files from everywhere (**/*.md): a family names its folder");
    }

    @Test
    @SuppressWarnings("unchecked")
    void everyPlaceOfTheSharedVectorsReadsAsItsVectorSaysInTheRuleAndInTheFaults() throws IOException, InterruptedException {
        Map<String, Object> vectors = new Yaml(new SafeConstructor(new LoaderOptions()))
                .load(Files.readString(Repository.root().resolve(PLACES)));
        List<Map<String, Object>> places = (List<Map<String, Object>>) vectors.get("places");
        assertThat(places).as("the vectors hold places of both verdicts")
                .anyMatch(one -> Boolean.TRUE.equals(one.get("everywhere"))).anyMatch(one -> Boolean.FALSE.equals(one.get("everywhere")));
        Path root = planted("vectors", HEAD + FAMILIES + REGISTRY_FAMILY);
        List<String> files = gitFiles(root);
        for (Map<String, Object> one : places) {
            String place = String.valueOf(one.get("place"));
            assertThat(fromEverywhere(place)).as(place).isEqualTo(one.get("everywhere"));
            Files.writeString(root.resolve(REGISTRY), HEAD + FAMILIES + REGISTRY_FAMILY + "  - {id: all, is: \"x\", in: [\"" + place
                    + "\"], kinds: [nothing], by: a person or an agent, licence: Apache-2.0, answers: x}\n");
            String fault = "the family all " + String.valueOf(vectors.get("fault")).replace("{place}", place);
            assertThat(faults(root, files).contains(fault)).as(place).isEqualTo(one.get("everywhere"));
        }
    }

    @Test
    void theCheckReadsTheVectorsBeforeItJudges() throws IOException, InterruptedException {
        Path root = planted("rules", HEAD + FAMILIES + REGISTRY_FAMILY);
        assertThat(rulesHold(root)).isEmpty();
        String vectors = Files.readString(root.resolve(PLACES));
        Files.writeString(root.resolve(PLACES), vectors + "  - {place: \"*/pom.xml\", everywhere: false}\n  - {place: \"docs/*\", everywhere: true}\n");
        List<String> wrong = List.of(PLACES + ": the rule reads */pom.xml as from everywhere, its vector does not",
                PLACES + ": the rule reads docs/* as naming its folder, its vector does not");
        assertThat(rulesHold(root)).isEqualTo(wrong);
        assertThat(judge(root).subList(0, 2)).as("the check of a repository reads its vectors first").isEqualTo(wrong);
        Files.writeString(root.resolve(PLACES), "places: []\n");
        assertThat(rulesHold(root)).containsExactly(PLACES + " holds no place of one verdict or the other: the rule is not checked");
        Files.delete(root.resolve(PLACES));
        assertThat(judge(root)).containsExactly(PLACES + " cannot be read: the rule is not checked (NoSuchFileException)");
    }

    @Test
    void theShapesAreTheRegistrysOwn() {
        assertThat(shape("iron-open-guards/src/**").matcher("iron-open-guards/src/test/java/A.java").matches()).isTrue();
        assertThat(shape("*/pom.xml").matcher("a/pom.xml").matches()).isTrue();
        assertThat(shape("*/pom.xml").matcher("a/b/pom.xml").matches()).isFalse();
        assertThat(shape("**/x.md").matcher("x.md").matches()).isTrue();
        assertThat(shape("{a,b}/c").matcher("b/c").matches()).isTrue();
        assertThat(shape("{a,b}/c").matcher("ab/c").matches()).isFalse();
        assertThat(shape(".mvn/*").matcher(".mvn/maven.config").matches()).isTrue();
        assertThat(kind("Dockerfile")).isEqualTo("Dockerfile");
        assertThat(kind(".gitignore")).isEqualTo(".gitignore");
        assertThat(kind("a/B.JAVA")).isEqualTo("java");
    }

    /** What the guard says when the family {@code sound}, which takes {@code x/y.md}, is written otherwise or followed by more lines. */
    private List<String> judgeSound(String name, String old, String instead, String... more) throws IOException, InterruptedException {
        String sound = "  - {id: sound, is: \"x\", in: [\"x/*\"], kinds: [md], by: a person or an agent, licence: Apache-2.0, answers: x}\n";
        assertThat(sound).contains(old);
        Path root = planted(name, HEAD + FAMILIES + REGISTRY_FAMILY + sound.replace(old, instead) + String.join("", more));
        Planted.write(root.resolve("x/y.md"), "# y\n");
        return judge(root);
    }

    @Test
    void aFamilyThatLeavesSomethingUnsaidIsNamedFieldByField() throws IOException, InterruptedException {
        assertThat(judgeSound("said", "", "")).isEmpty();
        assertThat(judgeSound("no-is", "is: \"x\", ", "")).containsExactly("the family sound does not say: is");
        assertThat(judgeSound("blank-is", "is: \"x\"", "is: \" \"")).containsExactly("the family sound does not say: is");
        assertThat(judgeSound("no-by", "by: a person or an agent, ", "")).containsExactly("the family sound does not say: by");
        assertThat(judgeSound("no-licence", "licence: Apache-2.0, ", "")).containsExactly("the family sound does not say: licence");
        assertThat(judgeSound("no-answers", ", answers: x", "")).containsExactly("the family sound does not say: answers");
    }

    @Test
    void aFamilyAProgramMakesSaysHowItIsMadeAgain() throws IOException, InterruptedException {
        String program = HEAD.replace("licences:", "  a program: \"written by a program\"\nlicences:");
        String made = "  - {id: made, is: \"x\", in: [\"x/*\"], kinds: [md], by: a program, licence: Apache-2.0, answers: x}\n";
        Path root = planted("made", program + FAMILIES + REGISTRY_FAMILY + made);
        Planted.write(root.resolve("x/y.md"), "# y\n");
        assertThat(judge(root)).containsExactly("the family made is made by a program and does not say how it is made again");
        Files.writeString(root.resolve(REGISTRY), program + FAMILIES + REGISTRY_FAMILY + made.replace("by: a program", "by: a program, again: \"run it\""));
        assertThat(judge(root)).isEmpty();
    }

    @Test
    void aFamilyThatStandsThereTwiceIsNamed() throws IOException, InterruptedException {
        assertThat(judgeSound("double", "id: sound", "id: code")).contains("the family code stands there twice");
    }

    @Test
    void aFamilyTakesNoKindThatNeedsALineOfItsOwnAndGuessesNone() throws IOException, InterruptedException {
        assertThat(judgeSound("jars", "kinds: [md]", "kinds: [md, jar, pem]")).containsExactly(
                "the family sound takes .jar files: each of those needs a line of its own",
                "the family sound takes .pem files: each of those needs a line of its own");
        assertThat(judgeSound("guess", "kinds: [md]", "kinds: [md, \"m*\", \"{md,txt}\"]")).containsExactly(
                "the family sound takes the kind m*: a kind is named, not guessed",
                "the family sound takes the kind {md,txt}: a kind is named, not guessed");
    }

    @Test
    void aLineOfItsOwnSaysEverythingOnceAboutAFileThatIsThere() throws IOException, InterruptedException {
        Path root = planted("line", HEAD + FAMILIES + REGISTRY_FAMILY);
        Planted.write(root.resolve("lib/key.pem"), "-----BEGIN NOTHING-----\n");
        String line = "  - {file: lib/key.pem, is: \"a planted file\", from: \"this test\", licence: Apache-2.0, models: \"yes\", sha256: "
                + digest(root.resolve("lib/key.pem")) + "}\n";
        String registry = HEAD + FAMILIES + REGISTRY_FAMILY + "own:\n";
        Files.writeString(root.resolve(REGISTRY), registry + line + line);
        assertThat(judge(root)).containsExactly("lib/key.pem has two lines of its own");
        for (Map.Entry<String, String> field : Map.of("is", "is: \"a planted file\", ", "from", "from: \"this test\", ",
                "licence", "licence: Apache-2.0, ", "models", "models: \"yes\", ").entrySet()) {
            assertThat(line).contains(field.getValue());
            Files.writeString(root.resolve(REGISTRY), registry + line.replace(field.getValue(), ""));
            assertThat(judge(root)).containsExactly("lib/key.pem does not say: " + field.getKey());
        }
        Files.writeString(root.resolve(REGISTRY), registry + line.replaceAll(", sha256: \\w+", ""));
        assertThat(judge(root)).containsExactly("lib/key.pem does not say: sha256",
                "lib/key.pem is not the file that was looked into: its digest has changed");
        Files.writeString(root.resolve(REGISTRY), registry + line.replace("Apache-2.0", "Unknown-1.0"));
        assertThat(judge(root)).containsExactly("lib/key.pem names the licence Unknown-1.0, which the registry does not know");
        Files.writeString(root.resolve(REGISTRY), registry + line + line.replace("lib/key.pem", "lib/gone.pem"));
        assertThat(judge(root)).containsExactly("lib/gone.pem has a line of its own and is not in the repository");
    }

    @Test
    void aRegistryWithoutAFamilyIsRefusedBesideTheFilesNobodyTakes() throws IOException, InterruptedException {
        assertThat(judge(planted("none", HEAD))).contains(REGISTRY + " names no family", "pom.xml belongs to no family");
    }
}
