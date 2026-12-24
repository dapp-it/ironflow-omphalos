// SPDX-License-Identifier: Apache-2.0
// Copyright (c) Dapp-IT Solutions GmbH in der Gründung

package de.dappit.iron.open.guards;

/**
 * A Java source as code: what a guard reads when it asks what a source does. A scanner and no regular expression, because a
 * {@code //} inside a string and a quote inside a comment are where that goes wrong. Iron-Flow's guards read with the same scanner,
 * and Iron-Flow holds the two equal.
 */
final class JavaSource {

    private JavaSource() {
    }

    /** Comments and the contents of texts and characters blanked; every offset and every line stays where it was. */
    static String code(String src) {
        return scan(src, false);
    }

    /** Comments blanked, texts kept: for a question whose answer is a text, such as the name of a property. */
    static String codeKeepingLiterals(String src) {
        return scan(src, true);
    }

    private static String scan(String src, boolean keepLiterals) {
        StringBuilder out = new StringBuilder(src.length());
        int state = 0; // 0 code · 1 string · 2 char · 3 line comment · 4 block comment · 5 text block
        for (int i = 0; i < src.length(); i++) {
            char c = src.charAt(i);
            char next = i + 1 < src.length() ? src.charAt(i + 1) : '\0';
            switch (state) {
                case 0 -> {
                    if (c == '/' && next == '/') {
                        state = 3;
                        out.append("  ");
                        i++;
                    } else if (c == '/' && next == '*') {
                        state = 4;
                        out.append("  ");
                        i++;
                    } else if (src.startsWith("\"\"\"", i)) {
                        state = 5;   // a single quote inside it is text and ends nothing
                        out.append("\"\"\"");
                        i += 2;
                    } else {
                        if (c == '"') {
                            state = 1;
                        } else if (c == '\'') {
                            state = 2;
                        }
                        out.append(c);
                    }
                }
                case 1, 2, 5 -> {
                    // escapes are consumed whole so a \" or \' cannot close the literal early
                    if (c == '\\' && next != '\0') {
                        out.append(keepLiterals ? new String(new char[] {c, next}) : next == '\n' ? " \n" : "  ");
                        i++;
                    } else if (state == 5 && src.startsWith("\"\"\"", i)) {
                        state = 0;
                        out.append("\"\"\"");
                        i += 2;
                    } else if ((state == 1 && c == '"') || (state == 2 && c == '\'')) {
                        state = 0;
                        out.append(c);
                    } else {
                        out.append(c == '\n' ? '\n' : keepLiterals ? c : ' ');
                    }
                }
                case 3 -> {
                    if (c == '\n') {
                        state = 0;
                        out.append('\n');
                    } else {
                        out.append(' ');
                    }
                }
                default -> {
                    if (c == '*' && next == '/') {
                        state = 0;
                        out.append("  ");
                        i++;
                    } else {
                        out.append(c == '\n' ? '\n' : ' ');
                    }
                }
            }
        }
        return out.toString();
    }
}
