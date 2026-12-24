// SPDX-License-Identifier: Apache-2.0
// Copyright (c) Iron-Flow contributors

package de.dappit.iron.open.guards;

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
import java.util.regex.Pattern;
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
 *       for a law, and no main Java source reads one from the environment, a system property or a Spring property.</li>
 *   <li><b>One list of the protected facts.</b> No main Java source spells two of them as a list: the list is one file,
 *       {@code rights/protected-facts.txt} of the repository that owns it.</li>
 *   <li><b>The floor holds wherever its classes are</b>, declared or not: the checks of Iron-Flow's guard, line by line
 *       ({@link #FLOOR_DOORS}, {@link #FLOOR_UNCONFIGURABLE}, {@link #FLOOR_FACTS}, {@link #FLOOR_PROOF_READERS}). A main source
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
    static final String WORDS = "(human.?dignity|protected.?facts|needs?.?a.?law)";
    /** The switch as Iron-Flow's guard reads it in a settings file: a key, then {@code :} or {@code =}. */
    static final Pattern A_SWITCH = Pattern.compile("(?i)" + WORDS + "[\\w.\\-]*\\s*[:=]");
    /** The switch as a pom would hold it: a property element. */
    static final Pattern A_SWITCH_ELEMENT = Pattern.compile("(?i)<\\s*" + WORDS + "[\\w.\\-]*\\s*>");
    /** The switch read in Java: from the environment, a system property or a Spring property. */
    static final Pattern A_SWITCH_READ = Pattern.compile("(?i)(getenv|getProperty|@Value|@ConditionalOnProperty)[^;\\n]*" + WORDS);
    static final Pattern SETTINGS = Pattern.compile(
            "(application.*|bootstrap.*|docker-compose.*|values.*)\\.(ya?ml|properties)|\\.env.*|AppSettings.*\\.java|pom\\.xml");
    static final List<String> MVN_CONFIG = List.of(".mvn/maven.config", ".mvn/jvm.config");
    static final List<String> CONFIGURATION = List.of("System.getenv", "System.getProperty", "@Value");
    static final String PROOF_READ = "RuleMapping.parseDecided(";
    static final Set<String> KEYS = Set.of("version", "doors", "files", "unconfigurable", "proofReaders");

    /** Iron-Flow's guard's doors, each a list of step lists that hold in order (its lines :29, :34-36, :69, :70). */
    static final Map<String, List<List<String>>> FLOOR_DOORS = Map.of(
            "GovernedDocumentStore", List.of(List.of("public String open(", "HumanDignity.requireRespected(", "hasher.sha256Hex(",
                    "save(id, domain, documentModel, engine)")),
            "PolicyLifecycleService", List.of(List.of("public PolicyProposal propose(", "requireDecidable(canonicalBody)", "ledger.propose(",
                    "private static void requireDecidable(", "RuleMapping.parse(")),
            "RuleMapping", List.of(List.of("public static RuleMapping parse(", "return read(body, true)", "if (mayStillDecide) {",
                    "requireDignity(", "throw new InvalidRuleMappingException(")),
            "ProtectedFacts", List.of(List.of("\"/rights/protected-facts.txt\"")),
            "HumanDignity", List.of(List.of("PROTECTED = ProtectedFacts.ALL;"), List.of("HELPS = ProtectedFacts.HELPS;")));
    /** The classes that decide about dignity and read no configuration (its lines :90-91). */
    static final List<String> FLOOR_UNCONFIGURABLE = List.of("ProtectedFacts", "HumanDignity", "RuleMapping");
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

    /** The files of the repository that could carry a setting: the ones Iron-Flow's guard reads, the poms and .mvn's config. */
    static List<Path> settings(Path root) throws IOException {
        return Repository.files(root, file -> SETTINGS.matcher(file.getFileName().toString()).matches()
                || MVN_CONFIG.contains(Repository.relative(root, file)));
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
            String text = Files.readString(file);
            if (A_SWITCH.matcher(text).find() || file.getFileName().toString().equals("pom.xml") && A_SWITCH_ELEMENT.matcher(text).find()) {
                out.add(Repository.relative(root, file) + ": names a switch for human dignity; it is not up for configuration"
                        + " (Art. 1 and 79 (3) GG)");
            }
        }
        Map<String, List<Path>> java = mainJava(root);
        Map<String, Integer> proofReads = new TreeMap<>();
        for (List<Path> files : java.values()) {
            for (Path file : files) {
                String text = Files.readString(file);
                String rel = Repository.relative(root, file);
                if (A_SWITCH_READ.matcher(text).find()) {
                    out.add(rel + ": reads a switch for human dignity from the configuration; nothing turns it off");
                }
                if (text.contains("\"sexual identity\"") && text.contains("\"disability\"")) {
                    out.add(rel + ": spells the protected facts as a list; the one list is the file rights/protected-facts.txt");
                }
                int calls = text.split(Pattern.quote(PROOF_READ), -1).length - 1;
                if (calls > 0) {
                    proofReads.merge(file.getFileName().toString().replace(".java", ""), calls, Integer::sum);
                }
            }
        }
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
                String missing = dropped(sequence, text);
                if (missing != null) {
                    out.add(door + ": the door lacks the step " + missing + " after the ones before it");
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
            for (String read : CONFIGURATION) {
                if (text != null && text.contains(read)) {
                    out.add(type + ": decides about human dignity and reads " + read + "; nothing configures it");
                }
            }
        }
        return out;
    }

    /**
     * The first of {@code steps} that {@code within} does not hold in order after the ones before it, or null when it holds
     * them all. {@code within} is a source text, or the steps a declaration lists for the same door.
     */
    static String dropped(List<String> steps, Object within) {
        int at = 0;
        List<String> declared = within instanceof List<?> ? strings(within) : null;
        for (String step : steps) {
            int found = declared == null ? String.valueOf(within).indexOf(step, at) : declared.subList(at, declared.size()).indexOf(step);
            if (found < 0) {
                return step;
            }
            at = declared == null ? found + step.length() : at + found + 1;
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
            + "    HumanDignity.requireRespected(body);\n    String id = hasher.sha256Hex(body);\n    return save(id, domain, documentModel, engine);\n  }\n}\n";
    private static final String DECLARED = "version: 1\n"
            + "doors:\n  GovernedDocumentStore: ['public String open(', 'HumanDignity.requireRespected(', 'hasher.sha256Hex(',"
            + " 'save(id, domain, documentModel, engine)']\n  ProtectedFacts: ['\"/rights/protected-facts.txt\"']\n"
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
                .isEqualTo("GovernedDocumentStore: the door lacks the step hasher.sha256Hex( after the ones before it");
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
}
