// SPDX-License-Identifier: Apache-2.0
// Copyright (c) Dapp-IT Solutions GmbH in der Gründung

package de.dappit.iron.open.guards;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.regex.MatchResult;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.w3c.dom.Element;

/**
 * <b>Whoever builds on the open parent gets no library with a published hole that the parent decides.</b> Most of these come in
 * through another library, so no pom of a consumer names them and the parent's line is the only one that lifts them. A floor is the
 * first version without the hole, never a pin. It is judged on what Maven works out ({@link OmphalosManaged}), not on a property: for
 * the parent, and for a consumer that imports iron-open-dgs-bom, whose platform names older versions than Spring Boot does.
 */
class OmphalosSecurityFloorTest {

    /** The first version without the hole of each library, by "group:artifact", and the hole. */
    private record Floor(String artifact, String atLeast, String advisory) {
    }

    private static final List<Floor> FLOORS = List.of(
            new Floor("org.apache.tomcat.embed:tomcat-embed-core", "11.0.29", "GHSA-hjgg-fgrg-v37h"),
            new Floor("com.google.guava:guava", "33.7.2", "GHSA-xxph-c9ww-hj94"),
            new Floor("org.xerial.snappy:snappy-java", "1.1.10.9", "GHSA-gwq9-9ffj-mvrv, GHSA-q233-g92q-qxp6, GHSA-pm27-vjq7-f5fv"),
            new Floor("com.ongres.scram:scram-client", "3.3", "GHSA-p9jg-fcr6-3mhf"),
            new Floor("com.ongres.scram:scram-common", "3.3", "GHSA-p9jg-fcr6-3mhf"),
            new Floor("org.apache.commons:commons-configuration2", "2.15.0", "GHSA-337m-mw94-2v6g"),
            new Floor("org.apache.kerby:kerb-core", "2.1.2", "GHSA-x6vc-x4v4-hjhr"),
            new Floor("org.apache.httpcomponents:httpclient", "4.5.13", "GHSA-7r82-7xv7-xcpj"),
            new Floor("io.projectreactor:reactor-core", "3.8.7", "GHSA-5jp2-w3vg-5w3x, GHSA-p9xf-3946-vr35"),
            new Floor("io.opentelemetry:opentelemetry-api", "1.67.0", "GHSA-ccrj-gw8r-854m"),
            new Floor("org.eclipse.parsson:parsson", "1.1.8", "GHSA-q86x-4w7f-8hrm"),
            new Floor("org.postgresql:postgresql", "42.7.12", "CVE-2026-54291, GHSA-j92g-9f8w-j867"),
            new Floor("io.airlift:aircompressor", "2.0.3", "CVE-2025-67721, GHSA-vx9q-rhv9-3jvg"));

    /** The lines a module selects for itself: nothing here resolves them, so their properties are judged. */
    private static final List<Floor> LINES = List.of(
            new Floor("consumers-line.spring-boot.version", "4.1.3", "GHSA-qrf8-rpgm-gx6r, GHSA-jvvm-h938-83p5"),
            new Floor("consumers-line.reactor-bom.version", "2025.0.7", "GHSA-5jp2-w3vg-5w3x, GHSA-p9xf-3946-vr35"),
            new Floor("workqueue-line.opentelemetry.version", "1.67.0", "GHSA-ccrj-gw8r-854m"),
            new Floor("workqueue-line.postgresql.version", "42.7.12", "CVE-2026-54291, GHSA-j92g-9f8w-j867"));

    private static final Pattern HOLE = Pattern.compile("GHSA(?:-[a-z0-9]{4}){3}|CVE-\\d{4}-\\d{4,}");

    private static final String DGS_IMPORT = "<dependencyManagement><dependencies><dependency><groupId>de.dappit</groupId><artifactId>iron-open-dgs-bom</artifactId>"
            + "<version>%s</version><type>pom</type><scope>import</scope></dependency></dependencies></dependencyManagement>";

    @TempDir
    Path tmp;

    @Test
    void theParentManagesNoLibraryBelowItsFloor() throws IOException {
        assertThat(below(managed(consumer("plain", "")), FLOORS)).as("what a consumer of the open parent gets").isEmpty();
    }

    @Test
    void aConsumerThatImportsTheDgsBomKeepsEveryFloor() throws IOException {
        Map<String, String> plain = managed(consumer("plain", ""));
        Map<String, String> dgs = managed(consumer("dgs", DGS_IMPORT.formatted(version())));

        assertThat(dgs).as("the DGS platform is imported").containsKey("com.netflix.graphql.dgs:graphql-dgs-spring-graphql");
        assertThat(below(dgs, FLOORS)).as("what a consumer that serves GraphQL gets").isEmpty();
        assertThat(dgs.get("io.projectreactor:reactor-core")).as("Reactor is Spring Boot's").isEqualTo(plain.get("io.projectreactor:reactor-core"));
    }

    @Test
    void theLinesAModuleSelectsForItselfHoldTheirFloors() throws IOException {
        Map<String, String> properties = new TreeMap<>();
        for (Element property : Poms.children(Poms.child(Poms.read(Repository.root().resolve("pom.xml")).project(), "properties"), null)) {
            properties.put(property.getTagName(), property.getTextContent().trim());
        }
        assertThat(below(properties, LINES)).isEmpty();
    }

    /** A pom names a hole where it lifts a version over it: each one it names has its floor here, or the next change could lower it unseen. */
    @Test
    void everyHoleAPomNamesHasItsFloor() throws IOException {
        List<String> held = Stream.concat(FLOORS.stream(), LINES.stream()).flatMap(floor -> holes(floor.advisory()).stream()).toList();
        List<String> named = new ArrayList<>();
        for (Path pom : Repository.poms(Repository.root())) {
            named.addAll(holes(Files.readString(pom)));
        }

        assertThat(named).as("advisories named in the poms of this repository").isNotEmpty();
        assertThat(named).as("advisories a pom names and no floor holds").isSubsetOf(held);
    }

    private static List<String> holes(String text) {
        return HOLE.matcher(text).results().map(MatchResult::group).toList();
    }

    @Test
    void anOlderOrAnAbsentVersionIsNamedWithItsHole() {
        Floor floor = new Floor("g:a", "33.7.2", "GHSA-x");
        for (String version : List.of("33.7.2", "33.7.2-jre", "33.7.10-android", "34.0", "202611041320.0.0")) {
            assertThat(below(Map.of("g:a", version), List.of(floor))).as(version).isEmpty();
        }
        for (String version : List.of("33.7.1-jre", "33.7", "9.9.9")) {
            assertThat(below(Map.of("g:a", version), List.of(floor))).as(version).containsExactly("g:a: " + version + " is below 33.7.2 (GHSA-x)");
        }
        assertThat(below(Map.of(), List.of(floor))).containsExactly("g:a: is not managed, 33.7.2 or newer is needed (GHSA-x)");
    }

    /** Maven's order, on planted poms: own before parent, managed before imported, the first import before the next. */
    @Test
    void aVersionIsWorkedOutInMavensOrder() throws IOException {
        Path maven = tmp.resolve("maven");
        plantBom(maven, "one", manages("a", "1") + manages("b", "1") + manages("c", "1") + manages("d", "1"));
        plantBom(maven, "two", manages("b", "2") + manages("e", "2"));
        Path root = tmp.resolve("repo");
        Planted.pom(root, "<groupId>g</groupId><artifactId>p</artifactId><version>1</version><properties><c.version>3</c.version></properties>"
                + "<dependencyManagement><dependencies>" + imports("one") + manages("c", "${c.version}") + manages("d", "3") + "</dependencies></dependencyManagement>");
        Path pom = Planted.pom(root.resolve("m"), Planted.parentInRepo("g", "p") + "<artifactId>m</artifactId><properties><c.version>4</c.version></properties>"
                + "<dependencyManagement><dependencies>" + imports("two") + manages("d", "5") + "</dependencies></dependencyManagement>");

        assertThat(new OmphalosManaged(root, List.of(maven)).versions(pom)).isEqualTo(Map.of("g:a", "1", "g:b", "2", "g:c", "4", "g:d", "5", "g:e", "2"));
    }

    // ---- reading ------------------------------------------------------------------------------------------------------

    private static String manages(String artifact, String version) {
        return "<dependency><groupId>g</groupId><artifactId>" + artifact + "</artifactId><version>" + version + "</version></dependency>";
    }

    private static String imports(String bom) {
        return "<dependency><groupId>g</groupId><artifactId>" + bom + "</artifactId><version>1</version><type>pom</type><scope>import</scope></dependency>";
    }

    private static void plantBom(Path maven, String name, String managed) throws IOException {
        Planted.write(Licences.installedPom(maven, "g", name, "1"), "<project><groupId>g</groupId><artifactId>" + name + "</artifactId><version>1</version>"
                + "<dependencyManagement><dependencies>" + managed + "</dependencies></dependencyManagement></project>\n");
    }

    private static String version() throws IOException {
        return Poms.text(Poms.child(Poms.read(Repository.root().resolve("pom.xml")).project(), "properties"), "revision");
    }

    /** A repository of its own that builds on this parent and these BOMs as Maven installs them. */
    private Path consumer(String name, String body) throws IOException {
        for (String module : List.of(".", "iron-open-bom", "iron-open-dgs-bom")) {
            Path flattened = Repository.root().resolve(module).resolve(".flattened-pom.xml");
            assertThat(flattened).as("%s as Maven installs it: build the repository (mvn verify at its root)", module).isRegularFile();
            Path at = Licences.installedPom(tmp.resolve("installed"), "de.dappit", module.equals(".") ? "iron-open-parent" : module, version());
            Planted.write(at, Files.readString(flattened));
        }
        return Planted.pom(tmp.resolve(name), Planted.externalParent("de.dappit", "iron-open-parent", version()) + "<artifactId>" + name + "</artifactId>" + body);
    }

    private Map<String, String> managed(Path pom) throws IOException {
        List<Path> repositories = new ArrayList<>(List.of(tmp.resolve("installed")));
        repositories.addAll(Repository.mavenRepositories());
        return new OmphalosManaged(pom.getParent(), repositories).versions(pom);
    }

    private static List<String> below(Map<String, String> versions, List<Floor> floors) {
        List<String> out = new ArrayList<>();
        for (Floor floor : floors) {
            String version = versions.get(floor.artifact());
            if (version == null) {
                out.add(floor.artifact() + ": is not managed, " + floor.atLeast() + " or newer is needed (" + floor.advisory() + ")");
            } else if (isBelow(version, floor.atLeast())) {
                out.add(floor.artifact() + ": " + version + " is below " + floor.atLeast() + " (" + floor.advisory() + ")");
            }
        }
        return out;
    }

    /** Compares the leading numbers; a qualifier ({@code -jre}, {@code .Final}) does not count. */
    private static boolean isBelow(String version, String floor) {
        long[] a = numbers(version);
        long[] b = numbers(floor);
        for (int i = 0; i < Math.max(a.length, b.length); i++) {
            long left = i < a.length ? a[i] : 0;
            long right = i < b.length ? b[i] : 0;
            if (left != right) {
                return left < right;
            }
        }
        return false;
    }

    private static long[] numbers(String version) {
        String lead = version.replaceFirst("^(\\d+(?:\\.\\d+)*).*$", "$1");
        assertThat(lead).as("a version that starts with a number").matches("\\d+(?:\\.\\d+)*");
        return Arrays.stream(lead.split("\\.")).mapToLong(Long::parseLong).toArray();
    }
}
