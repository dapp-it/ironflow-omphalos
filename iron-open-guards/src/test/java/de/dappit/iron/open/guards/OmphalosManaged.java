// SPDX-License-Identifier: Apache-2.0
// Copyright (c) Dapp-IT Solutions GmbH in der Gründung

package de.dappit.iron.open.guards;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.w3c.dom.Element;

/**
 * The version Maven gives each library a pom manages, worked out as Maven does it from the poms this build resolved: a pom's own
 * lines before its parent's, a managed library before an imported BOM, and among the BOMs the first one that names it.
 */
final class OmphalosManaged {

    private static final Pattern PROPERTY = Pattern.compile("\\$\\{([^}]+)}");

    private final Path root;
    private final List<Path> repositories;

    /** Poms are read inside {@code root} by their relative paths, and everything else from the Maven repositories. */
    OmphalosManaged(Path root, List<Path> repositories) {
        this.root = root;
        this.repositories = repositories;
    }

    /** "group:artifact" to version, for every jar the pom manages, its parents and the BOMs they import included. */
    Map<String, String> versions(Path pom) throws IOException {
        List<Element> lineage = new ArrayList<>();
        for (Path at = pom; at != null; ) {
            Poms.Pom read = Poms.read(at);
            lineage.add(read.project());
            at = read.parent().isEmpty() ? null : Licences.parentPom(at, read.parent().get(), root, repositories);
        }
        Map<String, String> properties = properties(lineage);
        Map<String, String> managed = new LinkedHashMap<>();
        Map<String, Path> imported = new LinkedHashMap<>();
        for (Element project : lineage) {
            for (Element one : Poms.children(Poms.child(Poms.child(project, "dependencyManagement"), "dependencies"), "dependency")) {
                String coordinates = value(Poms.coordinates(one), properties);
                String version = value(Poms.text(one, "version"), properties);
                String type = Poms.text(one, "type");
                if ("import".equals(Poms.text(one, "scope"))) {
                    imported.putIfAbsent(coordinates, installed(coordinates, version));
                } else if (Poms.text(one, "classifier") == null && (type == null || type.equals("jar"))) {
                    managed.putIfAbsent(coordinates, version);
                }
            }
        }
        for (Path bom : imported.values()) {
            versions(bom).forEach(managed::putIfAbsent);
        }
        return managed;
    }

    /** What the pom and its parents say of a property, the nearest first. */
    private static Map<String, String> properties(List<Element> lineage) {
        Map<String, String> out = new HashMap<>();
        for (Element project : lineage) {
            for (Element property : Poms.children(Poms.child(project, "properties"), null)) {
                out.putIfAbsent(property.getTagName(), property.getTextContent().trim());
            }
            for (String own : List.of("groupId", "version")) {
                for (Element from : new Element[] {project, Poms.child(project, "parent")}) {
                    if (Poms.text(from, own) != null) {
                        out.putIfAbsent("project." + own, Poms.text(from, own));
                    }
                }
            }
        }
        return out;
    }

    private static String value(String text, Map<String, String> properties) throws IOException {
        String out = text;
        for (int round = 0; out != null && out.contains("${"); round++) {
            Matcher property = PROPERTY.matcher(out);
            if (!property.find() || !properties.containsKey(property.group(1)) || round > 20) {
                throw new IOException("the version " + text + " cannot be worked out: " + out);
            }
            out = out.replace(property.group(), properties.get(property.group(1)));
        }
        return out;
    }

    private Path installed(String coordinates, String version) throws IOException {
        String[] ga = coordinates.split(":");
        for (Path repository : repositories) {
            Path pom = Licences.installedPom(repository, ga[0], ga[1], version);
            if (Files.isRegularFile(pom)) {
                return pom;
            }
        }
        throw new IOException("the BOM " + coordinates + ":" + version + " is not installed in " + repositories);
    }
}
