// SPDX-License-Identifier: Apache-2.0
// Copyright (c) Dapp-IT Solutions GmbH in der Gründung

package de.dappit.iron.open.guards;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * <b>The scan of dignity-scan.yml sees what the Java guard sees.</b> Its step is run as it stands in the workflow, over the one list of
 * forms ({@link DignityForms}), so neither reader knows a form the other passes by. The test-jar leaves this class out: it judges this
 * repository's own workflow.
 */
class OmphalosDignityScanTest {

    @TempDir
    Path tmp;

    private OmphalosWorkflowTest.Said scan(Path root) throws Exception {
        return OmphalosWorkflowTest.run("dignity-scan.yml", "scan", "Human dignity stands first", root, Map.of());
    }

    @Test
    void theScanSeesEveryFormOfASwitchAndNothingThatOnlyLooksLikeOne() throws Exception {
        for (DignityForms.Form form : DignityForms.SWITCHES) {
            Planted.write(tmp.resolve("all").resolve(form.file()), form.text());
        }
        List<String> said = scan(tmp.resolve("all")).text().lines().filter(line -> line.contains("names a switch")).toList();
        assertThat(DignityForms.SWITCHES).allSatisfy(form -> assertThat(said).as("%s:%n%s", form.file(), form.text())
                .anyMatch(line -> line.startsWith("all/" + form.file() + ": ")));

        for (DignityForms.Form form : DignityForms.NONE) {
            Planted.write(tmp.resolve("none").resolve(form.file()), form.text());
        }
        OmphalosWorkflowTest.Said none = scan(tmp.resolve("none"));
        assertThat(none.text()).contains("human dignity stands first; " + DignityForms.NONE.size() + " settings files read");
        assertThat(none.exit()).as(none.text()).isZero();
    }

    @Test
    void aFolderCalledTargetIsLeftOutOnlyWhereMavenPutsItsOutput() throws Exception {
        Path root = tmp.resolve("r");
        Planted.write(root.resolve("pom.xml"), "<project/>\n");
        Planted.write(root.resolve("web/package.json"), "{}\n");
        for (String file : List.of("src/main/java/x/target/A.java", "lib/target/src/main/java/A.java", "target/src/main/java/A.java",
                "web/node_modules/x/src/main/java/A.java", "web/x/node_modules/src/main/java/A.java")) {
            Planted.write(root.resolve(file), DignityForms.READS);
        }
        assertThat(scan(root).text().lines()).extracting(line -> line.substring(0, line.indexOf(':'))).containsExactly(
                "r/lib/target/src/main/java/A.java", "r/src/main/java/x/target/A.java", "r/web/x/node_modules/src/main/java/A.java");
    }

    @Test
    void anEmptyCheckoutIsNeverGreen() throws Exception {
        assertThat(scan(Files.createDirectories(tmp.resolve("empty"))).exit()).isNotZero();
    }
}
