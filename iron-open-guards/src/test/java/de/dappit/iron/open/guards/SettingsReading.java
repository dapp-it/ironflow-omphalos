// SPDX-License-Identifier: Apache-2.0
// Copyright (c) Dapp-IT Solutions GmbH in der Gründung

package de.dappit.iron.open.guards;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * A switch for human dignity in a settings file whose name and value, or the two halves of whose name, do not stand together. The patterns
 * of {@link DignityReading} read a name with its value behind it; this reads the structure: the keys above a key, a name beside its value,
 * a name in a list whose values the machine passes on, a name behind {@code ENV} or {@code ARG}. The scan of omphalos's dignity-scan.yml
 * reads the same way, line for line, and one list of forms holds both ({@link DignityForms}). It reads lines and not YAML, because a Helm
 * values file or a template need not be YAML before it is filled in.
 */
final class SettingsReading {

    private static final Pattern WORD = Pattern.compile("(?i)" + DignityReading.WORDS);
    private static final Pattern A_NAME = Pattern.compile("[A-Za-z0-9_.\\-\\[\\]]+");
    private static final Pattern AN_ENV_NAME = Pattern.compile("[A-Z][A-Z0-9_]*");
    private static final Set<String> NAMES = Set.of("name", "key");
    private static final Set<String> VALUES = Set.of("value", "valuefrom");
    private static final Set<String> PASSES_ON = Set.of("environment", "env", "args", "command", "entrypoint");
    private static final Pattern A_KEY_LINE = Pattern.compile("(?:\"([^\"\\\\]*+(?:\\\\.[^\"\\\\]*+)*+)\"\\s*|'([^']*+(?:''[^']*+)*+)'\\s*"
            + "|([^\\s\"'{}\\[\\]#&*!|>%@`,-][^#]*?|-[^\\s#][^#]*?)):(?:\\s+(.*))?");
    private static final Pattern A_QUOTE = Pattern.compile("\"([^\"\\\\]*+(?:\\\\.[^\"\\\\]*+)*+)\"?|'([^']*+(?:''[^']*+)*+)'?|`([^`]*+)`?");
    private static final Pattern A_SENTENCE = Pattern.compile("(?:\\S+\\s+){4}"); // five words before a colon are no key
    private static final Pattern A_NOTE = Pattern.compile("(?<!\\s)\\s+#.*$");
    private static final Pattern A_MARK = Pattern.compile("^(?:[&!]\\S*\\s*)+");
    private static final Pattern AN_OPTION = Pattern.compile("(?i)(?<![\\w-])-D\\s*[\"']?[A-Za-z0-9_.\\-]*" + DignityReading.WORDS);
    private static final Pattern AN_XML_PAIR = Pattern.compile("<(name|key)>\\s*([A-Za-z0-9_.\\-]+)\\s*</\\1>\\s*<value>"
            + "|<value>[^<]*</value>\\s*<(name|key)>\\s*([A-Za-z0-9_.\\-]+)\\s*</\\3>");
    private static final Pattern AN_XML_NAME = Pattern.compile("<[^<>]*?\\b(?:name|key)\\s*=\\s*[\"']([A-Za-z0-9_.\\-]+)[\"'][^<>]*>");
    private static final Pattern AN_XML_VALUE = Pattern.compile("\\bvalue\\s*=");
    private static final Pattern AN_IMAGE = Pattern.compile("(?:.+\\.)?(?:Dockerfile|Containerfile)(?:\\..+)?");
    private static final Pattern AN_INSTRUCTION = Pattern.compile("(?i)\\s*(?:ONBUILD\\s+)?(ENV|ARG)\\s+(.*)");
    private static final Pattern A_SECTION = Pattern.compile("\\s*\\[+([^\\[\\]]+)\\]+\\s*(?:[#;].*)?");
    private static final Pattern A_SECTIONS_KEY = Pattern.compile("\\s*[\"']?([A-Za-z0-9_.\\-]+)[\"']?\\s*[:=].*");

    private SettingsReading() {
    }

    /** Whether a settings file of that name writes a switch in one of these forms. */
    static boolean namesASwitchApart(String name, String whole) {
        String text = (whole.startsWith("\uFEFF") ? whole.substring(1) : whole).replace("\r\n", "\n").replace('\r', '\n');
        if (AN_OPTION.matcher(text).find()) {
            return true;
        }
        if (AN_IMAGE.matcher(name).matches()) {
            return joined(text, "\\", "`").stream().anyMatch(SettingsReading::setsTheSwitch);
        }
        if (name.endsWith(".properties")) {
            return joined(text, "\\").stream().map(String::stripLeading).filter(line -> !line.startsWith("#") && !line.startsWith("!"))
                    .anyMatch(line -> isTheSwitch(line.split("[\\s:=]", 2)[0]));
        }
        if (name.startsWith(".env") || name.endsWith(".env")) {
            return text.lines().anyMatch(line -> isTheSwitch(line.replaceFirst("^\\s*export\\s+", "").strip()));
        }
        if (name.endsWith(".xml")) {
            return AN_XML_PAIR.matcher(text).results().anyMatch(one -> isTheSwitch(one.group(2) != null ? one.group(2) : one.group(4)))
                    || AN_XML_NAME.matcher(text).results().anyMatch(one -> isTheSwitch(one.group(1)) && AN_XML_VALUE.matcher(one.group()).find());
        }
        if (Stream.of(".toml", ".ini", ".cfg").anyMatch(name::endsWith)) {
            return inASection(text);
        }
        if (name.endsWith(".java")) {
            return false; // a class is no structure of keys; its fields are read elsewhere
        }
        boolean yaml = name.endsWith(".yml") || name.endsWith(".yaml");
        for (Structure structure : yaml ? List.of(new Structure(true), new Structure(false)) : List.of(new Structure(true))) {
            for (String line : text.split("\n", -1)) {
                if (yaml) {
                    structure.line(line);
                } else {
                    structure.brackets(line, List.of());
                }
            }
            if (structure.found) {
                return true;
            }
        }
        return false;
    }

    private static boolean isTheSwitch(String name) {
        return A_NAME.matcher(name).matches() && WORD.matcher(name).find();
    }

    private static boolean setsTheSwitch(String line) {
        Matcher said = AN_INSTRUCTION.matcher(line);
        if (!said.matches()) {
            return false;
        }
        List<String> words = Stream.of(said.group(2).split("\\s+")).filter(word -> !word.isEmpty()).toList();
        boolean each = said.group(1).equalsIgnoreCase("ARG") || !words.isEmpty() && words.get(0).contains("=");
        return words.stream().limit(each ? words.size() : 1).anyMatch(word -> isTheSwitch(word.split("=", 2)[0]));
    }

    private static boolean inASection(String text) {
        String section = "";
        for (String line : text.split("\n", -1)) {
            Matcher head = A_SECTION.matcher(line);
            section = head.matches() ? head.group(1).strip() : section;
            Matcher key = A_SECTIONS_KEY.matcher(line);
            if (key.matches() && WORD.matcher(section + "." + key.group(1)).find()) {
                return true;
            }
        }
        return false;
    }

    /** The lines of a text, those that end with one of {@code ends} joined with the next; a comment between them is left out. */
    private static List<String> joined(String text, String... ends) {
        List<String> out = new ArrayList<>();
        StringBuilder held = null;
        for (String line : text.split("\n", -1)) {
            boolean comment = line.stripLeading().startsWith("#");
            if (held != null && comment) {
                continue;
            }
            StringBuilder now = held == null ? new StringBuilder(line) : held.append(' ').append(line.stripLeading());
            held = null;
            String end = line.stripTrailing();
            if (!comment && Stream.of(ends).anyMatch(end::endsWith)) {
                now.setLength(now.length() - (line.length() - end.length()) - 1);
                held = now;
            } else {
                out.add(now.toString());
            }
        }
        if (held != null) {
            out.add(held.toString());
        }
        return out;
    }

    /** The text of a quoted value or key, whichever quotes it stands in. */
    private static String first(Matcher quoted, int groups) {
        for (int i = 1; i <= groups; i++) {
            if (quoted.group(i) != null) {
                return quoted.group(i);
            }
        }
        return "";
    }

    private static String plain(String text) {
        Matcher quoted = A_QUOTE.matcher(text);
        return quoted.lookingAt() ? first(quoted, 3) : A_NOTE.matcher(text).replaceFirst("");
    }

    /** What stands beside each other: a name, and whether there is a value. */
    private static final class Item {
        private String name = "";
        private boolean value;
    }

    private record Key(int indent, String name) {
    }

    private record Bracket(String under, Item item) {
    }

    /** YAML, by its indents and its brackets, and JSON or an object of code, by its brackets alone. */
    private static final class Structure {

        /** Whether brackets that a key at their level follows were never closed: YAML can be meant either way. */
        private final boolean givesUp;
        /** The keys above a line, and what stands beside each other at an indent. */
        private List<Key> block = new ArrayList<>();
        private final TreeMap<Integer, Item> items = new TreeMap<>();
        /** The open brackets, and the key before a value. */
        private final Deque<Bracket> flow = new ArrayDeque<>();
        private String pending;
        private boolean found;

        Structure(boolean givesUp) {
            this.givesUp = givesUp;
        }

        private List<String> above(int indent) {
            return block.stream().filter(key -> key.indent() < indent).map(Key::name).toList();
        }

        private void key(List<String> above, Item item, String key) {
            found |= !A_SENTENCE.matcher(key).lookingAt() && WORD.matcher(String.join(".", Stream.concat(above.stream(), Stream.of(key)).toList())).find();
            if (VALUES.contains(key.toLowerCase(Locale.ROOT))) {
                item.value = true;
            }
            judge(item);
        }

        private void value(Item item, String key, String text) {
            if (NAMES.contains(key.toLowerCase(Locale.ROOT))) {
                item.name = text;
            }
            judge(item);
        }

        private void judge(Item item) {
            found |= isTheSwitch(item.name) && (item.value || AN_ENV_NAME.matcher(item.name).matches());
        }

        private void member(List<String> above, String text) {
            found |= isTheSwitch(text) && (AN_ENV_NAME.matcher(text).matches()
                    || !above.isEmpty() && PASSES_ON.contains(above.get(above.size() - 1).toLowerCase(Locale.ROOT)));
        }

        /** One line inside brackets, or that opens them. */
        void brackets(String line, List<String> above) {
            int i = 0;
            while (i < line.length()) {
                char c = line.charAt(i);
                if (c == '#' && (i == 0 || Character.isWhitespace(line.charAt(i - 1)))) {
                    return;
                }
                if (c == '{' || c == '[') {
                    flow.addLast(new Bracket(pending, new Item()));
                    pending = null;
                } else if (c == '}' || c == ']') {
                    flow.pollLast();
                    pending = null;
                } else if (c == ',') {
                    pending = null;
                } else if (!Character.isWhitespace(c) && c != ':') {
                    i = word(line, i, above);
                    continue;
                }
                i++;
            }
        }

        /** The key, the value or the member that begins at {@code from}; the index after it. */
        private int word(String line, int from, List<String> above) {
            Matcher quoted = A_QUOTE.matcher(line).region(from, line.length());
            boolean inQuotes = quoted.lookingAt();
            int end = inQuotes ? quoted.end() : from;
            while (!inQuotes && end < line.length() && "{}[],".indexOf(line.charAt(end)) < 0
                    && !(line.charAt(end) == ':' && !(end + 1 < line.length() && Character.isLetterOrDigit(line.charAt(end + 1))))) {
                end++;
            }
            String text = (inQuotes ? first(quoted, 3) : line.substring(from, end)).strip();
            while (end < line.length() && Character.isWhitespace(line.charAt(end))) {
                end++;
            }
            List<String> keys = new ArrayList<>(above);
            flow.stream().map(Bracket::under).filter(key -> key != null && !key.isEmpty()).forEach(keys::add);
            Item item = flow.isEmpty() ? new Item() : flow.peekLast().item();
            if (end < line.length() && line.charAt(end) == ':') {
                pending = text;
                key(keys, item, text);
            } else if (pending != null) {
                value(item, pending, text);
            } else {
                member(keys, text);
            }
            return end;
        }

        /** One line of YAML. */
        void line(String line) {
            String bare = line.strip();
            if (bare.isEmpty() || bare.startsWith("#")) {
                return;
            }
            int indent = line.length() - line.stripLeading().length();
            Matcher said = A_KEY_LINE.matcher(A_NOTE.matcher(bare).replaceFirst(""));
            if (!flow.isEmpty()) {
                if (!(givesUp && said.matches() && !block.isEmpty() && indent <= block.get(block.size() - 1).indent())) {
                    brackets(line, block.stream().map(Key::name).toList());
                    return;
                }
                flow.clear();
                pending = null;
            }
            int dash = indent;
            while (bare.equals("-") || bare.startsWith("- ")) {
                dash = indent;
                String rest = bare.substring(1).stripLeading();
                indent += bare.length() - rest.length();
                bare = rest;
                items.tailMap(indent, true).clear();
            }
            said = A_KEY_LINE.matcher(A_NOTE.matcher(bare).replaceFirst(""));
            if (!said.matches()) {
                if (bare.startsWith("{") || bare.startsWith("[")) {
                    brackets(bare, above(dash + 1));
                } else {
                    member(above(dash + 1), plain(bare));
                }
                return;
            }
            String key = first(said, 3).strip();
            int at = indent;
            block = new ArrayList<>(block.stream().filter(one -> one.indent() < at).toList());
            items.tailMap(indent, false).clear();
            Item item = items.computeIfAbsent(indent, one -> new Item());
            key(above(indent), item, key);
            block.add(new Key(indent, key));
            String rest = said.group(4) == null ? "" : A_MARK.matcher(said.group(4)).replaceFirst("");
            if (rest.startsWith("{") || rest.startsWith("[")) {
                brackets(rest, block.stream().map(Key::name).toList());
            } else if (!rest.isEmpty()) {
                value(item, key, plain(rest));
            }
        }
    }
}
