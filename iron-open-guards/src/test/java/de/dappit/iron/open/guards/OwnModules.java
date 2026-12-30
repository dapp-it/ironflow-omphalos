// SPDX-License-Identifier: Apache-2.0
// Copyright (c) Dapp-IT Solutions GmbH in der Gründung

package de.dappit.iron.open.guards;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.w3c.dom.Element;
import org.w3c.dom.Node;

/**
 * The modules of the repository under test: the root, and what its {@code <modules>} name, followed down. A repository that names its own
 * root as a parent, or one of its modules as a dependency, builds on nothing from elsewhere, so none of them needs an entry on the list
 * of the open artifacts.
 *
 * <p>A module is the repository's own in the repository's own version, the root's, and in no other: an artifact of the same name in
 * another version comes from a Maven repository. A pom no module names builds nothing here, wherever it lies.
 */
final class OwnModules {

    private static final Pattern PROPERTY = Pattern.compile("\\$\\{([^}]+)}");
    /** The properties Maven lets a build's command line set in a version. */
    private static final List<String> ON_THE_COMMAND_LINE = List.of("revision", "sha1", "changelist");

    private final Path root;
    private final Map<String, String> commandLine;
    private final String version;
    private final Map<String, Path> poms = new TreeMap<>();

    private OwnModules(Path root, Map<String, String> commandLine) throws IOException {
        this.root = root;
        this.commandLine = commandLine;
        Path top = root.resolve("pom.xml");
        Set<Path> read = new HashSet<>(Repository.poms(root)); // a module the other guards do not read is none of ours
        version = read.contains(top) ? versionOf(top) : null;
        Deque<Path> open = new ArrayDeque<>(List.of(top));
        while (version != null && !open.isEmpty()) {
            Path file = open.remove();
            if (!read.remove(file)) {
                continue;
            }
            Poms.Pom pom = Poms.read(file);
            if (version.equals(versionOf(file))) {
                poms.put(pom.groupId() + ":" + pom.artifactId(), file);
            }
            List<Element> holders = new ArrayList<>(List.of(pom.project()));
            holders.addAll(Poms.children(Poms.child(pom.project(), "profiles"), "profile"));
            for (Element holder : holders) {
                for (Element module : Poms.children(Poms.child(holder, "modules"), "module")) {
                    Path at = file.resolveSibling(module.getTextContent().trim()).normalize();
                    open.add(at.endsWith("pom.xml") ? at : at.resolve("pom.xml"));
                }
            }
        }
    }

    /** The modules of the repository this build builds: what its command line says of the version counts, and surefire hands it on. */
    static OwnModules ofThisBuild() throws IOException {
        Map<String, String> said = new TreeMap<>();
        for (String name : ON_THE_COMMAND_LINE) {
            if (System.getProperty(name) != null) {
                said.put(name, System.getProperty(name));
            }
        }
        return of(Repository.root(), said);
    }

    /** The modules of a repository whose build has these properties on its command line, which win over the poms'. */
    static OwnModules of(Path root, Map<String, String> commandLine) throws IOException {
        return new OwnModules(root, commandLine);
    }

    /** Every module as "group:artifact:version"; a group or a name a pom writes as a property is no coordinate here. */
    Set<String> coordinates() {
        Set<String> out = new TreeSet<>();
        poms.keySet().forEach(name -> out.add(name + ":" + version));
        return out;
    }

    /** Whether a module of this repository packed this jar into its {@code target}: its name is the module's and its version. */
    boolean packed(Path jar) throws IOException {
        for (Path file : poms.values()) {
            String name = Poms.read(file).artifactId() + "-" + version;
            String said = jar.getFileName().toString();
            if (jar.getParent().equals(file.resolveSibling("target")) && (said.equals(name + ".jar") || said.startsWith(name + "-") && said.endsWith(".jar"))) {
                return true;
            }
        }
        return false;
    }

    /**
     * The version of what this element of a pom names (a parent, a dependency, a plugin), as far as the poms of this repository say it;
     * null when they do not, and then a parent or a BOM from elsewhere says it.
     */
    String version(Path file, Element named) throws IOException {
        String written = Poms.text(named, "version");
        if (written != null) {
            return value(written, named.getTagName().equals("parent") ? root.resolve("pom.xml") : file);
        }
        return named.getTagName().equals("parent") ? null : managed(file, named, new HashSet<>());
    }

    /**
     * The version coordinates in one line name after the artifact ({@code :jar:tests:1.0}). Where they name none, as a setting that picks
     * among the dependencies does, they bring nothing in, and the repository's own is as good as said.
     */
    String version(Path file, String rest) throws IOException {
        for (String part : rest.split(":")) {
            String value = value(part, file);
            if (value == null || value.matches("[\\d\\[(].*|LATEST|RELEASE") && !value.equals(version)) {
                return value;
            }
        }
        return version;
    }

    /** Where a pom, one of its parents here, or a BOM of this repository they import manages what is named without a version. */
    private String managed(Path file, Element named, Set<Path> seen) throws IOException {
        boolean plugin = named.getTagName().equals("plugin");
        List<Path> boms = new ArrayList<>();
        for (Path at = file; at != null && seen.add(at); at = parentHere(at)) {
            Element project = Poms.read(at).project();
            List<Element> holders = new ArrayList<>(List.of(project));
            for (Node n = named.getParentNode(); at.equals(file) && n instanceof Element e; n = n.getParentNode()) {
                if (e.getTagName().equals("profile")) {
                    holders.add(0, e); // what a profile names, the same profile may manage
                }
            }
            for (Element holder : holders) {
                Element management = plugin ? Poms.child(Poms.child(holder, "build"), "pluginManagement") : Poms.child(holder, "dependencyManagement");
                for (Element one : Poms.children(Poms.child(management, plugin ? "plugins" : "dependencies"), plugin ? "plugin" : "dependency")) {
                    if (!plugin && "import".equals(Poms.text(one, "scope"))) {
                        Path bom = poms.get(Poms.coordinates(one));
                        if (bom != null && version.equals(version(at, one))) {
                            boms.add(bom);
                        }
                    } else if (Poms.text(one, "version") != null && key(one).equals(key(named))) {
                        return value(Poms.text(one, "version"), at);
                    }
                }
            }
        }
        for (Path bom : boms) {
            String version = managed(bom, named, seen);
            if (version != null) {
                return version;
            }
        }
        return null;
    }

    /** What Maven tells one managed artifact from another by. */
    private static String key(Element named) {
        String type = Poms.text(named, "type");
        return Poms.coordinates(named) + ":" + (type == null ? "jar" : type) + ":" + Poms.text(named, "classifier");
    }

    private String versionOf(Path file) throws IOException {
        String written = Poms.read(file).version();
        return written == null ? null : value(written, file);
    }

    /** The parent of a pom when it is the pom its relative path leads to in this repository, as Maven tells it, or null. */
    private Path parentHere(Path file) throws IOException {
        Element parent = Poms.read(file).parent().orElse(null);
        Path at = parent == null ? null : Licences.parentInRepository(file, parent, root);
        if (at == null) {
            return null;
        }
        Poms.Pom found = Poms.read(at);
        return Poms.coordinates(parent).equals(found.groupId() + ":" + found.artifactId()) && String.valueOf(Poms.text(parent, "version")).equals(found.version()) ? at : null;
    }

    /** A text with its properties filled in from the pom and its parents here, the nearest first; null when none of them says one. */
    private String value(String text, Path file) throws IOException {
        String out = text;
        for (int round = 0; round < 20; round++) {
            Matcher property = PROPERTY.matcher(out);
            if (!property.find()) {
                return out;
            }
            String said = property(property.group(1), file);
            if (said == null) {
                return null;
            }
            out = out.replace(property.group(), said);
        }
        return null;
    }

    private String property(String name, Path file) throws IOException {
        if (commandLine.containsKey(name)) {
            return commandLine.get(name);
        }
        Set<Path> seen = new HashSet<>();
        for (Path at = file; at != null && seen.add(at); at = parentHere(at)) {
            Poms.Pom pom = Poms.read(at);
            String said = switch (name) {
                case "project.version", "pom.version", "version" -> pom.version();
                case "project.parent.version", "parent.version" -> pom.parent().map(parent -> Poms.text(parent, "version")).orElse(null);
                default -> Poms.text(Poms.child(pom.project(), "properties"), name);
            };
            if (said != null) {
                return said;
            }
        }
        return null;
    }
}
