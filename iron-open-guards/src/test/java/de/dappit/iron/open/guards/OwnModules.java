// SPDX-License-Identifier: Apache-2.0
// Copyright (c) Dapp-IT Solutions GmbH in der Gründung

package de.dappit.iron.open.guards;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Pattern;

/**
 * The modules of the repository under test, told by its own poms: a repository that names its own root as a parent, or one of its modules
 * as a dependency, builds on nothing from elsewhere, so none of them needs an entry on the list of the open artifacts.
 *
 * <p>A pom that lies in a folder of sources or resources, or in an integration test ({@code src/it}), is a file some test reads and
 * no module: the name in it makes nothing this repository's own.
 */
final class OwnModules {

    private static final Pattern OF_A_TEST = Pattern.compile("(?:^|/)src/it/");

    private OwnModules() {
    }

    /** The coordinates of every module, "group:artifact"; a group or a name a pom writes as a property is no coordinate here. */
    static Set<String> of(Path root) throws IOException {
        Set<String> out = new TreeSet<>();
        for (Poms.Pom pom : poms(root)) {
            out.add(pom.groupId() + ":" + pom.artifactId());
        }
        return out;
    }

    /** The coordinates of the module that packed this jar into its {@code target}, or null for a jar from anywhere else. */
    static String builder(Path root, Path jar) throws IOException {
        for (Poms.Pom pom : poms(root)) {
            if (jar.getParent().equals(pom.file().resolveSibling("target")) && jar.getFileName().toString().startsWith(pom.artifactId() + "-" + version(pom))) {
                return pom.groupId() + ":" + pom.artifactId();
            }
        }
        return null;
    }

    /** The version a pom writes, or nothing when a property names it: then the name of the artifact alone has to fit. */
    private static String version(Poms.Pom pom) {
        return pom.version() == null || pom.version().contains("${") ? "" : pom.version();
    }

    private static List<Poms.Pom> poms(Path root) throws IOException {
        List<Poms.Pom> out = new ArrayList<>();
        for (Path file : Repository.poms(root)) {
            String rel = Repository.relative(root, file);
            if (!Repository.inSources(rel) && !OF_A_TEST.matcher(rel).find()) {
                out.add(Poms.read(file));
            }
        }
        return out;
    }
}
