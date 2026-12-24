// SPDX-License-Identifier: Apache-2.0
// Copyright (c) Iron-Flow contributors

package de.dappit.iron.open.guards;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.w3c.dom.Element;

/**
 * <b>The poms of an open repository name nothing of another edition, and DGS only where DGS is used.</b>
 * <ul>
 *   <li>No BUSL licence property ({@code iron.licence.busl.*}) is defined or read: the BUSL text belongs to the enterprise
 *       edition's parent, not to an open one.</li>
 *   <li>No module of the enterprise edition: no {@code <module>} under {@code iron-enterprise}, and nothing of
 *       {@code com.dappit} (a parent, a dependency, a managed one, a plugin), the coordinates of the Iron-Flow main
 *       repository's own build, which holds that edition.</li>
 *   <li>The DGS platform import stands in {@code iron-open-dgs-bom} alone. A pom names {@code com.netflix.graphql.dgs} or the
 *       Netflix candidates repository only when it is that BOM or imports it: everybody else neither needs DGS nor asks that
 *       repository for anything.</li>
 * </ul>
 * The poms are read as written: a rule over the effective model would see what Spring Boot's parent adds, not what we wrote.
 */
class OpenPomGuardTest {

    static final String DGS_GROUP = "com.netflix.graphql.dgs";
    static final String DGS_PLATFORM = "graphql-dgs-platform-dependencies";
    static final String DGS_BOM = "iron-open-dgs-bom";
    static final String NETFLIX_HOST = "netflix.net";
    static final String BUSL_PROPERTY = "iron.licence.busl.";
    static final String MAIN_GROUP = "com.dappit";

    @Test
    void everyPomOfTheRepositoryIsOpen() throws IOException {
        Path root = Repository.root();
        List<Path> poms = Repository.poms(root);

        assertThat(poms).as("poms of the repository").isNotEmpty();
        assertThat(faults(root, poms)).as("poms that name another edition, or DGS where it is not used").isEmpty();
    }

    /** Every rule above, over these poms; each fault names the pom and the element. */
    static List<String> faults(Path root, List<Path> poms) throws IOException {
        List<String> out = new ArrayList<>();
        for (Path file : poms) {
            Poms.Pom pom = Poms.read(file);
            String rel = Repository.relative(root, file);
            Element project = pom.project();
            for (Element properties : Poms.descendants(project, "properties")) {
                for (Element property : Poms.children(properties, null)) {
                    if (property.getTagName().startsWith(BUSL_PROPERTY)) {
                        out.add(rel + ": defines the BUSL licence property " + property.getTagName());
                    }
                }
            }
            if (Files.readString(file).contains("${" + BUSL_PROPERTY)) {
                out.add(rel + ": reads a BUSL licence property (${" + BUSL_PROPERTY + "*})");
            }
            for (Element module : Poms.descendants(project, "module")) {
                for (String segment : module.getTextContent().trim().split("/")) {
                    if (segment.startsWith("iron-enterprise")) {
                        out.add(rel + ": names the enterprise module " + module.getTextContent().trim());
                    }
                }
            }
            for (Element group : Poms.descendants(project, "groupId")) {
                String value = group.getTextContent().trim();
                if (value.equals(MAIN_GROUP) || value.startsWith(MAIN_GROUP + ".")) {
                    out.add(rel + ": " + Poms.where(group.getParentNode()) + " " + Poms.coordinates((Element) group.getParentNode())
                            + " is of the Iron-Flow main repository's build");
                }
            }
            boolean dgsBom = DGS_BOM.equals(pom.artifactId());
            boolean dgsUser = dgsBom || importsDgsBom(project);
            for (Element group : Poms.descendants(project, "groupId")) {
                Element holder = (Element) group.getParentNode();
                if (!DGS_GROUP.equals(group.getTextContent().trim())) {
                    continue;
                }
                if (DGS_PLATFORM.equals(Poms.text(holder, "artifactId")) && !dgsBom) {
                    out.add(rel + ": " + Poms.where(holder) + " imports the DGS platform; only " + DGS_BOM + " does, a DGS user"
                            + " imports that BOM");
                } else if (!dgsUser) {
                    out.add(rel + ": " + Poms.where(holder) + " " + Poms.coordinates(holder) + " is DGS, and this pom neither is"
                            + " nor imports " + DGS_BOM);
                }
            }
            for (Element url : Poms.descendants(project, "url")) {
                Element holder = (Element) url.getParentNode();
                boolean repository = holder.getTagName().equals("repository") || holder.getTagName().equals("pluginRepository");
                if (repository && url.getTextContent().contains(NETFLIX_HOST) && !dgsUser) {
                    out.add(rel + ": declares the Netflix repository " + url.getTextContent().trim() + " and neither is nor"
                            + " imports " + DGS_BOM);
                }
            }
        }
        return out;
    }

    /** Whether the pom imports de.dappit:iron-open-dgs-bom in its dependencyManagement. */
    static boolean importsDgsBom(Element project) {
        for (Element management : Poms.descendants(project, "dependencyManagement")) {
            for (Element dependency : Poms.descendants(management, "dependency")) {
                if (DGS_BOM.equals(Poms.text(dependency, "artifactId")) && "import".equals(Poms.text(dependency, "scope"))) {
                    return true;
                }
            }
        }
        return false;
    }

    // ---- the guard proves each verdict on planted poms ----------------------------------------------------------------

    @TempDir
    Path tmp;

    private static final String DGS_IMPORT = "<dependencyManagement><dependencies><dependency><groupId>" + DGS_GROUP
            + "</groupId><artifactId>" + DGS_PLATFORM + "</artifactId><version>${dgs}</version><type>pom</type>"
            + "<scope>import</scope></dependency></dependencies></dependencyManagement>";
    private static final String NETFLIX_REPOSITORY = "<repositories><repository><id>n</id>"
            + "<url>https://artifactory-oss.prod.netflix.net/artifactory/maven-oss-candidates</url></repository></repositories>";
    private static final String DGS_STARTER = "<dependencies><dependency><groupId>" + DGS_GROUP
            + "</groupId><artifactId>graphql-dgs-spring-graphql-starter</artifactId></dependency></dependencies>";
    static final String IMPORTS_DGS_BOM = "<dependencyManagement><dependencies><dependency><groupId>de.dappit</groupId>"
            + "<artifactId>" + DGS_BOM + "</artifactId><version>2.1.0</version><type>pom</type><scope>import</scope>"
            + "</dependency></dependencies></dependencyManagement>";

    private List<String> judge(String artifact, String body) throws IOException {
        Path dir = Files.createDirectories(tmp.resolve(artifact + "-" + Math.abs(body.hashCode())));
        Path pom = Planted.pom(dir, "<groupId>de.dappit</groupId><artifactId>" + artifact + "</artifactId>"
                + "<version>1</version>" + body);
        return faults(dir, List.of(pom));
    }

    @Test
    void aPlainOpenPomIsClean() throws IOException {
        assertThat(judge("lib", "<properties><revision>2.1.0</revision></properties>"
                + "<modules><module>iron-open-bom</module></modules>")).isEmpty();
    }

    @Test
    void aBuslPropertyFailsWhetherDefinedOrRead() throws IOException {
        assertThat(judge("lib", "<properties><iron.licence.busl.name>Business Source License 1.1</iron.licence.busl.name>"
                + "</properties>")).singleElement().asString().contains("defines the BUSL licence property");
        assertThat(judge("lib", "<licenses><license><name>${iron.licence.busl.name}</name></license></licenses>"))
                .singleElement().asString().contains("reads a BUSL licence property");
    }

    @Test
    void anEnterpriseModuleOrAnythingOfTheMainBuildFails() throws IOException {
        assertThat(judge("lib", "<modules><module>iron-enterprise</module></modules>")).singleElement().asString()
                .contains("names the enterprise module iron-enterprise");
        assertThat(judge("lib", "<modules><module>../iron-enterprise/iron-auth</module></modules>")).hasSize(1);
        assertThat(judge("lib", "<dependencies><dependency><groupId>com.dappit</groupId><artifactId>iron-auth</artifactId>"
                + "<scope>test</scope></dependency></dependencies>")).singleElement().asString()
                .contains("dependencies/dependency com.dappit:iron-auth is of the Iron-Flow main repository's build");
        assertThat(judge("lib", "<parent><groupId>com.dappit</groupId><artifactId>iron-flow-parent</artifactId>"
                + "<version>2.0.0</version></parent>")).singleElement().asString().contains("parent com.dappit:iron-flow-parent");
    }

    @Test
    void theDgsImportStandsInTheDgsBomAloneAndItsRepositoryOnlyWithItsUsers() throws IOException {
        assertThat(judge(DGS_BOM, DGS_IMPORT + NETFLIX_REPOSITORY)).as("the DGS BOM itself").isEmpty();
        assertThat(judge("scheria", IMPORTS_DGS_BOM + NETFLIX_REPOSITORY + DGS_STARTER)).as("a DGS user").isEmpty();

        assertThat(judge("iron-open-parent", DGS_IMPORT)).singleElement().asString()
                .contains("dependencyManagement/dependencies/dependency imports the DGS platform");
        assertThat(judge("scheria", IMPORTS_DGS_BOM + DGS_IMPORT)).as("a DGS user imports the BOM, not the platform")
                .singleElement().asString().contains("imports the DGS platform");
        assertThat(judge("lib", DGS_STARTER)).singleElement().asString()
                .contains("com.netflix.graphql.dgs:graphql-dgs-spring-graphql-starter is DGS");
        assertThat(judge("lib", NETFLIX_REPOSITORY)).singleElement().asString().contains("declares the Netflix repository");
    }
}
