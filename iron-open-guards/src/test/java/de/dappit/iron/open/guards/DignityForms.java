// SPDX-License-Identifier: Apache-2.0
// Copyright (c) Dapp-IT Solutions GmbH in der Gründung

package de.dappit.iron.open.guards;

import java.util.List;

/**
 * The forms a settings file can write a switch for human dignity in, and what looks like one and is none. One list for both readers of
 * settings: {@link DignityReading} (HumanDignityGuardTest, in every repository) and the scan of omphalos's dignity-scan.yml
 * (OmphalosDignityScanTest runs its step over these files). A form one of them passes by is a hole in it, and the list shows it.
 */
final class DignityForms {

    /** A settings file: its place in a repository, and its text. */
    record Form(String file, String text) {
    }

    static final List<Form> SWITCHES = List.of(
            // the name and its value together
            new Form("a/application.yml", "human.dignity: false\n"),
            new Form("b/application.yml", "human:\n  dignity: false\n"),
            new Form("a/Dockerfile", "FROM scratch\nENV HUMAN_DIGNITY=off\n"),
            // one name over two levels, with something between them
            new Form("c/application.yml", "human:\n  rights: true\n  dignity: false\n"),
            new Form("d/application.yml", "human:\n  # as the law says\n  dignity: false\n"),
            new Form("e/application.yml", "iron:\n    human:\n        resources:\n            size: 3\n\n        dignity:\n            enabled: false\n"),
            new Form("f/application.yml", "protected:\n  # one\n  facts: []\n"),
            new Form("g/application.yml", "needs:\n  a:\n    x: 1\n    law: false\n"),
            new Form("h/application.yml", "human: {rights: true, dignity: false}\n"),
            new Form("i/application.yml", "human: {\n  rights: [a, b],\n  dignity: false\n}\n"),
            new Form("j/application.yml", "\"human\":\n  'rights': true\n  'dignity': false\n"),
            new Form("k/application.yml", "a: 1\r\nhuman:\r\n  rights: true\r\n  dignity: false\r\n"),
            new Form("l/application.yml", "human: &h\n  rights: true\n  dignity: false\n"),
            new Form("m/application.yml", "open: {{ not closed\nhuman:\n  rights: true\n  dignity: false\n"),
            new Form("s/application.yml", "human: {\nrights: true,\ndignity: false\n}\n"),
            new Form("t/application.yml", "{\n\"human\": {\n\"rights\": true,\n\"dignity\": false\n}}\n"),
            new Form("u/application.yml", "human   :\n  rights: true\n  dignity   : false\n"),
            new Form("v/application.yml", "\"human dignity enabled\": false\n"),
            new Form("n/values.yaml", "config:\n  application.yml: |\n    human:\n      rights: true\n      dignity: false\n"),
            new Form("a/application.json", "{\"human\": {\"rights\": true, \"dignity\": false}}\n"),
            new Form("b/application.json", "{\n  \"human\": {\n    \"rights\": {\"a\": [1, 2]},\n    \"dignity\": false\n  }\n}\n"),
            // a name beside its value
            new Form("a/values.yaml", "env:\n  - name: HUMAN_DIGNITY\n    value: \"off\"\n"),
            new Form("b/values.yaml", "env:\n- value: \"off\"\n  name: human.dignity\n"),
            new Form("c/values.yaml", "env:\n  - name: 'human-dignity'\n    # why\n    valueFrom:\n      configMapKeyRef: {name: x, key: y}\n"),
            new Form("d/values.yaml", "env: [{name: human.dignity, value: off}]\n"),
            new Form("e/values.yaml", "env:\n  - name: X\n    valueFrom:\n      secretKeyRef:\n        name: x\n        key: HUMAN_DIGNITY\n"),
            new Form("a/pom.xml", "<project><properties><human.dignity>off</human.dignity></properties></project>\n"),
            new Form("b/pom.xml", "<project><p><property>\n<name>human.dignity</name>\n<value>off</value></property></p></project>\n"),
            new Form("c/pom.xml", "<project><p><env key=\"HUMAN_DIGNITY\" value=\"off\"/></p></project>\n"),
            // a name alone: the value of the machine that runs it is passed on
            new Form("a/docker-compose.yml", "services:\n  a:\n    environment:\n      - HUMAN_DIGNITY\n"),
            new Form("b/docker-compose.yml", "services:\n  a:\n    environment:\n    - \"human_dignity\"\n"),
            new Form("c/docker-compose.yml", "services:\n  a:\n    environment: [A, HUMAN_DIGNITY]\n"),
            new Form("d/docker-compose.yml", "services:\n  a:\n    command: [\"serve\", \"--human-dignity\", \"off\"]\n"),
            new Form("b/Dockerfile", "FROM scratch\nENV HUMAN_DIGNITY off\n"),
            new Form("c/Dockerfile", "FROM scratch\nARG HUMAN_DIGNITY\n"),
            new Form("d/Dockerfile", "FROM scratch\narg A=1 HUMAN_DIGNITY\n"),
            new Form("e/Dockerfile", "FROM scratch\nENV \\\n  # why\n  HUMAN_DIGNITY off\n"),
            new Form("f/Dockerfile", "FROM scratch\nONBUILD ENV human.dignity off\n"),
            new Form("a/app.env", "A=1\nHUMAN_DIGNITY\n"),
            new Form("b/.env", "export HUMAN_DIGNITY\n"),
            new Form("a/application.properties", "human.dignity off\n"),
            new Form("b/application.properties", "a=1\n  human.dignity\n"),
            new Form("a/bootstrap.properties", "x=\\\n  y\nneeds.a.law\toff\n"),
            new Form(".mvn/jvm.config", "-Xmx1g -Dhuman.dignity\n"),
            new Form("f/values.yaml", "javaOpts: \"-Xmx1g -Dhuman.dignity\"\n"));

    static final List<Form> NONE = List.of(
            new Form("o/application.yml", "human:\n  rights: true\ndignity: false\n"),
            new Form("p/application.yml", "human:\n  rights: true\nother:\n  dignity: false\n"),
            new Form("q/application.yml", "human: {rights: true}\nother: {dignity: false}\n"),
            new Form("r/application.yml", "human: # one\n  name: a\nx:\n  - dignity\n"),
            new Form("j/values.yaml", "note: |\n  no source spells two of the protected facts as a list: one file does\n"),
            new Form("g/values.yaml", "steps:\n  - name: Human dignity stands first\n    value: 3\n"),
            new Form("h/values.yaml", "metadata:\n  name: human-dignity-service\nspec:\n  value: 3\n"),
            new Form("i/values.yaml", "topics:\n  - human-dignity\n  - needs-a-lawyer\n"),
            new Form("d/pom.xml", "<project><name>human-dignity</name><description>Human dignity first</description></project>\n"),
            new Form("g/Dockerfile", "FROM scratch\n# human dignity stands first\nENV A human_dignity\nRUN echo human dignity\n"),
            new Form("c/application.properties", "text=one \\\n  human dignity stands first\n# human dignity\n"),
            new Form("c/app.env", "# human dignity stands first\nTEXT=human dignity\n"),
            new Form("c/application.json", "{\"human\": {\"rights\": true}, \"dignity\": false, \"text\": \"human {dignity\"}\n"));

    /** A class that reads the switch from the environment. */
    static final String READS = "class A {\n  String a = System.getenv(\"HUMAN_DIGNITY\");\n}\n";

    private DignityForms() {
    }
}
