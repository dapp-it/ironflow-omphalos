// SPDX-License-Identifier: Apache-2.0
// Copyright (c) Dapp-IT Solutions GmbH in der Gründung

package de.dappit.iron.open.guards;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.yaml.snakeyaml.LoaderOptions;
import org.yaml.snakeyaml.Yaml;
import org.yaml.snakeyaml.constructor.SafeConstructor;

/**
 * <b>The workflows do what they say.</b> Every commit pushed to {@code dev} or {@code main} gets a result of its own: the work happens on
 * {@code dev}, and other repositories call this one's workflows by commit, so a commit without a result, or with a cancelled one, is a
 * commit nobody checked. And the step that counts a caller's tests is run here as it stands in the workflow, over planted repositories.
 * The test-jar leaves this class out: it judges this repository's own workflows. It needs bash and python3, as the scans do.
 */
class OmphalosWorkflowTest {

    private static final List<String> OWN = List.of("ci.yml", "scans.yml");

    /** The workflow as a map. YAML 1.1 reads the key {@code on} as the boolean true. */
    static Map<Object, Object> workflow(String name) throws IOException {
        Path file = Repository.root().resolve(".github/workflows").resolve(name);
        return new Yaml(new SafeConstructor(new LoaderOptions())).load(Files.readString(file));
    }

    @Test
    void everyPushToDevAndMainAndEveryPullRequestIntoThemIsChecked() throws IOException {
        for (String name : OWN) {
            Map<Object, Object> on = map(workflow(name).get(true));
            for (String event : List.of("push", "pull_request")) {
                Map<Object, Object> filter = map(on.get(event));
                assertThat(filter).as("%s, %s: nothing but the branches narrows it", name, event).containsOnlyKeys("branches");
                assertThat((List<?>) filter.get("branches")).as("%s, %s", name, event).extracting(Object::toString)
                        .containsExactlyInAnyOrder("main", "dev");
            }
        }
    }

    /**
     * One group for each pushed commit: a group shared by two pushes cancels the first one's run, or drops it while it waits, whatever
     * {@code cancel-in-progress} says. Only a pull request's older run may go.
     */
    @Test
    void noPushTakesTheResultOfAnother() throws IOException {
        for (String name : OWN) {
            Map<Object, Object> concurrency = map(workflow(name).get("concurrency"));
            assertThat(concurrency.get("group").toString()).as("%s: the group of a run", name)
                    .endsWith("-${{ github.ref }}-${{ github.event_name == 'pull_request' && 'latest' || github.sha }}");
        }
    }

    // ---- the floor of maven-verify.yml ----------------------------------------------------------------------------------

    private static final String COUNT = "A green run executed at least the floor of tests";
    private static final String GUARDS = "de.dappit.iron.open.guards.";

    @TempDir
    Path tmp;

    /** The guards run in every module of a caller. Were their tests counted, a caller could lose all of its own and stay above its floor. */
    @Test
    void aCallersFloorIsHeldByItsOwnTestsAndNotByTheGuards() throws Exception {
        caller(Map.of("HumanDignityGuardTest", 25, "SpdxLicenceGuardTest", 8), 3);

        Said enough = count(3, false);
        assertThat(enough.text()).contains("3 tests of this repository ran in 1 reports", "the floor is 3", "33 tests of the guards ran beside them");
        assertThat(enough.exit()).as(enough.text()).isZero();
        Said few = count(4, false);
        assertThat(few.exit()).as(few.text()).isNotZero();
        assertThat(few.text()).contains("3 tests ran, fewer than the floor of 4");
    }

    /** In this repository the guards' tests are its own. GitHub says which case it is; when it does not say, the guards do not count. */
    @Test
    void theGuardsCountOnlyInTheRepositoryTheWorkflowIsFrom() throws Exception {
        caller(Map.of("HumanDignityGuardTest", 25, "SpdxLicenceGuardTest", 8), 3);

        assertThat(count(36, true).exit()).as("33 and 3").isZero();
        assertThat(count(37, true).exit()).isNotZero();
        assertThat(map(step("maven-verify.yml", "verify", COUNT).get("env")).get("GUARDS_ARE_ITS_OWN"))
                .isEqualTo("${{ job.workflow_repository == github.repository }}");
    }

    @Test
    void aGuardThatDidNotRunIsStillNamed() throws Exception {
        caller(Map.of("HumanDignityGuardTest", 25), 3);
        Said missing = count(1, false);
        assertThat(missing.exit()).as(missing.text()).isNotZero();
        assertThat(missing.text()).contains("did not run in m: no surefire report of SpdxLicenceGuardTest there");

        caller(Map.of("HumanDignityGuardTest", 25, "SpdxLicenceGuardTest", 0), 3);
        assertThat(count(1, false).text()).contains("SpdxLicenceGuardTest ran no test");
    }

    /** A module is left out only as Maven's output or an installed package: beside a pom, or beside a package.json. */
    @Test
    void aModuleInAFolderCalledTargetIsAModuleUnlessMavenWroteIt() throws Exception {
        caller(Map.of("HumanDignityGuardTest", 25, "SpdxLicenceGuardTest", 8), 3);
        Files.createDirectories(tmp.resolve("repo/m/target/x/src/main/java"));
        Planted.write(tmp.resolve("repo/m/pom.xml"), "<project/>\n");
        assertThat(count(1, false).exit()).as("beside a pom: Maven's output").isZero();

        Files.createDirectories(tmp.resolve("repo/tools/target/src/main/java"));
        assertThat(count(1, false).text()).contains("did not run in tools/target: ");
    }

    /** A module {@code m} with code, a report of each guard with its number of tests, and one report of the caller's own tests. */
    private void caller(Map<String, Integer> guards, int own) throws IOException {
        Files.createDirectories(tmp.resolve("temp"));
        Files.writeString(tmp.resolve("temp/tests-started"), "");
        Path jar = tmp.resolve("home/.m2/repository/de/dappit/iron-open-guards/1/iron-open-guards-1-tests.jar");
        Files.createDirectories(jar.getParent());
        try (OutputStream out = Files.newOutputStream(jar); ZipOutputStream zip = new ZipOutputStream(out)) {
            for (String guard : List.of("HumanDignityGuardTest", "SpdxLicenceGuardTest", "Repository")) {
                zip.putNextEntry(new ZipEntry((GUARDS + guard).replace('.', '/') + ".class"));
            }
        }
        Path module = tmp.resolve("repo/m");
        Files.createDirectories(module.resolve("src/main/java"));
        for (Map.Entry<String, Integer> guard : guards.entrySet()) {
            report(module, GUARDS + guard.getKey(), guard.getValue());
        }
        report(module, "org.example.OwnTest", own);
    }

    private static void report(Path module, String type, int tests) throws IOException {
        Planted.write(module.resolve("target/surefire-reports/TEST-" + type + ".xml"),
                "<testsuite name=\"" + type + "\" tests=\"" + tests + "\" errors=\"0\" skipped=\"0\" failures=\"0\"/>\n");
    }

    private Said count(int floor, boolean own) throws Exception {
        return run("maven-verify.yml", "verify", COUNT, tmp.resolve("repo"), Map.of("HOME", tmp.resolve("home").toString(),
                "RUNNER_TEMP", tmp.resolve("temp").toString(), "MINIMUM_TESTS", "" + floor, "GUARDS_ARE_ITS_OWN", "" + own));
    }

    // ---- reading and running ------------------------------------------------------------------------------------------------

    /** What a step said, both streams, and how it ended. */
    record Said(int exit, String text) {
    }

    private static Map<Object, Object> step(String workflow, String job, String name) throws IOException {
        List<?> steps = (List<?>) map(map(workflow(workflow).get("jobs")).get(job)).get("steps");
        return map(steps.stream().filter(one -> name.equals(map(one).get("name"))).findFirst()
                .orElseThrow(() -> new AssertionError(workflow + " has no step '" + name + "'")));
    }

    /** Runs a step of a workflow in {@code dir} as GitHub does, with bash. */
    static Said run(String workflow, String job, String name, Path dir, Map<String, String> env) throws IOException, InterruptedException {
        ProcessBuilder bash = new ProcessBuilder("bash", "--noprofile", "--norc", "-eo", "pipefail", "-c", step(workflow, job, name).get("run").toString());
        bash.directory(dir.toFile()).redirectErrorStream(true).environment().putAll(env);
        Process process = bash.start();
        process.getOutputStream().close();
        String text = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        return new Said(process.waitFor(), text);
    }

    @SuppressWarnings("unchecked")
    private static Map<Object, Object> map(Object node) {
        assertThat(node).isInstanceOf(Map.class);
        return (Map<Object, Object>) node;
    }
}
