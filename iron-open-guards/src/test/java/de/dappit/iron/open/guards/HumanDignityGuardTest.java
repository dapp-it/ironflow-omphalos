// SPDX-License-Identifier: Apache-2.0
// Copyright (c) Dapp-IT Solutions GmbH in der Gründung

package de.dappit.iron.open.guards;

import static de.dappit.iron.open.guards.DignityReading.FLOOR_DOORS;
import static de.dappit.iron.open.guards.DignityReading.FLOOR_UNCONFIGURABLE;
import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.yaml.snakeyaml.LoaderOptions;
import org.yaml.snakeyaml.Yaml;
import org.yaml.snakeyaml.constructor.SafeConstructor;
import org.yaml.snakeyaml.error.YAMLException;

/**
 * <b>Human dignity stands first in every repository, and nothing turns it off</b> (rule 1 of Iron-Flow). Iron-Flow
 * holds it over its own code with {@code HumanDignityStandsFirstInvariantTest}; code that moves into a repository of its own
 * leaves that guard behind, so this one, never weaker, goes with it. Over the repository it runs in:
 * <ul>
 *   <li><b>No setting turns it off.</b> No application, bootstrap, compose or Helm values file, no {@code .env} file, no
 *       AppSettings class, no pom and no {@code .mvn} config names a switch for human dignity, the protected facts or the need
 *       for a law, and no main Java source reads one from the environment, a system property or a Spring property, over how
 *       many lines and by whatever constant it does.</li>
 *   <li><b>A door asks every time.</b> Its steps are looked for in the code, never in a comment or a text, and a question under a
 *       condition is refused ({@link DignityReading}).</li>
 *   <li><b>One list of the protected facts.</b> No main Java source spells two of them as a list: the list is one file,
 *       {@code rights/protected-facts.txt} of the repository that owns it.</li>
 *   <li><b>The floor holds wherever its classes are</b>, declared or not: the checks of Iron-Flow's guard, line by line
 *       ({@link DignityReading#FLOOR_DOORS}, {@link DignityReading#FLOOR_UNCONFIGURABLE}, {@link #FLOOR_FACTS}, {@link #FLOOR_PROOF_READERS}). A main source
 *       of one of those names takes the floor's steps in order, reads no configuration where the floor says so, the facts
 *       file holds the four facts, and {@code RuleMapping.parseDecided}, the one read that does not ask again, is called by
 *       the floor's readers alone, as often as the floor says.</li>
 *   <li><b>The repository declares what it holds</b> ({@code docs/dignity.yaml}): every floor class it holds, with at least
 *       the floor's steps, the facts file with at least its four lines, and its proof readers as they are. A declaration may
 *       add steps, doors, files and unconfigurable classes, and they hold too; it never drops one of the floor's:
 *       a declaration that could would be the switch this guard refuses.</li>
 * </ul>
 * A repository without dignity code declares nothing, and the first two rules still hold. Iron-Flow's main repository keeps its
 * own guard, which also holds the parts that cross repositories.
 */
class HumanDignityGuardTest {

    static final String DECLARATION = "docs/dignity.yaml";
    static final String PROOF_READ = "RuleMapping.parseDecided(";
    static final Set<String> KEYS = Set.of("version", "doors", "files", "unconfigurable", "proofReaders");

    /** The one list of the facts, beside ProtectedFacts, and the facts it holds (its lines :66-68). */
    static final String FACTS = "src/main/resources/rights/protected-facts.txt";
    static final List<String> FLOOR_FACTS = List.of("fact: sexual identity", "fact: disability", "fact: marriage or partnership",
            "fact: gender identity");
    /** Who reads a decided rule without asking again, and how often (its line :49). */
    static final Map<String, Integer> FLOOR_PROOF_READERS = Map.of("CaseController", 2, "OfflineDecisionVerification", 1);

    @Test
    void humanDignityStandsFirstInThisRepository() throws IOException {
        Path root = Repository.root();

        assertThat(settings(root)).as("settings of the repository, its root pom at least").isNotEmpty();
        assertThat(faults(root)).as("human dignity is not up for configuration, and every declared door asks first").isEmpty();
    }

    @Test
    void aSwitchReadInAPackageCalledTargetIsSeen() throws IOException {
        assertThat(faults(plant("src/main/java/x/target/A.java", DignityForms.READS))).containsExactly(
                "src/main/java/x/target/A.java: reads a switch for human dignity from the configuration; nothing turns it off");
    }

    /** The list the scan of dignity-scan.yml is held to as well. */
    @Test
    void everyFormOfASwitchInASettingsFileIsSeenAndWhatOnlyLooksLikeOneIsNot() {
        for (DignityForms.Form form : DignityForms.SWITCHES) {
            assertThat(seen(form)).as("%s:%n%s", form.file(), form.text()).isTrue();
        }
        for (DignityForms.Form form : DignityForms.NONE) {
            assertThat(seen(form)).as("%s, no switch:%n%s", form.file(), form.text()).isFalse();
        }
    }

    private static boolean seen(DignityForms.Form form) {
        String name = form.file().substring(form.file().lastIndexOf('/') + 1);
        assertThat(DignityReading.isSettings(name, form.file())).as("%s is a settings file", form.file()).isTrue();
        return DignityReading.namesASwitch(name, form.text());
    }

    /** The files of the repository that could carry a setting: the ones Iron-Flow's guard reads, the poms and .mvn's config. */
    static List<Path> settings(Path root) throws IOException {
        return Repository.files(root, file -> DignityReading.isSettings(file.getFileName().toString(), Repository.relative(root, file)));
    }

    /** Every main Java source of the repository, by its class name. */
    static Map<String, List<Path>> mainJava(Path root) throws IOException {
        Map<String, List<Path>> out = new TreeMap<>();
        for (Path file : Repository.files(root, file -> file.getFileName().toString().endsWith(".java")
                && ("/" + Repository.relative(root, file)).contains("/src/main/java/"))) {
            String name = file.getFileName().toString();
            out.computeIfAbsent(name.substring(0, name.length() - ".java".length()), type -> new ArrayList<>()).add(file);
        }
        return out;
    }

    /** Every rule above, over the repository at {@code root}; each fault names the file or the class. */
    static List<String> faults(Path root) throws IOException {
        List<String> out = new ArrayList<>();
        for (Path file : settings(root)) {
            if (DignityReading.namesASwitch(file.getFileName().toString(), Files.readString(file))) {
                out.add(Repository.relative(root, file) + ": names a switch for human dignity; it is not up for configuration"
                        + " (Art. 1 and 79 (3) GG)");
            }
        }
        Map<String, List<Path>> java = mainJava(root);
        Map<String, Integer> proofReads = new TreeMap<>();
        Map<String, String> sources = new TreeMap<>();
        for (List<Path> files : java.values()) {
            for (Path file : files) {
                String text = Files.readString(file);
                String rel = Repository.relative(root, file);
                sources.put(rel, text);
                if (text.contains("\"sexual identity\"") && text.contains("\"disability\"")) {
                    out.add(rel + ": spells the protected facts as a list; the one list is the file rights/protected-facts.txt");
                }
                int calls = DignityReading.proofReads(text);
                if (calls > 0) {
                    proofReads.merge(file.getFileName().toString().replace(".java", ""), calls, Integer::sum);
                }
            }
        }
        DignityReading.switchReaders(sources).forEach(rel ->
                out.add(rel + ": reads a switch for human dignity from the configuration; nothing turns it off"));
        Map<String, Object> declaration;
        try {
            declaration = declaration(root);
        } catch (YAMLException e) {
            out.add(DECLARATION + " cannot be read, so it declares nothing: " + e.getMessage().replace('\n', ' '));
            return out;
        }
        for (String key : new TreeSet<>(declaration.keySet())) {
            if (!KEYS.contains(key)) {
                out.add(DECLARATION + ": has the key " + key + "; it holds " + new TreeSet<>(KEYS));
            }
        }
        out.addAll(new LinkedHashSet<>(classFaults(declaration, java)));
        out.addAll(fileFaults(root, declaration));
        for (Map.Entry<String, Integer> read : proofReads.entrySet()) {
            if (!read.getValue().equals(FLOOR_PROOF_READERS.get(read.getKey()))) {
                out.add(read.getKey() + ": calls " + PROOF_READ + " " + read.getValue() + " times; only " + new TreeMap<>(FLOOR_PROOF_READERS)
                        + " read a proof without the first question, and whoever decides something new asks it (RuleMapping.parse)");
            }
        }
        for (Map.Entry<String, Integer> floor : FLOOR_PROOF_READERS.entrySet()) {
            if (java.containsKey(floor.getKey()) && !proofReads.containsKey(floor.getKey())) {
                out.add(floor.getKey() + ": calls " + PROOF_READ + " 0 times, and the floor says " + floor.getValue());
            }
        }
        Map<String, Integer> declared = new TreeMap<>(map(declaration.get("proofReaders")));
        if (!declared.equals(proofReads)) {
            out.add(PROOF_READ + " is called " + proofReads + " and " + DECLARATION + " declares " + declared);
        }
        return new ArrayList<>(new LinkedHashSet<>(out));
    }

    /** The repository's declaration, or an empty one when it has none. */
    static Map<String, Object> declaration(Path root) throws IOException {
        Path file = root.resolve(DECLARATION);
        if (!Files.isRegularFile(file)) {
            return Map.of();
        }
        LoaderOptions options = new LoaderOptions();
        options.setAllowDuplicateKeys(false);
        Object loaded = new Yaml(new SafeConstructor(options)).load(Files.readString(file));
        if (!(loaded instanceof Map<?, ?>)) {
            throw new YAMLException("it is not a map of " + KEYS);
        }
        return map(loaded);
    }

    /** The doors and unconfigurable classes, the floor's and the declared ones, against the main Java sources. */
    static List<String> classFaults(Map<String, Object> declaration, Map<String, List<Path>> java) throws IOException {
        List<String> out = new ArrayList<>();
        Map<String, Object> declared = map(declaration.get("doors"));
        Set<String> doors = new TreeSet<>(declared.keySet());
        FLOOR_DOORS.keySet().stream().filter(java::containsKey).forEach(doors::add);
        for (String door : doors) {
            List<List<String>> sequences = new ArrayList<>(FLOOR_DOORS.getOrDefault(door, List.of()));
            if (declared.containsKey(door)) {
                List<String> steps = strings(declared.get(door));
                for (List<String> floor : FLOOR_DOORS.getOrDefault(door, List.of())) {
                    String dropped = dropped(floor, steps);
                    if (dropped != null) {
                        out.add(door + ": " + DECLARATION + " declares fewer steps than the floor; it drops " + dropped);
                    }
                }
                sequences.add(steps);
            } else {
                out.add(door + ": a door of rule 1, and " + DECLARATION + " does not declare it; it declares every door the floor names");
            }
            String text = source(door, java);
            if (text == null) {
                out.add(held(door, java));
            }
            for (List<String> sequence : text == null ? List.<List<String>>of() : sequences) {
                String missing = DignityReading.missing(door, sequence, text);
                if (missing != null) {
                    out.add(door + ": " + missing);
                }
            }
        }
        List<String> listed = strings(declaration.get("unconfigurable"));
        Set<String> unconfigurable = new TreeSet<>(listed);
        for (String type : FLOOR_UNCONFIGURABLE) {
            if (java.containsKey(type)) {
                unconfigurable.add(type);
                if (!listed.contains(type)) {
                    out.add(type + ": decides about human dignity, and " + DECLARATION + " does not list it as unconfigurable");
                }
            }
        }
        for (String type : unconfigurable) {
            String text = source(type, java);
            if (text == null) {
                out.add(held(type, java));
            }
            for (String read : text == null ? List.<String>of() : DignityReading.configuration(text)) {
                out.add(type + ": decides about human dignity and reads " + read + "; nothing configures it");
            }
        }
        return out;
    }

    /** The first of the floor's {@code steps} that the {@code declared} ones do not hold in order after the ones before it, or null. */
    static String dropped(List<String> steps, List<String> declared) {
        int at = 0;
        for (String step : steps) {
            int found = declared.subList(at, declared.size()).indexOf(step);
            if (found < 0) {
                return step;
            }
            at += found + 1;
        }
        return null;
    }

    /** The declared files and the lines each holds; and the facts file, wherever ProtectedFacts or the file is. */
    static List<String> fileFaults(Path root, Map<String, Object> declaration) throws IOException {
        List<String> out = new ArrayList<>();
        Map<String, Object> declared = map(declaration.get("files"));
        List<Path> facts = Repository.files(root, file -> ("/" + Repository.relative(root, file)).endsWith("/" + FACTS));
        if (mainJava(root).containsKey("ProtectedFacts") || !facts.isEmpty()) {
            if (facts.size() != 1) {
                out.add(FACTS + ": the repository holds the one list of the protected facts " + facts.size() + " times; once,"
                        + " beside ProtectedFacts");
            }
            for (Path file : facts) {
                String rel = Repository.relative(root, file);
                String text = Files.readString(file);
                FLOOR_FACTS.stream().filter(line -> !text.contains(line)).forEach(line -> out.add(rel + ": lacks " + line));
                if (!strings(declared.get(rel)).containsAll(FLOOR_FACTS)) {
                    out.add(rel + ": the one list of the protected facts, and " + DECLARATION + " does not declare it with the floor's"
                            + " four facts");
                }
            }
        }
        for (Map.Entry<String, Object> file : declared.entrySet()) {
            Path at = root.resolve(file.getKey());
            if (!Files.isRegularFile(at)) {
                out.add(file.getKey() + ": declared in " + DECLARATION + " and missing");
                continue;
            }
            String text = Files.readString(at);
            for (String line : strings(file.getValue())) {
                if (!text.contains(line)) {
                    out.add(file.getKey() + ": lacks " + line);
                }
            }
        }
        return new ArrayList<>(new LinkedHashSet<>(out));
    }

    /** The source of the one main class of that name, or null when there is none or more than one ({@link #held}). */
    private static String source(String type, Map<String, List<Path>> java) throws IOException {
        List<Path> found = java.getOrDefault(type, List.of());
        return found.size() == 1 ? Files.readString(found.get(0)) : null;
    }

    /** The fault when the main sources do not hold that class exactly once, or null. */
    private static String held(String type, Map<String, List<Path>> java) {
        int found = java.getOrDefault(type, List.of()).size();
        return found == 1 ? null : type + ": rule 1 names it, and the main sources hold it " + found + " times; once";
    }

    @SuppressWarnings("unchecked")
    private static <V> Map<String, V> map(Object value) {
        return value instanceof Map<?, ?> m ? (Map<String, V>) m : Map.of();
    }

    private static List<String> strings(Object value) {
        return value instanceof List<?> l ? l.stream().map(String::valueOf).toList() : List.of();
    }

    // ---- the guard proves each verdict on planted repositories --------------------------------------------------------

    @TempDir
    Path tmp;

    private int planted;

    private static final String FACT_LINES = "'fact: sexual identity', 'fact: disability', 'fact: marriage or partnership', 'fact: gender identity'";
    private static final String STORE = "class GovernedDocumentStore {\n  public String open(String body) {\n"
            + "    HumanDignity.requireRespected(body);\n    String id = hasher.sha256Hex(body);\n    return repository.save(recordOf(id, domain, documentModel, engine));\n  }\n}\n";
    private static final String DECLARED = "version: 1\n"
            + "doors:\n  GovernedDocumentStore: ['public String open(', 'HumanDignity.requireRespected(', 'hasher.sha256Hex(',"
            + " 'repository.save(recordOf(id, domain, documentModel, engine))']\n  ProtectedFacts: ['\"/rights/protected-facts.txt\"']\n"
            + "files: {src/main/resources/rights/protected-facts.txt: [" + FACT_LINES + "]}\n"
            + "unconfigurable: [ProtectedFacts]\nproofReaders: {CaseController: 2}\n";
    private static final String CASES = "class CaseController {\n  void a() { RuleMapping.parseDecided(x); }\n"
            + "  void b() { RuleMapping.parseDecided(y); }\n}\n";

    /** A repository with a root pom and the main sources and files given as path, text, path, text ... */
    private Path plant(String... files) throws IOException {
        Path root = Files.createDirectories(tmp.resolve("repo-" + ++planted));
        Planted.pom(root, "<groupId>de.dappit</groupId><artifactId>r</artifactId><version>1</version>");
        for (int i = 0; i < files.length; i += 2) {
            if (files[i + 1] == null) {
                Files.deleteIfExists(root.resolve(files[i]));
            } else {
                Planted.write(root.resolve(files[i]), files[i + 1]);
            }
        }
        return root;
    }

    /** A repository that owns doors: a store that asks first, the facts file, a class that reads no setting, the proofs. */
    private Path owner(String... more) throws IOException {
        List<String> files = new ArrayList<>(List.of(DECLARATION, DECLARED,
                "src/main/java/x/GovernedDocumentStore.java", STORE,
                "src/main/java/x/ProtectedFacts.java", "class ProtectedFacts {\n  static final String AT = \"/rights/protected-facts.txt\";\n}\n",
                "src/main/java/x/CaseController.java", CASES,
                "src/main/resources/rights/protected-facts.txt", "fact: sexual identity\nfact: disability\nfact: marriage or partnership\nfact: gender identity\n",
                "src/main/resources/application.yml", "server:\n  port: 8443\n"));
        files.addAll(Arrays.asList(more));
        return plant(files.toArray(String[]::new));
    }

    @Test
    void aRepositoryWithoutDignityCodeAndOneThatOwnsDoorsArePlainSailing() throws IOException {
        assertThat(faults(plant("src/main/java/x/A.java", "class A {\n}\n"))).isEmpty();
        assertThat(faults(owner())).isEmpty();
    }

    @Test
    void aSwitchInAnySettingIsRed() throws IOException {
        assertThat(faults(plant("src/main/resources/application.yml", "app:\n  human-dignity:\n    enabled: false\n")))
                .singleElement().asString().isEqualTo("src/main/resources/application.yml: names a switch for human dignity; it is not up"
                        + " for configuration (Art. 1 and 79 (3) GG)");
        assertThat(faults(plant(".env.prod", "PROTECTED_FACTS=off\n"))).singleElement().asString().startsWith(".env.prod: names a switch");
        assertThat(faults(plant("docker-compose.yml", "services:\n  a:\n    environment:\n      NEEDS_A_LAW: \"false\"\n")))
                .singleElement().asString().startsWith("docker-compose.yml: names a switch");
        assertThat(faults(plant(".mvn/maven.config", "-Dhuman.dignity.enabled=false\n"))).singleElement().asString()
                .startsWith(".mvn/maven.config: names a switch");
        Path pom = plant();
        Planted.pom(pom, "<properties><human.dignity.enabled>false</human.dignity.enabled></properties>");
        assertThat(faults(pom)).singleElement().asString().startsWith("pom.xml: names a switch");
        assertThat(faults(plant("src/main/java/x/A.java", "class A {\n  @Value(\"${app.human-dignity.enabled:true}\") boolean on;\n}\n")))
                .singleElement().asString().isEqualTo("src/main/java/x/A.java: reads a switch for human dignity from the configuration;"
                        + " nothing turns it off");
    }

    @Test
    void aSecondListOfTheFactsIsRed() throws IOException {
        assertThat(faults(plant("src/main/java/x/Facts.java", "class Facts {\n  List<String> ALL = List.of(\"sexual identity\", \"disability\");\n}\n")))
                .singleElement().asString().isEqualTo("src/main/java/x/Facts.java: spells the protected facts as a list; the one list is the"
                        + " file rights/protected-facts.txt");
    }

    @Test
    void aDoorThatStopsAskingOrADeclarationThatNoLongerHoldsIsRed() throws IOException {
        assertThat(faults(owner("src/main/java/x/GovernedDocumentStore.java", STORE.replace("    HumanDignity.requireRespected(body);\n", "")
                + "// HumanDignity.requireRespected( in a comment after the save\n"))).singleElement().asString()
                .isEqualTo("GovernedDocumentStore: the door lacks the step HumanDignity.requireRespected( after the ones before it");
        assertThat(faults(owner("src/main/java/y/GovernedDocumentStore.java", STORE))).singleElement().asString()
                .isEqualTo("GovernedDocumentStore: rule 1 names it, and the main sources hold it 2 times; once");
        assertThat(faults(owner("src/main/java/x/ProtectedFacts.java", "class ProtectedFacts {\n  static final String AT = \"/rights/protected-facts.txt\";\n"
                + "  String a = System.getenv(\"X\");\n}\n")))
                .singleElement().asString().isEqualTo("ProtectedFacts: decides about human dignity and reads System.getenv; nothing configures it");
        assertThat(faults(owner("src/main/resources/rights/protected-facts.txt", "fact: sexual identity\n"))).containsExactly(
                "src/main/resources/rights/protected-facts.txt: lacks fact: disability",
                "src/main/resources/rights/protected-facts.txt: lacks fact: marriage or partnership",
                "src/main/resources/rights/protected-facts.txt: lacks fact: gender identity");
        assertThat(faults(owner(DECLARATION, DECLARED + "switch: off\n"))).singleElement().asString()
                .startsWith(DECLARATION + ": has the key switch");
        assertThat(faults(owner(DECLARATION, DECLARED + "doors: {}\n"))).singleElement().asString()
                .startsWith(DECLARATION + " cannot be read, so it declares nothing:").contains("duplicate key doors");
    }

    @Test
    void aProofReadWhereNothingDeclaresItIsRed() throws IOException {
        assertThat(faults(plant("src/main/java/x/Shortcut.java", "class Shortcut {\n  void a() { RuleMapping.parseDecided(x); }\n}\n")))
                .containsExactly("Shortcut: calls " + PROOF_READ + " 1 times; only {CaseController=2, OfflineDecisionVerification=1} read a"
                        + " proof without the first question, and whoever decides something new asks it (RuleMapping.parse)",
                        PROOF_READ + " is called {Shortcut=1} and " + DECLARATION + " declares {}");
        assertThat(faults(owner("src/main/java/x/CaseController.java", "class CaseController {\n  void a() { RuleMapping.parseDecided(x); }\n}\n")))
                .hasSize(2).anySatisfy(f -> assertThat(f).startsWith("CaseController: calls " + PROOF_READ + " 1 times; only"))
                .anySatisfy(f -> assertThat(f).isEqualTo(PROOF_READ + " is called {CaseController=1} and " + DECLARATION
                        + " declares {CaseController=2}"));
    }

    @Test
    void aDoorOfTheFloorThatNoDeclarationNamesIsRed() throws IOException {
        assertThat(faults(plant("src/main/java/x/GovernedDocumentStore.java", STORE))).singleElement().asString()
                .isEqualTo("GovernedDocumentStore: a door of rule 1, and " + DECLARATION + " does not declare it; it declares every"
                        + " door the floor names");
    }

    @Test
    void aDeclarationWithFewerStepsThanTheFloorIsRed() throws IOException {
        assertThat(faults(owner(DECLARATION, DECLARED.replace("'HumanDignity.requireRespected(', ", "")))).singleElement().asString()
                .isEqualTo("GovernedDocumentStore: " + DECLARATION + " declares fewer steps than the floor; it drops"
                        + " HumanDignity.requireRespected(");
    }

    @Test
    void theFloorHoldsWhereverItsClassesAreDeclaredOrNot() throws IOException {
        assertThat(faults(plant("src/main/java/x/GovernedDocumentStore.java", STORE.replace("    HumanDignity.requireRespected(body);\n", ""))))
                .containsExactly("GovernedDocumentStore: a door of rule 1, and " + DECLARATION + " does not declare it; it declares every door"
                        + " the floor names", "GovernedDocumentStore: the door lacks the step HumanDignity.requireRespected( after the ones"
                        + " before it");
        assertThat(faults(plant("src/main/java/x/HumanDignity.java", "class HumanDignity {\n  @Value(\"${x}\") String x;\n"
                + "  static final Set<String> PROTECTED = ProtectedFacts.ALL;\n  static final Set<String> HELPS = ProtectedFacts.HELPS;\n}\n")))
                .containsExactly("HumanDignity: a door of rule 1, and " + DECLARATION + " does not declare it; it declares every door the"
                        + " floor names", "HumanDignity: decides about human dignity, and " + DECLARATION + " does not list it as unconfigurable",
                        "HumanDignity: decides about human dignity and reads @Value; nothing configures it");
        assertThat(faults(owner("src/main/resources/rights/protected-facts.txt", null))).containsExactly(
                FACTS + ": the repository holds the one list of the protected facts 0 times; once, beside ProtectedFacts",
                FACTS + ": declared in " + DECLARATION + " and missing");
        assertThat(faults(owner("src/main/java/x/CaseController.java", "class CaseController {\n}\n"))).containsExactly(
                "CaseController: calls " + PROOF_READ + " 0 times, and the floor says 2",
                PROOF_READ + " is called {} and " + DECLARATION + " declares {CaseController=2}");
    }

    @Test
    void humanDignitysTwoLinesStandInEitherOrderAsInIronFlowsGuard() throws IOException {
        String dignity = "class HumanDignity {\n  private static final Set<String> HELPS = ProtectedFacts.HELPS;\n"
                + "  public static final Set<String> PROTECTED = ProtectedFacts.ALL;\n}\n";
        assertThat(faults(owner("src/main/java/x/HumanDignity.java", dignity, DECLARATION, DECLARED.replace("unconfigurable: [ProtectedFacts]",
                "unconfigurable: [ProtectedFacts, HumanDignity]").replace("doors:\n", "doors:\n  HumanDignity: ['HELPS = ProtectedFacts.HELPS;',"
                + " 'PROTECTED = ProtectedFacts.ALL;']\n")))).isEmpty();
    }

    private static final String ASKS = "    HumanDignity.requireRespected(body);\n";

    /** What the guard says of a store whose question is replaced by {@code instead}. */
    private String storeThatAsks(String instead) throws IOException {
        List<String> faults = faults(owner("src/main/java/x/GovernedDocumentStore.java", STORE.replace(ASKS, instead)));
        assertThat(faults).as(instead).hasSizeLessThan(2);
        return faults.isEmpty() ? "" : faults.get(0);
    }

    @Test
    void aQuestionInACommentOrInATextAsksNobody() throws IOException {
        String lacks = "GovernedDocumentStore: the door lacks the step HumanDignity.requireRespected( after the ones before it";
        assertThat(storeThatAsks("    // HumanDignity.requireRespected(body);\n")).isEqualTo(lacks);
        assertThat(storeThatAsks("    /* HumanDignity.requireRespected(body); */\n")).isEqualTo(lacks);
        assertThat(storeThatAsks("    log.info(\"HumanDignity.requireRespected(body);\");\n")).isEqualTo(lacks);
        assertThat(storeThatAsks("    log.info(\"\"\"\n      5\" wide\n      HumanDignity.requireRespected(body);\n      \"\"\");\n")).isEqualTo(lacks);
        assertThat(storeThatAsks("    \\u002F\\u002F HumanDignity.requireRespected(body);\n")).isEqualTo(lacks);
        assertThat(storeThatAsks("    NotHumanDignity.requireRespected(body);\n")).isEqualTo(lacks);
    }

    @Test
    void aQuestionUnderAConditionIsRefused() throws IOException {
        String sometimes = "GovernedDocumentStore: the step HumanDignity.requireRespected( does not run every time: ";
        assertThat(storeThatAsks("    if (strict) HumanDignity.requireRespected(body);\n")).isEqualTo(sometimes + "it stands behind 'if'");
        assertThat(storeThatAsks("    if (strict) {\n" + ASKS + "    }\n")).isEqualTo(sometimes + "it stands under 'if (strict)'");
        assertThat(storeThatAsks("    if (lax) {\n    } else {\n" + ASKS + "    }\n")).isEqualTo(sometimes + "it stands under 'else'");
        assertThat(storeThatAsks("    if (GovernedDomains.RULE.equals(domain) && strict) {\n" + ASKS + "    }\n"))
                .isEqualTo(sometimes + "it stands under 'if (GovernedDomains.RULE.equals(domain) && strict)'");
        assertThat(storeThatAsks("    boolean asked = strict && HumanDignity.requireRespected(body);\n")).isEqualTo(sometimes + "it stands behind '&&'");
        assertThat(storeThatAsks("    for (int i = 0; i < times; i++) HumanDignity.requireRespected(body);\n")).isEqualTo(sometimes + "it stands behind 'for'");
        assertThat(storeThatAsks("    switch (mode) {\n      case STRICT: log(); HumanDignity.requireRespected(body);\n    }\n"))
                .isEqualTo(sometimes + "it stands under 'switch (mode)'");
        assertThat(storeThatAsks("    Runnable later = () -> HumanDignity.requireRespected(body);\n")).isEqualTo(sometimes + "it stands behind '->'");
        assertThat(storeThatAsks("    Runnable later = () -> {\n" + ASKS + "    };\n")).startsWith(sometimes + "it stands under 'Runnable later = () ->'");
        assertThat(storeThatAsks("    new Later() {\n    void run() {\n" + ASKS + "    }\n    };\n"))
                .isEqualTo(sometimes + "it stands in another method than the door's");
        assertThat(storeThatAsks("    if (lax) {\n      return save(body);\n    }\n" + ASKS)).isEqualTo(sometimes + "the method may return before it");
        assertThat(storeThatAsks("    try {\n" + ASKS + "    } catch (RuntimeException e) {\n      log(e);\n    }\n"))
                .isEqualTo(sometimes + "its refusal is caught by 'catch (RuntimeException e)', which does not throw it on");
        assertThat(storeThatAsks("    try {\n" + ASKS + "    } catch (RuntimeException e) {\n      if (strict) throw e;\n    }\n"))
                .isEqualTo(sometimes + "its refusal is caught by 'catch (RuntimeException e)', which does not throw it on");
        assertThat(storeThatAsks("    try {\n" + ASKS + "    } finally {\n      return null;\n    }\n"))
                .isEqualTo(sometimes + "its refusal is caught by 'finally', which does not throw it on");
    }

    @Test
    void aQuestionInAnotherMethodAsksNobodyAtThisDoor() throws IOException {
        String elsewhere = "  void never(String body) {\n" + ASKS + "    hasher.sha256Hex(body);\n    repository.save(recordOf(id, domain, documentModel, engine));\n  }\n}\n";
        String store = STORE.replace(ASKS, "");
        assertThat(faults(owner("src/main/java/x/GovernedDocumentStore.java", store.substring(0, store.lastIndexOf("}\n")) + elsewhere)))
                .containsExactly("GovernedDocumentStore: the step HumanDignity.requireRespected( does not run every time: it stands in another method than the door's");
    }

    @Test
    void aQuestionThatIsAskedEveryTimeIsPlainSailing() throws IOException {
        assertThat(storeThatAsks("    // before the vote: if (strict) would be a switch\n" + ASKS)).isEmpty();
        assertThat(storeThatAsks("    if (GovernedDomains.RULE.equals( domain ))\n    {\n" + ASKS + "    }\n")).as("the floor's own condition").isEmpty();
        assertThat(storeThatAsks("    try {\n" + ASKS + "    } catch (IllegalStateException e) {\n      throw new Refused(e);\n    }\n")).isEmpty();
        assertThat(storeThatAsks("    names.map(n -> {\n      return n.strip();\n    });\n" + ASKS)).as("a lambda's own return").isEmpty();
        assertThat(storeThatAsks("    if (extra) {\n" + ASKS + "    }\n" + ASKS)).as("asked again, every time").isEmpty();
        assertThat(storeThatAsks("    {\n" + ASKS + "    }\n")).isEmpty();
    }

    @Test
    void theStepsADeclarationAddsHoldToo() throws IOException {
        String more = DECLARED.replace("'hasher.sha256Hex(',", "'audit.note(', 'hasher.sha256Hex(',");
        String notes = STORE.replace(ASKS, ASKS + "    audit.note(body);\n");
        assertThat(faults(owner(DECLARATION, more, "src/main/java/x/GovernedDocumentStore.java", notes))).isEmpty();
        assertThat(faults(owner(DECLARATION, more))).containsExactly("GovernedDocumentStore: the door lacks the step audit.note( after the ones before it");
        assertThat(faults(owner(DECLARATION, more, "src/main/java/x/GovernedDocumentStore.java", notes.replace("    audit", "    if (loud) audit"))))
                .containsExactly("GovernedDocumentStore: the step audit.note( does not run every time: it stands behind 'if'");
        String door = DECLARED.replace("doors:\n", "doors:\n  Gate: ['void enter(', 'if (person) {', 'ask(']\n");
        String gate = "class Gate {\n  void enter() {\n    if (person) {\n      ask();\n    }\n  }\n}\n";
        assertThat(faults(owner(DECLARATION, door, "src/main/java/x/Gate.java", gate))).as("the condition stands in the declaration").isEmpty();
        assertThat(faults(owner(DECLARATION, door.replace("'if (person) {', ", ""), "src/main/java/x/Gate.java", gate)))
                .containsExactly("Gate: the step ask( does not run every time: it stands under 'if (person)'");
        assertThat(faults(owner(DECLARATION, DECLARED.replace("'HumanDignity.requireRespected('", "'if (strict) {', 'HumanDignity.requireRespected('"),
                "src/main/java/x/GovernedDocumentStore.java", STORE.replace(ASKS, "    if (strict) {\n" + ASKS + "    }\n"))))
                .as("a declaration gives a door of the floor no condition")
                .containsExactly("GovernedDocumentStore: the step HumanDignity.requireRespected( does not run every time: it stands under 'if (strict)'");
    }

    @Test
    void everyDoorOfTheFloorIsHeldToItsConditions() throws IOException {
        String mapping = """
                record RuleMapping(String id) {
                  public static RuleMapping parse(Map<String, Object> body) {
                    return read(body, true);
                  }
                  public static RuleMapping parseDecided(Map<String, Object> body) {
                    return read(body, false);
                  }
                  private static RuleMapping read(Map<String, Object> body, boolean mayStillDecide) {
                    if (mayStillDecide) {
                      requireDignity(body, problems);
                    }
                    if (!problems.isEmpty()) {
                      throw new InvalidRuleMappingException(problems);
                    }
                    return new RuleMapping(id);
                  }
                }
                """;
        String lifecycle = """
                class PolicyLifecycleService {
                  public PolicyProposal propose(String body) {
                    requireDecidable(canonicalBody);
                    ledger.propose(canonicalBody);
                    return null;
                  }
                  private static void requireDecidable(String canonicalBody) {
                    try {
                      if (RuleMapping.KIND.equals(read.path("kind").asText())) {
                        RuleMapping.parse(document);
                      }
                    } catch (JsonProcessingException impossible) {
                      throw new IllegalStateException(impossible);
                    }
                  }
                }
                """;
        assertThat(doorSays("RuleMapping", mapping)).isEmpty();
        assertThat(doorSays("RuleMapping", mapping.replace("if (mayStillDecide)", "if (mayStillDecide && strict)"))).hasSize(1);
        assertThat(doorSays("RuleMapping", mapping.replace("      requireDignity", "      if (strict) requireDignity"))).singleElement().asString()
                .contains("the step requireDignity( does not run every time: it stands behind 'if'");
        assertThat(doorSays("RuleMapping", mapping.replace("if (!problems.isEmpty())", "if (strict && !problems.isEmpty())"))).singleElement().asString()
                .contains("the step throw new InvalidRuleMappingException( does not run every time: it stands under 'if (strict && !problems.isEmpty())'");
        assertThat(doorSays("RuleMapping", mapping.replace("    return read(body, true)", "    if (lax) return read(body, false);\n    return read(body, true)")))
                .singleElement().asString().contains("the step return read(body, true) does not run every time: the method may return before it");
        assertThat(doorSays("PolicyLifecycleService", lifecycle)).isEmpty();
        assertThat(doorSays("PolicyLifecycleService", lifecycle.replace("    requireDecidable(c", "    if (strict) requireDecidable(c"))).hasSize(1);
        assertThat(doorSays("PolicyLifecycleService", lifecycle.replace("path(\"kind\")", "path(\"sort\")"))).as("the floor's condition, its texts included").hasSize(1);
        assertThat(doorSays("PolicyLifecycleService", lifecycle.replace("throw new IllegalStateException(impossible);", "log(impossible);"))).hasSize(1);
        assertThat(doorSays("ProtectedFacts", "class ProtectedFacts {\n  // \"/rights/protected-facts.txt\"\n  String at = \"/other.txt\";\n}\n")).hasSize(1);
        assertThat(doorSays("HumanDignity", "class HumanDignity {\n  // PROTECTED = ProtectedFacts.ALL;\n  Set<String> PROTECTED = Set.of();\n"
                + "  Set<String> HELPS = ProtectedFacts.HELPS;\n}\n")).hasSize(1);
    }

    /** What the guard says of a floor's door, beside that nothing declares it here. */
    private List<String> doorSays(String door, String source) throws IOException {
        return faults(plant("src/main/java/x/" + door + ".java", source)).stream().filter(fault -> fault.contains(": the door lacks ") || fault.contains(": the step ")).toList();
    }

    @Test
    void aSwitchReadInAnyWayIsRed() throws IOException {
        String values = "class A {\n  @Value(\n      \"${app.human-dignity.enabled:true}\")\n  boolean on;\n}\n";
        String constant = "class A {\n  static final String K = \"app.human-dignity\";\n  boolean on = env.getProperty(K, Boolean.class);\n}\n";
        for (String source : List.of(values, constant,
                "class A {\n  @Value(\"${app.gate}\")\n  boolean humanDignity;\n}\n",
                "class A {\n  static final String K = \"app.human-\" + \"dignity\";\n  static final String ON = K + \".on\";\n  boolean on = env\n    .getRequiredProperty(ON) != null;\n}\n",
                "class A {\n  boolean on() {\n    String k = \"HUMAN_DIGNITY\";\n    return System.getenv(k) != null;\n  }\n}\n",
                "class A {\n  boolean on = System.getenv(\n      \"HUMAN_DIGNITY\") != null;\n}\n",
                "class A {\n  String on = System.getenv()\n      .getOrDefault(\n          \"HUMAN_DIGNITY\", \"on\");\n}\n",
                "class A {\n  void a() {\n    var env = System.getenv();\n    env.get(\"PROTECTED_FACTS\");\n  }\n}\n",
                "class A {\n  Object on = Stream.of(\"HUMAN_DIGNITY\")\n      .map(System::getenv);\n}\n",
                "class A {\n  boolean on = Boolean.getBoolean(\"human.dignity\");\n}\n",
                "class A {\n  boolean on = Binder.get(env).bind(\"app.human-dignity\", Boolean.class).get();\n}\n",
                "@ConditionalOnExpression(\"${app.human-dignity:true}\")\nclass A {\n}\n",
                "@ConditionalOnProperty(\n    prefix = \"app\",\n    name = \"human-dignity\")\nclass A {\n}\n",
                "class A {\n  // @Value(\"${app.human-dignity:true}\") as it was refused before, in a comment too\n}\n",
                "@Profile(\"human-dignity\")\nclass A {\n}\n",
                "@Scheduled(cron = \"${app.human-dignity.cron}\")\nclass A {\n}\n",
                "@ConfigurationProperties(\"app\")\nrecord A(int port, boolean humanDignity) {\n}\n",
                "@ConfigurationProperties(\"app\")\nclass A {\n  private Boolean needsALaw = true;\n}\n",
                "@ConfigurationProperties(\"app.human-dignity\")\nrecord A(boolean on) {\n}\n",
                "enum A {\n  GATE(\"app.human-dignity\");\n  String on = System.getProperty(GATE.key);\n}\n")) {
            assertThat(faults(plant("src/main/java/x/A.java", source))).as(source).containsExactly("src/main/java/x/A.java: reads a switch for human"
                    + " dignity from the configuration; nothing turns it off");
        }
    }

    @Test
    void aSwitchWhoseNameStandsInAnotherSourceIsRed() throws IOException {
        String keys = "final class Keys {\n  static final String GATE = \"app.human-dignity\";\n  static final String PORT = \"app.port\";\n}\n";
        assertThat(faults(plant("src/main/java/x/Keys.java", keys, "src/main/java/x/A.java", "class A {\n  String on = env.getProperty(Keys.GATE);\n}\n",
                "src/main/java/x/B.java", "class B {\n  String port = env.getProperty(Keys.PORT);\n}\n",
                "src/main/java/x/C.java", "import static x.Keys.GATE;\nclass C {\n  @Value(GATE)\n  String on;\n}\n",
                "src/main/java/x/D.java", "class D {\n  static final String GATE = \"app.door\";\n  String on = env.getProperty(GATE);\n}\n")))
                .containsExactly("src/main/java/x/A.java: reads a switch for human dignity from the configuration; nothing turns it off",
                        "src/main/java/x/C.java: reads a switch for human dignity from the configuration; nothing turns it off");
        assertThat(faults(plant("src/main/java/x/App.java", "@ConfigurationProperties(\"app\")\nrecord App(List<Ethics> ethics) {\n}\n",
                "src/main/java/x/Ethics.java", "record Ethics(boolean humanDignity) {\n}\n"))).containsExactly(
                "src/main/java/x/Ethics.java: reads a switch for human dignity from the configuration; nothing turns it off");
    }

    @Test
    void codeThatNamesDignityAndReadsNoSwitchIsPlainSailing() throws IOException {
        for (String source : List.of(
                "class A {\n  String port = System.getenv(\"PORT\");\n  void a() {\n    HumanDignity.requireRespected(b);\n  }\n}\n",
                "class A {\n  static final String FILE = \"/rights/protected-facts.txt\";\n  String port = System.getenv(\"PORT\");\n}\n",
                "@ConditionalOnMissingBean(ProtectedFacts.class)\nclass A {\n}\n",
                "class A {\n  A(@Value(\"${app.port}\") int port,\n    ProtectedFacts facts) {\n  }\n}\n",
                "@ConfigurationProperties(\"app\")\nrecord A(int port) {\n  // humanDignity is no field here\n}\n",
                "class A {\n  boolean needsALaw(Fact fact) {\n    return row.get(\"needs_a_law\", Boolean.class);\n  }\n}\n")) {
            assertThat(faults(plant("src/main/java/x/A.java", source))).as(source).isEmpty();
        }
    }

    @Test
    void aQuotedOrSplitKeyInASettingIsRed() throws IOException {
        for (Map.Entry<String, String> setting : Map.of(
                "src/main/resources/application.yml", "app:\n  \"human-dignity\": false\n",
                "src/main/resources/application-live.yml", "'[app.human-dignity.enabled]': false\n",
                "src/main/resources/application-split.yml", "app:\n  human:\n    dignity: false\n",
                "src/main/resources/application-other.yml", "app:\n  strict: ${HUMAN_DIGNITY}\n",
                "src/main/resources/application.json", "{\"app\": {\"humanDignity\": false}}\n",
                "src/main/resources/bootstrap.json", "{\"app.protected-facts\" : []}\n",
                "deploy/compose.yaml", "services:\n  a:\n    environment:\n      - HUMAN_DIGNITY=off\n",
                "stack.env", "HUMAN_DIGNITY=off\n",
                "Dockerfile", "FROM scratch\nENV HUMAN_DIGNITY=off\n",
                "src/main/java/x/AppSettings.java", "record AppSettings(int port, boolean humanDignity) {\n}\n").entrySet()) {
            assertThat(faults(plant(setting.getKey(), setting.getValue()))).as(setting.getKey()).containsExactly(setting.getKey()
                    + ": names a switch for human dignity; it is not up for configuration (Art. 1 and 79 (3) GG)");
        }
        assertThat(faults(plant("src/main/resources/application.json", "{\"app\": {\"port\": 8443}}\n"))).isEmpty();
    }

    @Test
    void aProofReadInAnySpellingIsCounted() throws IOException {
        for (String source : List.of("class Shortcut {\n  Object a = rules.map(RuleMapping::parseDecided);\n}\n",
                "class Shortcut {\n  Object a = RuleMapping\n      .parseDecided(x);\n}\n",
                "import static x.RuleMapping.*;\nclass Shortcut {\n  Object a = parseDecided(x);\n}\n")) {
            assertThat(faults(plant("src/main/java/x/Shortcut.java", source))).as(source).hasSize(2)
                    .anySatisfy(fault -> assertThat(fault).startsWith("Shortcut: calls " + PROOF_READ + " 1 times; only"));
        }
        assertThat(faults(plant("src/main/java/x/Shortcut.java", "import static x.RuleMapping.parseDecided;\nclass Shortcut {\n  Object a = parseDecided(x);\n}\n")))
                .as("the import and the call").anySatisfy(fault -> assertThat(fault).startsWith("Shortcut: calls " + PROOF_READ + " 2 times; only"));
        String declares = "record RuleMapping() {\n  public static RuleMapping parseDecided(Object b) {\n    return read(b, false);\n  }\n%s}\n";
        assertThat(faults(plant("src/main/java/x/RuleMapping.java", declares.formatted("")))).as("its declaration is no use of it").noneMatch(fault -> fault.contains(PROOF_READ));
        assertThat(faults(plant("src/main/java/x/RuleMapping.java", declares.formatted("  static RuleMapping quick(Object b) {\n    return parseDecided(b);\n  }\n"))))
                .as("a way around by its own class").anySatisfy(fault -> assertThat(fault).startsWith("RuleMapping: calls " + PROOF_READ + " 1 times; only"));
        assertThat(faults(owner("src/main/java/x/CaseController.java", CASES.replace("  void b() { ", "  void b() { // "))))
                .as("a reader that is commented out reads nothing").hasSize(2);
        assertThat(faults(plant("src/main/java/x/Mapping.java", "class Mapping {\n  Object a = parseDecided(x);   // its own, of the same name\n}\n"))).isEmpty();
    }

    @Test
    void aClassThatDecidesReadsNoConfigurationInAnySpelling() throws IOException {
        for (String read : List.of("getenv", "Boolean.getBoolean", "@ConfigurationProperties", "Environment")) {
            String at = "class ProtectedFacts {\n  static final String AT = \"/rights/protected-facts.txt\";\n  Object a = " + read + "(\"X\");\n}\n";
            assertThat(faults(owner("src/main/java/x/ProtectedFacts.java", at))).containsExactly("ProtectedFacts: decides about human dignity and reads "
                    + read + "; nothing configures it");
        }
    }

    @Test
    void aDeclarationThatIsNoMapDeclaresNothingAndSaysSo() throws IOException {
        for (String text : List.of("- doors\n", "doors\n", "")) {
            assertThat(faults(owner(DECLARATION, text))).as(text).containsExactly(DECLARATION + " cannot be read, so it declares nothing: it is not a map of " + KEYS);
        }
    }

    @Test
    void aClassDeclaredUnconfigurableIsThereOnce() throws IOException {
        String more = DECLARED.replace("unconfigurable: [ProtectedFacts]", "unconfigurable: [ProtectedFacts, Court]");
        assertThat(faults(owner(DECLARATION, more))).containsExactly("Court: rule 1 names it, and the main sources hold it 0 times; once");
        assertThat(faults(owner(DECLARATION, more, "src/main/java/x/Court.java", "class Court {\n}\n"))).isEmpty();
        assertThat(faults(owner(DECLARATION, more, "src/main/java/x/Court.java", "class Court {\n  @Value(\"${x}\") String x;\n}\n")))
                .containsExactly("Court: decides about human dignity and reads @Value; nothing configures it");
    }

    @Test
    void aFileIsDeclaredWithTheFloorsFactsAndHoldsEveryLineDeclared() throws IOException {
        String facts = "src/main/resources/rights/protected-facts.txt";
        String undeclared = facts + ": the one list of the protected facts, and " + DECLARATION + " does not declare it with the floor's four facts";
        assertThat(faults(owner(DECLARATION, DECLARED.replace("'fact: disability', ", "")))).as("three of the four").containsExactly(undeclared);
        assertThat(faults(owner(DECLARATION, DECLARED.replaceAll("(?m)^files: .*\\n", "")))).as("not at all").containsExactly(undeclared);
        String more = DECLARED.replace("files: {", "files: {docs/rights.md: ['Art. 1 GG', 'Art. 3 GG'], ");
        assertThat(faults(owner(DECLARATION, more, "docs/rights.md", "Art. 1 GG\n"))).containsExactly("docs/rights.md: lacks Art. 3 GG");
        assertThat(faults(owner(DECLARATION, more, "docs/rights.md", "Art. 1 GG, Art. 3 GG\n"))).isEmpty();
    }
}
