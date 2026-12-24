// SPDX-License-Identifier: Apache-2.0
// Copyright (c) Dapp-IT Solutions GmbH in der Gründung

package de.dappit.iron.open.guards;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.w3c.dom.Element;

/** What a source file and a pom say about their licence. */
final class Licences {

    /** The licence every open Iron-Flow repository publishes. */
    static final String OPEN = "Apache-2.0";

    /** The licence names a pom of ours may write, and their SPDX identifiers. Any other name fails: it is not guessed. */
    static final Map<String, String> NAME_TO_SPDX = Map.of(
            "Apache License, Version 2.0", OPEN,
            "Business Source License 1.1", "BUSL-1.1");

    private static final Pattern SPDX = Pattern.compile("SPDX-License-Identifier:\\s*([A-Za-z0-9.+-]+)");

    private Licences() {
    }

    /** The SPDX identifier in a source's first five lines, or empty: a later mention (a string in a test) does not count. */
    static String spdx(String source) {
        String[] lines = source.split("\n", 6);
        for (int i = 0; i < Math.min(5, lines.length); i++) {
            Matcher m = SPDX.matcher(lines[i]);
            if (m.find()) {
                return m.group(1);
            }
        }
        return "";
    }

    static String spdx(Path file) throws IOException {
        return spdx(Files.readString(file));
    }

    /**
     * The SPDX identifier of the licence a pom publishes: its own {@code <licenses>}, else its parent's, walking up. A parent
     * inside the repository is read by its relative path; one outside it (an installed release) from the Maven repositories.
     * Fails, naming the pom, when the chain breaks, a pom declares more or less than one licence, or names one nobody knows.
     */
    static String effective(Path pom, Path root, List<Path> mavenRepositories) throws IOException {
        Path current = pom;
        Set<Path> seen = new LinkedHashSet<>();
        while (true) {
            if (!seen.add(current)) {
                throw new IOException("the parent chain of " + pom + " returns to " + current);
            }
            Poms.Pom read = Poms.read(current);
            Element licences = Poms.child(read.project(), "licenses");
            if (licences != null) {
                List<Element> all = Poms.children(licences, "license");
                if (all.size() != 1) {
                    throw new IOException(current + " declares " + all.size() + " licences; an open repository publishes one");
                }
                String name = Poms.text(all.get(0), "name");
                String spdx = name == null ? null : NAME_TO_SPDX.get(name);
                if (spdx == null) {
                    throw new IOException(current + " names the licence '" + name + "', which no guard knows: write the"
                            + " licence's own name (" + NAME_TO_SPDX.keySet() + "), never a property");
                }
                return spdx;
            }
            Element parent = read.parent().orElseThrow(
                    () -> new IOException(pom + " publishes no licence: neither it nor a parent declares <licenses>"));
            current = parentPom(current, parent, root, mavenRepositories);
        }
    }

    /** The pom of {@code parent}: in the repository by its relative path, else installed in one of the Maven repositories. */
    static Path parentPom(Path child, Element parent, Path root, List<Path> mavenRepositories) throws IOException {
        Element rp = Poms.child(parent, "relativePath");
        String relative = rp == null ? "../pom.xml" : rp.getTextContent().trim();
        if (!relative.isEmpty()) {
            Path candidate = child.getParent().resolve(relative).normalize();
            if (Files.isDirectory(candidate)) {
                candidate = candidate.resolve("pom.xml");
            }
            if (candidate.startsWith(root) && Files.isRegularFile(candidate)) {
                Poms.Pom found = Poms.read(candidate);
                if (Poms.text(parent, "artifactId").equals(found.artifactId())) {
                    return candidate;
                }
            }
        }
        String group = Poms.text(parent, "groupId");
        String artifact = Poms.text(parent, "artifactId");
        String version = Poms.text(parent, "version");
        for (Path repository : mavenRepositories) {
            Path installed = installedPom(repository, group, artifact, version);
            if (Files.isRegularFile(installed)) {
                return installed;
            }
        }
        throw new IOException("the parent " + group + ":" + artifact + ":" + version + " of " + child
                + " is neither in the repository nor installed in " + mavenRepositories);
    }

    /** Where Maven keeps the pom of {@code group:artifact:version} in a local repository. */
    static Path installedPom(Path repository, String group, String artifact, String version) {
        return repository.resolve(group.replace('.', '/')).resolve(artifact).resolve(version)
                .resolve(artifact + "-" + version + ".pom");
    }
}
