// SPDX-License-Identifier: Apache-2.0
// Copyright (c) Dapp-IT Solutions GmbH in der Gründung

package de.dappit.iron.open.guards;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * <b>A scan leaves the checkout as it found it.</b> The scanners pass their own tests here too, and write nothing beside themselves: a
 * file one of them left would be a file of no family to {@link FileRegistryGuardTest}, and the next build after a push would fail.
 * The test-jar leaves this class out: it judges this repository's own scanners. It needs bash, git and python3, as the scans do.
 */
class OmphalosScannersTest {

    private static final String SCANNERS = ".github/scanners";

    @TempDir
    Path tmp;

    @Test
    void bothScannersPassTheirOwnTestAndLeaveNothingBesideThem() throws IOException, InterruptedException {
        Path scanners = Files.createDirectories(tmp.resolve("scanners"));
        for (Path one : files(Repository.root().resolve(SCANNERS))) {
            Files.copy(one, scanners.resolve(one.getFileName()));
        }
        List<Path> before = files(scanners);

        said(scanners, "python3", "-I", "planted.py", "secret-scan.sh");
        said(scanners, "python3", "-I", "sealed-scan.py", "selftest");

        try (Stream<Path> now = Files.list(scanners)) {
            assertThat(now.toList()).as("what lies in the folder of the scanners after both ran").containsExactlyInAnyOrderElementsOf(before);
        }
    }

    /** Who calls a scanner in another way, or imports one, gets Python's own folder all the same: it is no file of this repository. */
    @Test
    void whatPythonKeepsForItselfIsNoFileOfTheRepository() throws IOException, InterruptedException {
        said(Repository.root(), "git", "check-ignore", "-q", SCANNERS + "/__pycache__/range_lines.cpython-314.pyc");
    }

    private static List<Path> files(Path folder) throws IOException {
        try (Stream<Path> all = Files.list(folder)) {
            return all.filter(Files::isRegularFile).toList();
        }
    }

    /** Runs a command in {@code dir} and expects it to end with 0. */
    private static void said(Path dir, String... command) throws IOException, InterruptedException {
        ProcessBuilder builder = new ProcessBuilder(command).directory(dir.toFile()).redirectErrorStream(true);
        builder.environment().keySet().removeIf(name -> name.startsWith("GIT_") || name.startsWith("WQ_"));
        Process process = builder.start();
        process.getOutputStream().close();
        String text = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        assertThat(process.waitFor()).as("%s said: %s", List.of(command), text).isZero();
    }
}
