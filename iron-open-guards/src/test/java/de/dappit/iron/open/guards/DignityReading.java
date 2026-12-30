// SPDX-License-Identifier: Apache-2.0
// Copyright (c) Dapp-IT Solutions GmbH in der Gründung

package de.dappit.iron.open.guards;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * What the guards of human dignity read in a source, a declaration and a settings file (rule 1 of Iron-Flow). Two guards judge with
 * it: {@code HumanDignityGuardTest} in every open repository and {@code HumanDignityStandsFirstInvariantTest} over Iron-Flow itself.
 * Iron-Flow holds the two copies of this file equal but for the package and the licence line, so a hole closed in one is closed in both.
 *
 * <p>It reads CODE ({@link JavaSource}): a question in a comment or in a string asks nobody. A question under a condition asks only
 * sometimes, so it counts when it is a statement of its own in its door's method, nothing returned before it, and no block around it
 * decides whether it runs, except the few conditions named here ({@link #FLOOR_CONDITIONS}).
 */
final class DignityReading {

    static final String WORDS = "(human.?dignity|protected.?facts|needs?.?a.?law)";
    /** The switch in a settings file: a key, then {@code :} or {@code =}. */
    static final Pattern A_SWITCH = Pattern.compile("(?i)(human.?dignity|protected.?facts|needs?.?a.?law)[\\w.\\-]*\\s*[:=]");
    /** The same where {@link #A_SWITCH} passes by: the key in quotes, one key over two levels, a placeholder, a pom's element. */
    private static final List<Pattern> MORE_SWITCHES = List.of(
            Pattern.compile("(?i)[\"'`][\\w.\\-\\[\\]]*" + WORDS + "[\\w.\\-\\[\\]]*[\"'`]\\s*[:=]"),
            Pattern.compile("(?i)\\b(human[\"'`]?\\s*:[\\s{]*[\"'`]?dignity|protected[\"'`]?\\s*:[\\s{]*[\"'`]?facts)[\\w.\\-]*[\"'`]?\\s*:"),
            Pattern.compile("(?i)\\$\\{[^}\\n]*" + WORDS));
    private static final Pattern A_SWITCH_ELEMENT = Pattern.compile("(?i)<\\s*[\\w.\\-]*" + WORDS + "[\\w.\\-]*\\s*>");
    /** The files that carry settings, by name; and Maven's own two by path. */
    static final Pattern SETTINGS = Pattern.compile("(application.*|bootstrap.*|docker-compose.*|values.*)\\.(ya?ml|properties)|\\.env.*|AppSettings.*\\.java");
    private static final Pattern MORE_SETTINGS = Pattern.compile("(application|bootstrap|values).*\\.json|pom\\.xml|(.*[.-])?compose([.-].*)?\\.ya?ml"
            + "|.+\\.env|(.+\\.)?(Dockerfile|Containerfile)(\\..+)?");
    static final List<String> MVN_CONFIG = List.of(".mvn/maven.config", ".mvn/jvm.config");

    /** The doors of rule 1, each a list of step lists that hold in order. */
    static final Map<String, List<List<String>>> FLOOR_DOORS = Map.of(
            "GovernedDocumentStore", List.of(List.of("public String open(", "HumanDignity.requireRespected(", "hasher.sha256Hex(",
                    "repository.save(recordOf(id, domain, documentModel, engine))")),
            "PolicyLifecycleService", List.of(List.of("public PolicyProposal propose(", "requireDecidable(canonicalBody)", "ledger.propose(",
                    "private static void requireDecidable(", "RuleMapping.parse(")),
            "RuleMapping", List.of(List.of("public static RuleMapping parse(", "return read(body, true)", "private static RuleMapping read(",
                    "if (mayStillDecide) {", "requireDignity(", "throw new InvalidRuleMappingException(")),
            "ProtectedFacts", List.of(List.of("\"/rights/protected-facts.txt\"")),
            "HumanDignity", List.of(List.of("PROTECTED = ProtectedFacts.ALL;"), List.of("HELPS = ProtectedFacts.HELPS;")));
    /** The steps of a door that ask, or that refuse on the answer: the ones that must stand under no condition. */
    static final Map<String, Set<String>> FLOOR_QUESTIONS = Map.of(
            "GovernedDocumentStore", Set.of("HumanDignity.requireRespected("),
            "PolicyLifecycleService", Set.of("requireDecidable(canonicalBody)", "RuleMapping.parse("),
            "RuleMapping", Set.of("return read(body, true)", "requireDignity(", "throw new InvalidRuleMappingException("));
    /** The conditions a question may stand under, word for word: which document is a rule, and whether there is something to refuse. */
    static final Map<String, Set<String>> FLOOR_CONDITIONS = Map.of(
            "GovernedDocumentStore", Set.of("if (GovernedDomains.RULE.equals(domain))"),
            "PolicyLifecycleService", Set.of("if (RuleMapping.KIND.equals(read.path(\"kind\").asText()))"),
            "RuleMapping", Set.of("if (mayStillDecide)", "if (!problems.isEmpty())"));
    /** The classes that decide about dignity and read no configuration. */
    static final List<String> FLOOR_UNCONFIGURABLE = List.of("ProtectedFacts", "HumanDignity", "RuleMapping");

    private static final Pattern DECLARES = Pattern.compile("(public|protected|private|static|final|abstract|synchronized)\\s.*\\(");
    private static final Pattern DECIDES = Pattern.compile("\\b(if|else|for|while|do|case|default|switch|catch|assert)\\b|->|[?:]|&&|\\|\\|");
    private static final Pattern A_TYPE = Pattern.compile("\\b(class|record|interface|enum)\\s+\\w+");

    private DignityReading() {
    }

    // ---- settings ----------------------------------------------------------------------------------------------------

    /** Whether a file of that name, at that path from the root, carries settings. */
    static boolean isSettings(String name, String relative) {
        return SETTINGS.matcher(name).matches() || MORE_SETTINGS.matcher(name).matches() || MVN_CONFIG.contains(relative);
    }

    /** Whether the settings file names a switch for human dignity. An {@code AppSettings} class names one with a field, too. */
    static boolean namesASwitch(String name, String text) {
        return A_SWITCH.matcher(text).find() || MORE_SWITCHES.stream().anyMatch(one -> one.matcher(text).find())
                || name.endsWith(".xml") && A_SWITCH_ELEMENT.matcher(text).find()
                || SettingsReading.namesASwitchApart(name, text)
                || name.endsWith(".java") && holdsASwitch(new Source(text));
    }

    // ---- doors -------------------------------------------------------------------------------------------------------

    /**
     * Why the source does not take {@code steps} in order, or null when it does. A question ({@link #FLOOR_QUESTIONS}, and every call
     * among the steps a declaration adds) must also run every time its door is taken. It may stand under the floor's conditions and
     * under one that is itself among {@code steps} ({@code if (...) {}), where a reader sees it. The floor's steps are always
     * asked for by themselves too, so a declaration gives them no condition.
     */
    static String missing(String door, List<String> steps, String java) {
        Source source = new Source(java);
        Set<String> floor = new TreeSet<>();
        FLOOR_DOORS.getOrDefault(door, List.of()).forEach(floor::addAll);
        Set<String> conditions = new TreeSet<>();
        FLOOR_CONDITIONS.getOrDefault(door, Set.of()).forEach(one -> conditions.add(squeezed(one)));
        steps.stream().filter(step -> step.endsWith("{")).forEach(step -> conditions.add(squeezed(step.substring(0, step.length() - 1))));
        int at = 0;
        Block method = null;
        for (String step : steps) {
            int found = source.find(step, at);
            if (found < 0) {
                return "the door lacks the step " + step + " after the ones before it";
            }
            if (DECLARES.matcher(step).matches()) {
                method = source.bodyAfter(found + step.length() - 1);
            } else if (floor.contains(step) ? FLOOR_QUESTIONS.getOrDefault(door, Set.of()).contains(step) : step.contains("(") && !step.endsWith("{")) {
                String first = null;
                while (found >= 0) {
                    String why = source.sometimes(found, method, conditions, !floor.contains(step));
                    if (why == null) {
                        break;
                    }
                    first = first == null ? why : first;
                    found = source.find(step, found + 1);
                }
                if (found < 0) {
                    return "the step " + step + " does not run every time: " + first;
                }
            }
            at = found + step.length();
        }
        return null;
    }

    // ---- configuration -----------------------------------------------------------------------------------------------

    private static final List<String> CONFIGURATION = List.of("System.getenv", "System.getProperty", "@Value");
    private static final Pattern MORE_CONFIGURATION = Pattern.compile("(?<![\\w$])(getenv|getProperty|getRequiredProperty|getProperties"
            + "|Boolean\\s*\\.\\s*getBoolean|Integer\\s*\\.\\s*getInteger|Long\\s*\\.\\s*getLong|Environment"
            + "|@(?:[\\w.]+\\.)?(?:Value|ConfigurationProperties|Conditional\\w*|Profile))\\b");

    /** What a class that decides about dignity reads from outside, by name; empty when nothing configures it. */
    static List<String> configuration(String java) {
        List<String> out = new ArrayList<>(CONFIGURATION.stream().filter(java::contains).toList());
        if (out.isEmpty()) {
            Matcher more = MORE_CONFIGURATION.matcher(new Source(java).code);
            while (more.find()) {
                String read = more.group().replaceAll("\\s", "");
                if (!out.contains(read)) {
                    out.add(read);
                }
            }
        }
        return out;
    }

    // ---- switches read in Java ---------------------------------------------------------------------------------------

    /** The read as one line shows it, over the text as it stands: comments included, so nothing this ever refused is let through. */
    private static final Pattern ON_ONE_LINE = Pattern.compile("(?i)(getenv|getProperty|@Value|@ConditionalOnProperty)[^;\\n]*" + WORDS);
    private static final Pattern A_WORD = Pattern.compile("(?i)" + WORDS);
    private static final Pattern A_READ = Pattern.compile("(?<![\\w$@])(?:getenv|getProperty|getRequiredProperty|containsProperty|acceptsProfiles"
            + "|Boolean\\s*\\.\\s*getBoolean|Integer\\s*\\.\\s*getInteger|Long\\s*\\.\\s*getLong"
            + "|@(?:[\\w.]+\\.)?(?:Value|ConfigurationProperties|Conditional\\w*|Profile))\\s*\\(");
    private static final Pattern A_BIND = Pattern.compile("(?<![\\w$@])(?:bind|bindOrCreate)\\s*\\(");
    private static final Pattern A_READ_BY_NAME = Pattern.compile("::\\s*(getenv|getProperty|getRequiredProperty)\\b");
    private static final Pattern THE_ENVIRONMENT = Pattern.compile("\\b(\\w+)\\s*=\\s*[\\w.\\s]*\\b(?:getenv|getProperties)\\s*\\(\\s*\\)");
    private static final Pattern A_PLACEHOLDER = Pattern.compile("(?i)[$#]\\{[^}\"]*" + WORDS);
    private static final Pattern A_CONSTANT = Pattern.compile("\\b(\\w+)\\s*=(?!=)|\\b([A-Z][A-Z0-9_]*)\\s*\\(");
    private static final Pattern A_NAME = Pattern.compile("(?<![\\w$])([A-Za-z_]\\w*)");
    private static final Pattern A_FIELD = Pattern.compile("(?<![\\w$.@])([A-Za-z][\\w.]*)\\s*(?:<[^;(){}=]*>)?\\s*(?:\\[\\s*])*\\s+(\\w+)\\s*(?=([,;=)(]))");
    private static final Set<String> NO_TYPE = Set.of("return", "throw", "new", "case", "else", "import", "package", "instanceof");

    /** The sources, by path, that read a switch for human dignity from the configuration, whatever way they read it. */
    static List<String> switchReaders(Map<String, String> javaByPath) {
        Map<String, Source> sources = new TreeMap<>();
        Map<String, List<String>> byType = new TreeMap<>();
        javaByPath.forEach((path, text) -> {
            sources.put(path, new Source(text));
            byType.computeIfAbsent(path.substring(path.lastIndexOf('/') + 1).replace(".java", ""), type -> new ArrayList<>()).add(path);
        });
        Map<String, Set<String>> named = keysByName(sources, byType);
        Set<String> out = new TreeSet<>();
        for (Map.Entry<String, Source> one : sources.entrySet()) {
            Source source = one.getValue();
            if (ON_ONE_LINE.matcher(javaByPath.get(one.getKey())).find() || A_PLACEHOLDER.matcher(source.literals).find()
                    || source.reads().stream().anyMatch(read -> A_WORD.matcher(source.joined(read)).find()
                            || namesAKey(source.code.substring(read[0], read[1]), one.getKey(), sources, byType, named))) {
                out.add(one.getKey());
            }
        }
        // A type the configuration is bound to, and the types of its fields: a field is a key there.
        Deque<String> bound = new ArrayDeque<>();
        sources.forEach((path, source) -> {
            if (source.code.contains("@ConfigurationProperties") || source.code.contains("properties.ConfigurationProperties")) {
                bound.add(path);
            }
        });
        Set<String> seen = new TreeSet<>(bound);
        while (!bound.isEmpty()) {
            String path = bound.remove();
            if (holdsASwitch(sources.get(path))) {
                out.add(path);
            }
            Matcher field = A_FIELD.matcher(sources.get(path).onOneLine());
            while (field.find()) {
                Matcher type = Pattern.compile("\\w+").matcher(field.group());
                while (type.find()) {
                    byType.getOrDefault(type.group(), List.of()).stream().filter(seen::add).forEach(bound::add);
                }
            }
        }
        return new ArrayList<>(out);
    }

    /** Whether the class holds a field, a component, a parameter or an accessor of that name: in a class of settings that is a key. */
    private static boolean holdsASwitch(Source source) {
        Matcher field = A_FIELD.matcher(source.onOneLine());
        while (field.find()) {
            String name = field.group(2);
            boolean accessor = name.matches("(get|set|is)[A-Z].*");
            if (!NO_TYPE.contains(field.group(1)) && Character.isLowerCase(name.charAt(0)) && A_WORD.matcher(name).find()
                    && (accessor || !"(".equals(field.group(3)))) {
                return true;
            }
        }
        return false;
    }

    /** The names, by path, that stand for a text naming a switch: a constant, a variable, an enum's constant, or one made of another. */
    private static Map<String, Set<String>> keysByName(Map<String, Source> sources, Map<String, List<String>> byType) {
        Map<String, Set<String>> named = new TreeMap<>();
        sources.keySet().forEach(path -> named.put(path, new TreeSet<>()));
        for (boolean more = true; more; ) {
            more = false;
            for (Map.Entry<String, Source> one : sources.entrySet()) {
                Source source = one.getValue();
                for (Map.Entry<String, List<int[]>> value : source.values().entrySet()) {
                    if (!named.get(one.getKey()).contains(value.getKey()) && value.getValue().stream().anyMatch(range ->
                            A_WORD.matcher(source.textsIn(range)).find()
                                    || namesAKey(source.code.substring(range[0], range[1]), one.getKey(), sources, byType, named))) {
                        more |= named.get(one.getKey()).add(value.getKey());
                    }
                }
            }
        }
        return named;
    }

    /** Whether the code names one of those keys: its own file's, the named type's, or, when neither holds the name, anybody's. */
    private static boolean namesAKey(String code, String path, Map<String, Source> sources, Map<String, List<String>> byType, Map<String, Set<String>> named) {
        Matcher name = A_NAME.matcher(code);
        for (String of = null; name.find(); of = name.end() < code.length() && code.charAt(name.end()) == '.' ? name.group(1) : null) {
            String key = name.group(1);
            List<String> where = of == null || !byType.containsKey(of) ? List.of(path) : byType.get(of);
            boolean known = where.stream().anyMatch(one -> sources.get(one).values().containsKey(key));
            if (known ? where.stream().anyMatch(one -> named.get(one).contains(key))
                    : key.matches("[A-Z][A-Z0-9_]*") && named.values().stream().anyMatch(keys -> keys.contains(key))) {
                return true;
            }
        }
        return false;
    }

    // ---- the proof ---------------------------------------------------------------------------------------------------

    private static final Pattern A_PROOF_READ = Pattern.compile("\\bparseDecided\\b");
    private static final Pattern ITS_DECLARATION = Pattern.compile("\\bRuleMapping\\s+parseDecided\\s*\\(");

    /**
     * How often the source uses {@code RuleMapping.parseDecided}, the one read that does not ask again: a call, a method reference or a
     * static import, in any spelling. Its declaration is no use of it.
     */
    static int proofReads(String java) {
        String code = new Source(java).code;
        return code.contains("RuleMapping") ? (int) (A_PROOF_READ.matcher(code).results().count() - ITS_DECLARATION.matcher(code).results().count()) : 0;
    }

    // ---- a source, read as code --------------------------------------------------------------------------------------

    /** A block of the source: where it opens and closes, the block around it, and the words before its brace. */
    private record Block(int open, int close, Block around, String header) {

        boolean is(Pattern what) {
            return what.matcher(header).find();
        }

        boolean lambda() {
            return header.endsWith("->");
        }

        boolean type() {
            return is(A_TYPE);
        }

        boolean anonymous() {
            return header.matches("(?s).*\\bnew\\b[^()]*\\(\\)");
        }

        boolean method() {
            return !type() && !anonymous() && !lambda() && !header.isEmpty()
                    && (header.equals("static") || header.matches("(?s).*\\)(\\s*throws\\b.*)?") || around != null && around.type())
                    && !header.matches("(?s)(if|else|for|while|switch|do|try|catch|finally|synchronized)\\b.*") && !header.contains("=");
        }

        /** A method of a class that stands in no method: what a caller of the class reaches. */
        boolean member() {
            boolean member = method();
            for (Block up = around; member && up != null; up = up.around) {
                member = up.type();
            }
            return member;
        }
    }

    /** The two views of one source, comments blanked in both, texts blanked in {@code code}; an offset means the same in both. */
    private static final class Source {

        private final String literals;
        private final String code;
        private List<Block> blocks;
        private Map<String, List<int[]>> values;

        Source(String java) {
            String text = unescaped(java);
            literals = JavaSource.codeKeepingLiterals(text);
            code = JavaSource.code(text);
        }

        /** Java reads {@code \u002F} as a slash before it reads anything else, so a comment may begin with one. */
        private static String unescaped(String java) {
            Matcher escape = Pattern.compile("(?<!\\\\)((?:\\\\\\\\)*)\\\\u+([0-9a-fA-F]{4})").matcher(java);
            return escape.replaceAll(one -> Matcher.quoteReplacement(one.group(1) + (char) Integer.parseInt(one.group(2), 16)));
        }

        /** Where the step begins in the code, from {@code at}, or -1: never in a comment or a text, never the end of a longer name. */
        int find(String step, int at) {
            String view = step.indexOf('"') < 0 ? code : literals;
            boolean word = Character.isJavaIdentifierPart(step.charAt(0));
            for (int found = view.indexOf(step, at); found >= 0; found = view.indexOf(step, found + 1)) {
                if (code.charAt(found) == view.charAt(found) && !(word && found > 0 && Character.isJavaIdentifierPart(code.charAt(found - 1)))) {
                    return found;
                }
            }
            return -1;
        }

        /** The code with every run of white space, a blanked comment among them, as one space. */
        String onOneLine() {
            return code.replaceAll("\\s+", " ");
        }

        /** The body of the method whose parameters open at {@code paren}, or null when it has none. */
        Block bodyAfter(int paren) {
            int end = closing(paren);
            int brace = code.indexOf('{', end);
            int semicolon = code.indexOf(';', end);
            return brace < 0 || semicolon >= 0 && semicolon < brace ? null : blocks().stream().filter(one -> one.open == brace).findFirst().orElse(null);
        }

        /**
         * Why what stands at {@code at} does not run every time its door is taken, or null when it does. {@code method} is the door's
         * body when the steps name it; {@code declared} is a step the floor does not know, which may stand outside every method.
         */
        String sometimes(int at, Block method, Set<String> conditions, boolean declared) {
            Matcher decides = DECIDES.matcher(before(at));
            if (decides.find()) {
                return "it stands behind '" + decides.group() + "'";
            }
            Block block = around(at);
            for (; block != null && !block.method(); block = block.around) {
                if (block.type()) {
                    return declared ? null : "it stands in no method";
                }
                if (block.header.startsWith("try")) {
                    String swallows = swallows(block);
                    if (swallows != null) {
                        return swallows;
                    }
                } else if (!block.header.isEmpty() && !block.header.startsWith("synchronized") && !conditions.contains(squeezed(headerOf(block.open)))) {
                    return "it stands under '" + headerOf(block.open).replaceAll("\\s+", " ") + "'";
                }
            }
            if (block == null || !block.member() || method != null && method.open != block.open) {
                return "it stands in another method than the door's";
            }
            Matcher leaves = Pattern.compile("\\breturn\\b").matcher(code).region(block.open, at);
            while (leaves.find()) {
                Block of = around(leaves.start());
                while (of != null && !of.method() && !of.lambda()) {
                    of = of.around;
                }
                if (of != null && of.open == block.open) {
                    return "the method may return before it";
                }
            }
            return null;
        }

        /** Why a refusal in this try block may never reach the caller, or null: every catch throws, and no finally returns. */
        private String swallows(Block block) {
            for (Block next = after(block); next != null && next.header.matches("(?s)(catch|finally)\\b.*"); next = after(next)) {
                boolean returns = code.substring(next.open, next.close).matches("(?s).*\\b(return|break|continue|yield)\\b.*");
                boolean rethrows = false;
                Matcher thrown = Pattern.compile("\\bthrow\\b").matcher(code).region(next.open, next.close);
                while (thrown.find()) {
                    rethrows |= around(thrown.start()) == next && !DECIDES.matcher(before(thrown.start())).find();
                }
                if (returns || next.header.startsWith("catch") && !rethrows) {
                    return "its refusal is caught by '" + headerOf(next.open).replaceAll("\\s+", " ") + "', which does not throw it on";
                }
            }
            return null;
        }

        private Block after(Block block) {
            return blocks().stream().filter(one -> one.open > block.close).min(java.util.Comparator.comparingInt(Block::open))
                    .filter(one -> one.around == block.around).orElse(null);
        }

        /** The innermost block around an offset, or null. */
        private Block around(int at) {
            Block in = null;
            for (Block one : blocks()) {
                if (one.open < at && at < one.close && (in == null || one.open > in.open)) {
                    in = one;
                }
            }
            return in;
        }

        private List<Block> blocks() {
            if (blocks == null) {
                blocks = new ArrayList<>();
                Deque<Integer> open = new ArrayDeque<>();
                Map<Integer, Integer> ends = new TreeMap<>();
                for (int i = 0; i < code.length(); i++) {
                    if (code.charAt(i) == '{') {
                        open.push(i);
                        ends.put(i, code.length());
                    } else if (code.charAt(i) == '}' && !open.isEmpty()) {
                        ends.put(open.pop(), i);
                    }
                }
                ends.forEach((from, to) -> blocks.add(new Block(from, to, around(from), withoutArguments(before(from)).strip())));
            }
            return blocks;
        }

        /** The words before a block's brace as they are written, their texts included. */
        private String headerOf(int open) {
            return literals.substring(open - before(open).length(), open).strip();
        }

        /** The code between the statement's begin and {@code at}: back to the last {@code ;}, brace or arrowless edge, over whole parentheses. */
        private String before(int at) {
            int depth = 0;
            int i = at - 1;
            for (; i >= 0; i--) {
                char c = code.charAt(i);
                if (c == ')') {
                    depth++;
                } else if (c == '(') {
                    depth = Math.max(0, depth - 1);
                } else if (depth == 0 && (c == ';' || c == '{' || c == '}')) {
                    break;
                }
            }
            return code.substring(i + 1, at);
        }

        /** The words themselves: what stands in their parentheses left out, and, inside an open one, only what follows it. */
        private static String withoutArguments(String words) {
            StringBuilder out = new StringBuilder();
            int depth = 0;
            for (int i = words.length() - 1; i >= 0 && !(words.charAt(i) == '(' && depth == 0); i--) {
                char c = words.charAt(i);
                depth -= c == '(' ? 1 : 0;
                if (depth == 0) {
                    out.append(c);
                }
                depth += c == ')' ? 1 : 0;
            }
            return out.reverse().toString();
        }

        /** The offset behind the parenthesis that closes the one at {@code open}. */
        private int closing(int open) {
            int depth = 0;
            for (int i = open; i < code.length(); i++) {
                depth += code.charAt(i) == '(' ? 1 : code.charAt(i) == ')' ? -1 : 0;
                if (depth == 0) {
                    return i + 1;
                }
            }
            return code.length();
        }

        /** Every read of the configuration, from its name to the end of its arguments, of what is chained to it and, for a value, its field. */
        List<int[]> reads() {
            List<int[]> out = new ArrayList<>();
            List<Pattern> readers = new ArrayList<>(List.of(A_READ));
            if (code.contains("Binder")) {
                readers.add(A_BIND);
            }
            THE_ENVIRONMENT.matcher(code).results().forEach(one -> readers.add(Pattern.compile("\\b" + one.group(1)
                    + "\\s*\\.\\s*(?:get|getOrDefault|getProperty|containsKey)\\s*\\(")));
            for (Pattern reader : readers) {
                Matcher read = reader.matcher(code);
                while (read.find()) {
                    int end = closing(read.end() - 1);
                    Matcher chained = Pattern.compile("\\s*\\.\\s*\\w+\\s*\\(").matcher(code);
                    while (!read.group().startsWith("@") && chained.region(end, code.length()).lookingAt()) {
                        end = closing(chained.end() - 1);
                    }
                    if (read.group().matches("@(?:[\\w.]+\\.)?Value\\s*\\(")) {
                        while (end < code.length() && ",;={(})".indexOf(code.charAt(end)) < 0) {
                            end++;
                        }
                    }
                    out.add(new int[] {read.start(), end});
                }
            }
            Matcher byName = A_READ_BY_NAME.matcher(code);
            while (byName.find()) {
                int end = code.indexOf(';', byName.end());
                out.add(new int[] {byName.start() - before(byName.start()).length(), end < 0 ? code.length() : end});
            }
            return out;
        }

        /** A range as Java reads it: texts joined by {@code +} are one text, and a class named in it is no key. */
        String joined(int[] range) {
            return literals.substring(range[0], range[1]).replaceAll("\"\\s*\\+\\s*\"", "").replaceAll("[\\w.]+\\s*\\.\\s*class\\b", "");
        }

        /** The texts of a range, joined; the code between them left out. */
        String textsIn(int[] range) {
            StringBuilder out = new StringBuilder();
            boolean in = false;
            for (int i = range[0]; i < range[1]; i++) {
                if (code.charAt(i) == '"') {
                    in = !in;
                    out.append(!in && !code.substring(i + 1, range[1]).matches("(?s)\\s*\\+\\s*\".*") ? "\n" : "");
                } else if (in) {
                    out.append(literals.charAt(i));
                }
            }
            return out.toString();
        }

        /** What each name of the source is given: the right side of an assignment, or the arguments of an enum's constant. */
        Map<String, List<int[]>> values() {
            if (values == null) {
                values = new TreeMap<>();
                Matcher constant = A_CONSTANT.matcher(code);
                while (constant.find()) {
                    int from = constant.end();
                    int end = from;
                    if (constant.group(1) == null) {
                        end = closing(from - 1);
                    } else {
                        for (int depth = 0; end < code.length(); end++) {
                            char c = code.charAt(end);
                            if (depth == 0 && (c == ';' || c == ',' || c == ')' || c == '}')) {
                                break;
                            }
                            depth += c == '(' || c == '{' || c == '[' ? 1 : c == ')' || c == '}' || c == ']' ? -1 : 0;
                        }
                    }
                    values.computeIfAbsent(constant.group(1) == null ? constant.group(2) : constant.group(1), name -> new ArrayList<>())
                            .add(new int[] {from, Math.min(end, code.length())});
                }
            }
            return values;
        }
    }

    private static String squeezed(String condition) {
        return condition.replaceAll("\\s", "");
    }
}
