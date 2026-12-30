// SPDX-License-Identifier: Apache-2.0
// Copyright (c) Dapp-IT Solutions GmbH in der Gründung

package de.dappit.iron.open.guards;

import java.io.File;
import java.io.IOException;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;
import java.util.regex.Pattern;

/**
 * The repository a guard judges, and the Maven repositories its build resolved from. The open parent's surefire hands both
 * over as system properties; a guard that gets neither fails, because a guard that judged nothing would pass.
 */
final class Repository {

    /** The repository root: the directory that holds {@code .mvn}, as Maven reports it. */
    static final String ROOT = "iron.open.repository.root";
    /** The local Maven repository of the build. */
    static final String LOCAL = "iron.open.local.repository";
    /** Further, read-only local repositories behind it, comma-separated (Maven's {@code maven.repo.local.tail}). */
    static final String TAIL = "iron.open.local.repository.tail";

    /**
     * Folders no walk enters, each with the file it lies beside: Maven's output beside a pom, npm's packages beside a package.json. A
     * folder of that name anywhere else, a package called {@code target} among them, holds sources like any other.
     */
    private static final Map<String, String> OUTPUT = Map.of("target", "pom.xml", "node_modules", "package.json");
    /** The folders sources and resources lie in: what is below one is written by hand, whatever it is called and lies beside. */
    private static final Pattern SOURCES = Pattern.compile("(?:^|/)src/[^/]+/(?:java|kotlin|groovy|scala|resources|webapp|filters)(?:/|$)");

    private Repository() {
    }

    /** The root of the repository under test; fails when the build did not say, or said something that is not one. */
    static Path root() {
        String value = System.getProperty(ROOT);
        if (unset(value)) {
            throw new IllegalStateException("system property " + ROOT + " is not set: run the guards through the open parent's"
                    + " surefire configuration, which sets it to the repository root");
        }
        Path root = Path.of(value).toAbsolutePath().normalize();
        if (!Files.isRegularFile(root.resolve("pom.xml"))) {
            throw new IllegalStateException(ROOT + " is " + root + ", which holds no pom.xml");
        }
        return root;
    }

    /** The local Maven repositories of the build, first the writable one, then its tail; those that do not exist are left out. */
    static List<Path> mavenRepositories() {
        List<Path> out = new ArrayList<>();
        String local = System.getProperty(LOCAL);
        if (!unset(local)) {
            out.add(Path.of(local));
        }
        String tail = System.getProperty(TAIL);
        if (!unset(tail)) {
            for (String one : tail.split(",")) {
                if (!one.isBlank()) {
                    out.add(Path.of(one.trim()));
                }
            }
        }
        return out.stream().map(p -> p.toAbsolutePath().normalize()).filter(Files::isDirectory).toList();
    }

    /** The entries of the test JVM's class path (surefire's own list: a manifest-only booter jar hides the real one). */
    static List<String> testClassPath() {
        String path = System.getProperty("surefire.test.class.path");
        if (unset(path)) {
            path = System.getProperty("java.class.path", "");
        }
        return List.of(path.split(File.pathSeparator)).stream().filter(s -> !s.isBlank()).toList();
    }

    /** Every pom.xml of the repository, sorted. */
    static List<Path> poms(Path root) throws IOException {
        return files(root, p -> p.getFileName().toString().equals("pom.xml"));
    }

    /** Every Java source under a {@code src} directory of the repository, sorted. */
    static List<Path> javaSources(Path root) throws IOException {
        return files(root, p -> p.getFileName().toString().endsWith(".java") && root.relativize(p).toString().contains("src/"));
    }

    /** Every regular file under {@code root} the predicate takes, never entering build output or another tool's copies. */
    static List<Path> files(Path root, Predicate<Path> take) throws IOException {
        if (!Files.isDirectory(root)) {
            throw new java.nio.file.NoSuchFileException(root.toString());
        }
        List<Path> out = new ArrayList<>();
        Files.walkFileTree(root, new SimpleFileVisitor<>() {
            @Override
            public FileVisitResult preVisitDirectory(Path dir, BasicFileAttributes attrs) {
                return !dir.equals(root) && isNoContent(root, dir) ? FileVisitResult.SKIP_SUBTREE : FileVisitResult.CONTINUE;
            }

            @Override
            public FileVisitResult visitFile(Path file, BasicFileAttributes attrs) {
                if (attrs.isRegularFile() && take.test(file)) {
                    out.add(file);
                }
                return FileVisitResult.CONTINUE;
            }
        });
        out.sort(null);
        return out;
    }

    /** The version control store, or a tool's output where that tool puts it. */
    private static boolean isNoContent(Path root, Path dir) {
        String name = dir.getFileName().toString();
        String beside = OUTPUT.get(name);
        return name.equals(".git") || beside != null && Files.isRegularFile(dir.resolveSibling(beside))
                && !inSources(relative(root, dir.getParent()));
    }

    /** Whether a repository-relative path lies in a folder of sources or resources. */
    static boolean inSources(String relative) {
        return SOURCES.matcher(relative).find();
    }

    /** A repository-relative path with forward slashes, for messages and patterns. */
    static String relative(Path root, Path file) {
        return root.relativize(file).toString().replace('\\', '/');
    }

    /** Unset, blank, or a Maven expression nobody resolved ({@code ${maven.repo.local.tail}} when the build has no tail). */
    static boolean unset(String value) {
        return value == null || value.isBlank() || value.contains("${");
    }
}
