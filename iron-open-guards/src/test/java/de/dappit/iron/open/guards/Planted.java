// SPDX-License-Identifier: Apache-2.0
// Copyright (c) Dapp-IT Solutions GmbH in der Gründung

package de.dappit.iron.open.guards;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/** Planted repositories and Maven repositories, so that each guard proves every verdict it can give. */
final class Planted {

    static final String APACHE_NAME = "Apache License, Version 2.0";
    static final String BUSL_NAME = "Business Source License 1.1";

    private Planted() {
    }

    static String source(String spdx, String pkg, String type) {
        return "// SPDX-License-Identifier: " + spdx + "\n// Copyright (c) Dapp-IT Solutions GmbH in der Gründung\n\npackage " + pkg
                + ";\n\nclass " + type + " {\n}\n";
    }

    static String licences(String name) {
        return "<licenses><license><name>" + name + "</name></license></licenses>";
    }

    /** A parent outside the repository: an installed release, read from a Maven repository. */
    static String externalParent(String group, String artifact, String version) {
        return "<parent><groupId>" + group + "</groupId><artifactId>" + artifact + "</artifactId><version>" + version
                + "</version><relativePath/></parent>";
    }

    /** The repository's own parent one directory up (Maven's default relative path). */
    static String parentInRepo(String group, String artifact) {
        return "<parent><groupId>" + group + "</groupId><artifactId>" + artifact + "</artifactId><version>1</version></parent>";
    }

    /** Writes {@code dir/pom.xml} with {@code body} inside {@code <project>}. */
    static Path pom(Path dir, String body) throws IOException {
        return write(dir.resolve("pom.xml"), "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n<project xmlns=\"http://maven.apache.org/POM/4.0.0\">"
                + "<modelVersion>4.0.0</modelVersion>" + body + "</project>\n");
    }

    static Path write(Path file, String text) throws IOException {
        Files.createDirectories(file.getParent());
        return Files.writeString(file, text);
    }

    /**
     * Installs {@code group:artifact:version} in the Maven repository {@code maven}: its pom with {@code licenceName} (none
     * when null) and, when {@code parent} is a {@code group:artifact:version}, that parent. Returns the pom.
     */
    static Path install(Path maven, String group, String artifact, String version, String licenceName, String parent)
            throws IOException {
        String parentBlock = "";
        if (parent != null) {
            String[] gav = parent.split(":");
            parentBlock = externalParent(gav[0], gav[1], gav[2]);
        }
        Path pom = Licences.installedPom(maven, group, artifact, version);
        Files.createDirectories(pom.getParent());
        return Files.writeString(pom, "<project><modelVersion>4.0.0</modelVersion>" + parentBlock + "<groupId>" + group
                + "</groupId><artifactId>" + artifact + "</artifactId><version>" + version + "</version>"
                + (licenceName == null ? "" : licences(licenceName)) + "</project>\n");
    }

    /** The installed jar of {@code group:artifact:version} with these (empty) entries, and its pom beside it. */
    static Path jarOf(Path maven, String group, String artifact, String version, String... entries) throws IOException {
        install(maven, group, artifact, version, APACHE_NAME, null);
        return zip(jar(maven, group, artifact, version, null), entries);
    }

    static Path zip(Path file, String... entries) throws IOException {
        Files.createDirectories(file.getParent());
        try (ZipOutputStream out = new ZipOutputStream(Files.newOutputStream(file))) {
            for (String entry : entries) {
                out.putNextEntry(new ZipEntry(entry));
                out.closeEntry();
            }
        }
        return file;
    }

    /** An (empty) jar of {@code group:artifact:version} beside its pom, with an optional classifier. */
    static Path jar(Path maven, String group, String artifact, String version, String classifier) throws IOException {
        Path dir = Licences.installedPom(maven, group, artifact, version).getParent();
        Files.createDirectories(dir);
        String name = artifact + "-" + version + (classifier == null ? "" : "-" + classifier) + ".jar";
        return Files.write(dir.resolve(name), new byte[0]);
    }
}
