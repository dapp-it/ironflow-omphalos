// SPDX-License-Identifier: Apache-2.0
// Copyright (c) Dapp-IT Solutions GmbH in der Gründung

package de.dappit.iron.open.guards;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.w3c.dom.Element;

/**
 * <b>This repository's own parent and BOMs</b>, as written and as Maven installs them. The test-jar leaves this class out:
 * a consumer has neither file.
 *
 * <p>The open parent carries no DGS import, no BUSL licence property and no module of the enterprise edition; it declares
 * no repository, publishes Apache-2.0 and the release version once. The installed BOMs carry no parent, so importing one
 * brings its list and nothing of the parent's: iron-open-bom lists Iron-Flow artifacts only, iron-open-dgs-bom the DGS
 * platform only, behind Spring Boot's own Reactor, which that platform would lower.
 */
class OmphalosOpenParentTest {

    private static final List<String> MODULES = List.of("iron-open-bom", "iron-open-dgs-bom", "iron-open-guards");

    private static Element parentPom() throws IOException {
        return Poms.read(Repository.root().resolve("pom.xml")).project();
    }

    @Test
    void theOpenParentCarriesNoDgsImportNoBuslPropertyAndNoEnterpriseModule() throws IOException {
        Path root = Repository.root();
        Element project = parentPom();

        assertThat(Poms.text(project, "artifactId")).isEqualTo("iron-open-parent");
        assertThat(OpenPomGuardTest.faults(root, List.of(root.resolve("pom.xml"))))
                .as("the rules every open pom keeps, on the open parent").isEmpty();
        assertThat(imports(project)).as("the BOMs the open parent imports")
                .isNotEmpty()
                .noneMatch(gav -> gav.startsWith(OpenPomGuardTest.DGS_GROUP + ":"));
        assertThat(Poms.children(Poms.child(project, "properties"), null)).extracting(Element::getTagName)
                .as("the open parent's properties").isNotEmpty()
                .noneMatch(name -> name.startsWith(OpenPomGuardTest.BUSL_PROPERTY));
        assertThat(Poms.children(Poms.child(project, "modules"), "module")).extracting(e -> e.getTextContent().trim())
                .as("its modules: this repository's own, nothing of another edition").containsExactlyElementsOf(MODULES);
        assertThat(Poms.descendants(project, "repositories")).as("repositories it declares").isEmpty();
        assertThat(Poms.descendants(project, "pluginRepositories")).as("plugin repositories it declares").isEmpty();
    }

    @Test
    void theOpenParentPublishesTheOpenLicenceAndTheReleaseVersionOnce() throws IOException {
        Path root = Repository.root();
        Element project = parentPom();
        Element properties = Poms.child(project, "properties");

        assertThat(Licences.effective(root.resolve("pom.xml"), root, List.of())).isEqualTo(Licences.OPEN);
        assertThat(Poms.text(project, "groupId")).isEqualTo("de.dappit");
        assertThat(Poms.text(project, "version")).isEqualTo("${revision}");
        assertThat(Poms.text(properties, "revision")).as("SemVer, first release 2.1.0").matches("\\d+\\.\\d+\\.\\d+");
        assertThat(Poms.text(properties, "iron-open.version")).isEqualTo("${revision}");
        assertThat(Poms.text(properties, "java.version")).isEqualTo("25");
        for (String module : MODULES) {
            Element child = Poms.read(root.resolve(module).resolve("pom.xml")).project();
            assertThat(Poms.text(child, "version")).as("%s has no version of its own", module).isNull();
            assertThat(Poms.text(Poms.child(child, "parent"), "version")).as("%s names its parent", module).isEqualTo("${revision}");
        }
        Element flatten = plugin(project, "flatten-maven-plugin");
        assertThat(Poms.text(Poms.child(flatten, "configuration"), "flattenMode")).isEqualTo("resolveCiFriendliesOnly");
        assertThat(Poms.text(Poms.child(flatten, "configuration"), "updatePomFile")).isEqualTo("true");
        assertThat(Poms.descendants(plugin(project, "maven-enforcer-plugin"), "id")).extracting(e -> e.getTextContent().trim())
                .containsExactly("exact-versions", "one-opentelemetry-release-line");
    }

    /** A bare version in a pattern of the enforcer means that version or any newer one; only the brackets make it that one alone. */
    @Test
    void theOneReleaseLineOfOpenTelemetryIsExactlyThatLine() throws IOException {
        List<String> passed = Poms.descendants(plugin(parentPom(), "maven-enforcer-plugin"), "include").stream().map(e -> e.getTextContent().trim()).toList();

        assertThat(passed).as("what the rule lets pass of each group").containsExactly(
                "io.opentelemetry:*:[${opentelemetry-sdk.version}]", "io.opentelemetry:*:[${opentelemetry-sdk.version}-alpha]",
                "io.opentelemetry.instrumentation:*:[${opentelemetry-instrumentation.version}]",
                "io.opentelemetry.instrumentation:*:[${opentelemetry-instrumentation.version}-alpha]");
    }

    @Test
    void theInstalledBomsCarryNoParentAndOnlyWhatTheyAreFor() throws IOException {
        Path root = Repository.root();
        Element bom = installed(root, "iron-open-bom");
        Element dgs = installed(root, "iron-open-dgs-bom");

        assertThat(Poms.child(bom, "parent")).as("iron-open-bom as installed has a parent").isNull();
        assertThat(Poms.child(dgs, "parent")).as("iron-open-dgs-bom as installed has a parent").isNull();
        assertThat(Poms.child(bom, "properties")).as("iron-open-bom as installed carries properties").isNull();
        assertThat(managed(bom)).as("what iron-open-bom manages").isNotEmpty().allMatch(gav -> gav.startsWith("de.dappit:"));
        assertThat(managed(dgs)).as("what iron-open-dgs-bom manages")
                .containsExactly("io.projectreactor:reactor-bom:import", OpenPomGuardTest.DGS_GROUP + ":" + OpenPomGuardTest.DGS_PLATFORM + ":import");
        assertThat(Poms.text(Poms.child(dgs, "properties"), "netflix-dgs.version")).as("the version the import reads")
                .isEqualTo(Poms.text(Poms.child(parentPom(), "properties"), "netflix-dgs.version"));
        assertThat(Poms.text(Poms.child(bom, "developers"), "developer")).as("no inherited developer")
                .doesNotContain("Spring");
    }

    /** An installed pom is read on other machines: a path of the machine that built it is of no use there and says whose it was. */
    @Test
    void noInstalledPomNamesAHomeFolderOrAnotherPlaceOfTheMachineThatBuiltIt() throws IOException {
        Path root = Repository.root();
        List<Path> installed = new ArrayList<>(List.of(root.resolve(".flattened-pom.xml")));
        for (Element module : Poms.children(Poms.child(parentPom(), "modules"), "module")) {
            installed.add(root.resolve(module.getTextContent().trim()).resolve(".flattened-pom.xml"));
        }
        assertThat(installed).as("the parent and every module").hasSize(MODULES.size() + 1);
        List<String> found = new ArrayList<>();
        for (Path pom : installed) {
            assertThat(pom).as("a pom as Maven installs it: build the repository (mvn verify at its root)").isRegularFile();
            machinePlaces(Files.readString(pom), root).forEach(line -> found.add(root.relativize(pom) + ":" + line));
        }
        assertThat(found).as("lines of an installed pom that name a place of this machine").isEmpty();
    }

    @Test
    void aPlaceOfTheMachinePlantedInAnInstalledPomIsSeenByItsLineAndAnUnresolvedPropertyIsNone() {
        Path root = Repository.root();
        String slash = "/"; // the paths are put together here, because no file of this repository names a home folder either
        for (String place : List.of(slash + "home/somebody/.cache/x", slash + "Users/somebody/x", slash + "root/.cache/x", "C:\\Users\\somebody\\x",
                "file://" + slash + "home/somebody/x", System.getProperty("user.home") + "/x", root.resolve("x").toString())) {
            assertThat(machinePlaces("<a>\n<b>" + place + "</b>\n</a>", root)).as(place).containsExactly(2);
        }
        for (String other : List.of("${user.home}/.cache/x", "https://example.org/home/page", "https://example.org/Users/x")) {
            assertThat(machinePlaces("<b>" + other + "</b>", root)).as(other).isEmpty();
        }
    }

    @TempDir
    Path tmp;

    @Test
    void aDgsImportABuslPropertyOrAnEnterpriseModulePlantedInTheOpenParentIsSeen() throws IOException {
        String real = Files.readString(Repository.root().resolve("pom.xml"));
        String dgs = "<dependency><groupId>com.netflix.graphql.dgs</groupId><artifactId>graphql-dgs-platform-dependencies</artifactId>"
                + "<version>${netflix-dgs.version}</version><type>pom</type><scope>import</scope></dependency>";
        List<String> plants = List.of(
                real.replace("<dependencyManagement>\n        <dependencies>", "<dependencyManagement>\n        <dependencies>" + dgs),
                real.replace("<revision>2.1.0</revision>", "<revision>2.1.0</revision><iron.licence.busl.name>x</iron.licence.busl.name>"),
                real.replace("<module>iron-open-guards</module>", "<module>iron-open-guards</module><module>iron-enterprise</module>"));
        List<String> seen = new ArrayList<>();
        for (int i = 0; i < plants.size(); i++) {
            assertThat(plants.get(i)).as("plant %d changed the real parent", i).isNotEqualTo(real);
            Path dir = Files.createDirectories(tmp.resolve("plant-" + i));
            Files.writeString(dir.resolve("pom.xml"), plants.get(i));
            List<String> faults = OpenPomGuardTest.faults(dir, List.of(dir.resolve("pom.xml")));
            assertThat(faults).as("plant %d", i).hasSize(1);
            seen.add(faults.get(0));
        }
        assertThat(seen.get(0)).contains("imports the DGS platform");
        assertThat(seen.get(1)).contains("defines the BUSL licence property iron.licence.busl.name");
        assertThat(seen.get(2)).contains("names the enterprise module iron-enterprise");
    }

    // ---- reading --------------------------------------------------------------------------------------------------------

    private static final Pattern HOME = Pattern.compile("(?<![\\w.~}-])/(?:home|Users|root)/|\\b[A-Za-z]:[\\\\/]Users[\\\\/]");

    /** The numbers of the lines that name a home folder of any system, this machine's own, or the folder of this checkout. */
    private static List<Integer> machinePlaces(String pom, Path root) {
        List<String> lines = pom.lines().toList();
        List<Integer> out = new ArrayList<>();
        for (int i = 0; i < lines.size(); i++) {
            String line = lines.get(i);
            if (HOME.matcher(line).find() || line.contains(System.getProperty("user.home")) || line.contains(root.toString())) {
                out.add(i + 1);
            }
        }
        return out;
    }

    /** The pom Maven installs for a module of this repository (flatten writes it next to the module's pom). */
    private static Element installed(Path root, String module) throws IOException {
        Path flattened = root.resolve(module).resolve(".flattened-pom.xml");
        assertThat(flattened).as("%s as Maven installs it: build the repository (mvn verify at its root) so that the BOMs"
                + " are flattened before this test", module).isRegularFile();
        return Poms.read(flattened).project();
    }

    /** "group:artifact:scope" of every managed dependency (scope empty when none). */
    private static List<String> managed(Element project) {
        List<String> out = new ArrayList<>();
        for (Element dependency : Poms.descendants(Poms.child(project, "dependencyManagement"), "dependency")) {
            String scope = Poms.text(dependency, "scope");
            out.add(Poms.coordinates(dependency) + (scope == null ? "" : ":" + scope));
        }
        return out;
    }

    /** "group:artifact" of every BOM the pom imports. */
    private static List<String> imports(Element project) {
        return managed(project).stream().filter(gav -> gav.endsWith(":import"))
                .map(gav -> gav.substring(0, gav.length() - ":import".length())).toList();
    }

    private static Element plugin(Element project, String artifactId) {
        Element build = Poms.child(project, "build");
        for (Element plugin : Poms.children(Poms.child(build, "plugins"), "plugin")) {
            if (artifactId.equals(Poms.text(plugin, "artifactId"))) {
                return plugin;
            }
        }
        throw new AssertionError("the open parent's <build><plugins> has no " + artifactId);
    }
}
