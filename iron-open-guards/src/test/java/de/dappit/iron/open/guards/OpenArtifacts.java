// SPDX-License-Identifier: Apache-2.0
// Copyright (c) Dapp-IT Solutions GmbH in der Gründung

package de.dappit.iron.open.guards;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Pattern;

/**
 * The artifacts of our own group that an open repository may name or resolve. The group alone tells nothing: Iron-Flow's main
 * repository, which holds the enterprise edition, builds under {@code de.dappit} too. So the open ones stand on a list, and
 * every other artifact of the group is refused, one nobody thought of too. A repository's own modules need no entry: its root names them.
 *
 * <p>The list knows names, not versions: a module of the main repository that has the name of an open library is told from it
 * by its version alone, which is the main repository's to keep apart.
 */
final class OpenArtifacts {

    static final String GROUP = "de.dappit";

    /** The group the main repository built under before; no open repository ever released under it. */
    static final String FORMER = "com.dappit";

    private static final String LIST = "open-artifacts.txt";
    private static final Pattern ARTIFACT = Pattern.compile("[a-z0-9]+(?:-[a-z0-9]+)*");

    private OpenArtifacts() {
    }

    /** The list this kit carries; fails when it is missing, empty or not a list of artifact names. */
    static Set<String> all() throws IOException {
        try (InputStream list = OpenArtifacts.class.getResourceAsStream(LIST)) {
            return read(list);
        }
    }

    /** The list, and the repository's own modules as "group:artifact:version" ({@link OwnModules}): what a pom or a jar of ours may be here. */
    static Set<String> all(OwnModules own) throws IOException {
        Set<String> out = new TreeSet<>(all());
        out.addAll(own.coordinates());
        return out;
    }

    static Set<String> read(InputStream list) throws IOException {
        if (list == null) {
            throw new IOException("the list of the open artifacts, " + LIST + ", is not on the class path");
        }
        Set<String> out = new TreeSet<>();
        for (String line : new String(list.readAllBytes(), StandardCharsets.UTF_8).lines().map(String::trim).toList()) {
            if (line.isEmpty() || line.startsWith("#")) {
                continue;
            }
            if (!ARTIFACT.matcher(line).matches()) {
                throw new IOException(LIST + ": '" + line + "' is no name of an artifact");
            }
            if (!out.add(line)) {
                throw new IOException(LIST + ": " + line + " stands there twice");
            }
        }
        if (out.isEmpty()) {
            throw new IOException(LIST + " names no artifact");
        }
        return out;
    }

    static Set<String> read(String list) throws IOException {
        return read(new ByteArrayInputStream(list.getBytes(StandardCharsets.UTF_8)));
    }

    /** Whether the group is ours, the former one too, or lies below one of them. */
    static boolean ours(String group) {
        return within(group, GROUP) || former(group);
    }

    static boolean former(String group) {
        return within(group, FORMER);
    }

    private static boolean within(String group, String root) {
        return group.equals(root) || group.startsWith(root + ".");
    }

    /** Why an artifact of ours may not stand here, or null when it is an open one, or a module of this repository in its own version. */
    static String refusal(String group, String artifact, String version, Set<String> open) {
        if (former(group)) {
            return "is of the Iron-Flow main repository's build";
        }
        return artifact != null && (group.equals(GROUP) && open.contains(artifact) || open.contains(group + ":" + artifact + ":" + version)) ? null
                : "is not on the list of the open artifacts (" + LIST + " of iron-open-guards), and in "
                + (version == null ? "a version no pom of this repository says" : "version " + version)
                + " it is no module of this repository: one the root's <modules> name, in the root's version";
    }
}
