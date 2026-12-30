// SPDX-License-Identifier: Apache-2.0
// Copyright (c) Dapp-IT Solutions GmbH in der Gründung

package de.dappit.iron.open.guards;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.yaml.snakeyaml.LoaderOptions;
import org.yaml.snakeyaml.Yaml;
import org.yaml.snakeyaml.constructor.SafeConstructor;

/**
 * <b>Every commit pushed to {@code dev} or {@code main} gets a result of its own.</b> The work happens on {@code dev}, and other
 * repositories call this one's workflows by commit, so a commit without a result, or with a cancelled one, is a commit nobody checked.
 * The test-jar leaves this class out: it judges this repository's own workflows.
 */
class OmphalosWorkflowTest {

    private static final List<String> OWN = List.of("ci.yml", "scans.yml");

    /** The workflow as a map. YAML 1.1 reads the key {@code on} as the boolean true. */
    private static Map<Object, Object> workflow(String name) throws IOException {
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

    @SuppressWarnings("unchecked")
    private static Map<Object, Object> map(Object node) {
        assertThat(node).isInstanceOf(Map.class);
        return (Map<Object, Object>) node;
    }
}
