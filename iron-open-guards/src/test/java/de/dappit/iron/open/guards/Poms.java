// SPDX-License-Identifier: Apache-2.0
// Copyright (c) Dapp-IT Solutions GmbH in der Gründung

package de.dappit.iron.open.guards;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.parsers.ParserConfigurationException;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;
import org.xml.sax.SAXException;

/** Reading a pom as written: no DOCTYPE, no external entity, no Maven model in between. */
final class Poms {

    /** One pom as written, with the coordinates it names for itself (its parent's group and version when it names none). */
    record Pom(Path file, Element project, String groupId, String artifactId, String version) {

        Optional<Element> parent() {
            return Optional.ofNullable(child(project, "parent"));
        }
    }

    private Poms() {
    }

    static Pom read(Path file) throws IOException {
        Element project = parse(file);
        if (!"project".equals(project.getTagName())) {
            throw new IOException(file + " is not a pom: its root element is <" + project.getTagName() + ">");
        }
        Element parent = child(project, "parent");
        String groupId = text(project, "groupId");
        String version = text(project, "version");
        if (parent != null) {
            groupId = groupId == null ? text(parent, "groupId") : groupId;
            version = version == null ? text(parent, "version") : version;
        }
        return new Pom(file, project, groupId, text(project, "artifactId"), version);
    }

    static Element parse(Path file) throws IOException {
        try {
            DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
            factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
            factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
            factory.setXIncludeAware(false);
            factory.setExpandEntityReferences(false);
            return factory.newDocumentBuilder().parse(Files.newInputStream(file)).getDocumentElement();
        } catch (ParserConfigurationException | SAXException e) {
            throw new IOException(file + " cannot be read as XML: " + e.getMessage(), e);
        }
    }

    /** The first direct child element of that name, or null. */
    static Element child(Element parent, String name) {
        if (parent == null) {
            return null;
        }
        List<Element> found = children(parent, name);
        return found.isEmpty() ? null : found.get(0);
    }

    /** The direct child elements of that name, in document order. */
    static List<Element> children(Element parent, String name) {
        List<Element> out = new ArrayList<>();
        if (parent == null) {
            return out;
        }
        NodeList nodes = parent.getChildNodes();
        for (int i = 0; i < nodes.getLength(); i++) {
            if (nodes.item(i) instanceof Element e && (name == null || e.getTagName().equals(name))) {
                out.add(e);
            }
        }
        return out;
    }

    /** Every element of that name below {@code root}, at any depth. */
    static List<Element> descendants(Element root, String name) {
        List<Element> out = new ArrayList<>();
        NodeList nodes = root.getElementsByTagName(name);
        for (int i = 0; i < nodes.getLength(); i++) {
            out.add((Element) nodes.item(i));
        }
        return out;
    }

    /** The trimmed text of the first direct child of that name, or null. */
    static String text(Element parent, String name) {
        Element e = child(parent, name);
        return e == null ? null : e.getTextContent().trim();
    }

    /** "groupId:artifactId" of a dependency, plugin or parent element; a missing groupId reads as an empty one. */
    static String coordinates(Element element) {
        String group = text(element, "groupId");
        return (group == null ? "" : group) + ":" + text(element, "artifactId");
    }

    /** The names of the elements from the project down to {@code node}, for a message: "dependencyManagement/.../dependency". */
    static String where(Node node) {
        List<String> names = new ArrayList<>();
        for (Node n = node; n != null && n instanceof Element e && !e.getTagName().equals("project"); n = n.getParentNode()) {
            names.add(0, e.getTagName());
        }
        return String.join("/", names);
    }
}
