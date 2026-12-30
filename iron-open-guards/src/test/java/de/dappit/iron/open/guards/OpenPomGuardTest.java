// SPDX-License-Identifier: Apache-2.0
// Copyright (c) Dapp-IT Solutions GmbH in der Gründung

package de.dappit.iron.open.guards;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.w3c.dom.Element;

/**
 * <b>The poms of an open repository name nothing of another edition, and DGS only where DGS is used.</b>
 * <ul>
 *   <li>No BUSL licence property ({@code iron.licence.busl.*}) is defined or read: the BUSL text belongs to the enterprise
 *       edition's parent, not to an open one.</li>
 *   <li>No module of the enterprise edition: no {@code <module>} under {@code iron-enterprise}, and nothing of
 *       {@code com.dappit}, the group the Iron-Flow main repository, which holds that edition, built under before.</li>
 *   <li>An artifact of {@code de.dappit} only when it stands on the list of the open ones ({@link OpenArtifacts}), wherever the pom
 *       names it: a parent, a dependency of any scope and type, a managed one, a plugin, a profile, a setting that writes its
 *       coordinates in one line. The repository's own modules, in its own version, need no entry: its root names them ({@link OwnModules}). An
 *       {@code <exclusion>} may name any artifact, because it keeps it out. A group is written out, never a property, so that a
 *       reader sees whose the artifact is.</li>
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

    /** Coordinates of ours in one line, as a plugin's settings write them: {@code de.dappit:iron-open-guards:test-jar:tests}. */
    private static final Pattern IN_ONE_LINE = Pattern.compile("(?<![\\w.-])((?:de|com)\\.dappit(?:\\.[\\w.-]+)?):([^\\s:]+)((?::[^\\s:,;]+)*+)");

    @Test
    void everyPomOfTheRepositoryIsOpen() throws IOException {
        Path root = Repository.root();
        List<Path> poms = Repository.poms(root);

        assertThat(poms).as("poms of the repository").isNotEmpty();
        assertThat(faults(root, poms, OwnModules.ofThisBuild())).as("poms that name another edition, or DGS where it is not used").isEmpty();
    }

    /** Every rule above, over the poms of a planted repository, whose build has nothing on its command line. */
    static List<String> faults(Path root, List<Path> poms) throws IOException {
        return faults(root, poms, OwnModules.of(root, Map.of()));
    }

    /** Every rule above, over these poms; each fault names the pom and the element. */
    static List<String> faults(Path root, List<Path> poms, OwnModules own) throws IOException {
        List<String> out = new ArrayList<>();
        Set<String> open = OpenArtifacts.all(own);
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
                Element holder = (Element) group.getParentNode();
                String value = group.getTextContent().trim();
                if (keepsOut(holder)) {
                    continue;
                }
                String at = rel + ": " + Poms.where(holder) + " " + Poms.coordinates(holder);
                if (value.contains("${")) {
                    out.add(at + " names its group by a property; write the group out");
                } else if (OpenArtifacts.ours(value) && (holder != project || OpenArtifacts.former(value))) { // its own name is no dependency
                    String refusal = OpenArtifacts.refusal(value, Poms.text(holder, "artifactId"), own.version(file, holder), open);
                    if (refusal != null) {
                        out.add(at + " " + refusal);
                    }
                }
            }
            for (Element one : Poms.descendants(project, "*")) {
                if (!Poms.children(one, null).isEmpty()) {
                    continue;
                }
                Matcher named = IN_ONE_LINE.matcher(one.getTextContent());
                while (named.find()) {
                    String refusal = OpenArtifacts.refusal(named.group(1), named.group(2), own.version(file, named.group(3)), open);
                    if (refusal != null) {
                        out.add(rel + ": " + Poms.where(one) + " " + named.group(1) + ":" + named.group(2) + " " + refusal);
                    }
                }
            }
            boolean dgsBom = DGS_BOM.equals(pom.artifactId());
            boolean dgsUser = dgsBom || importsDgsBom(project);
            for (Element group : Poms.descendants(project, "groupId")) {
                Element holder = (Element) group.getParentNode();
                if (!DGS_GROUP.equals(group.getTextContent().trim()) || keepsOut(holder)) {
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

    /** Whether this is an {@code <exclusion>} of a dependency: it keeps the artifact it names out, so naming it brings nothing in. */
    private static boolean keepsOut(Element holder) {
        return holder.getTagName().equals("exclusion") && Poms.where(holder).endsWith("dependency/exclusions/exclusion");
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

    private static final String INTERNAL = "<groupId>de.dappit</groupId><artifactId>iron-auth</artifactId>";

    /** The group is the main repository's too, so its artifact is told by the list, wherever a pom names it. */
    @Test
    void anArtifactOfOursThatIsNotOnTheListOfTheOpenOnesFailsWhereverItStands() throws IOException {
        for (String body : List.of(
                "<parent>" + INTERNAL + "<version>2.1.0</version></parent>",
                "<dependencies><dependency>" + INTERNAL + "</dependency></dependencies>",
                "<dependencies><dependency>" + INTERNAL + "<scope>test</scope></dependency></dependencies>",
                "<dependencies><dependency>" + INTERNAL + "<type>test-jar</type><scope>test</scope></dependency></dependencies>",
                "<dependencyManagement><dependencies><dependency>" + INTERNAL + "</dependency></dependencies></dependencyManagement>",
                "<build><plugins><plugin>" + INTERNAL + "</plugin></plugins></build>",
                "<build><pluginManagement><plugins><plugin>" + INTERNAL + "</plugin></plugins></pluginManagement></build>",
                "<build><extensions><extension>" + INTERNAL + "</extension></extensions></build>",
                "<build><plugins><plugin><artifactId>p</artifactId><dependencies><dependency>" + INTERNAL
                        + "</dependency></dependencies></plugin></plugins></build>",
                "<profiles><profile><id>x</id><dependencies><dependency>" + INTERNAL + "</dependency></dependencies></profile></profiles>")) {
            assertThat(judge("lib", body)).as(body).singleElement().asString()
                    .contains("de.dappit:iron-auth is not on the list of the open artifacts");
        }
        assertThat(judge("lib", "<build><plugins><plugin><artifactId>p</artifactId><configuration><scan>"
                + "de.dappit:iron-auth:test-jar:tests</scan></configuration></plugin></plugins></build>")).as("written in one line")
                .singleElement().asString().contains("configuration/scan de.dappit:iron-auth is not on the list");
        assertThat(judge("lib", "<dependencies><dependency><groupId>de.dappit.iron</groupId><artifactId>iron-common-dto</artifactId>"
                + "</dependency></dependencies>")).as("a group below ours").hasSize(1);
        assertThat(judge("lib", "<dependencies><dependency><groupId>${project.groupId}</groupId><artifactId>iron-auth</artifactId>"
                + "</dependency></dependencies>")).as("a group nobody can read").singleElement().asString()
                .contains("${project.groupId}:iron-auth names its group by a property");
    }

    @Test
    void anOpenArtifactOfOursPassesAndARepositorysOwnNameIsNoDependency() throws IOException {
        assertThat(judge("a-name-of-its-own", "<dependencies><dependency><groupId>de.dappit</groupId>"
                + "<artifactId>iron-common-dto</artifactId><scope>test</scope></dependency></dependencies><build><plugins><plugin>"
                + "<artifactId>p</artifactId><configuration><scan>de.dappit:iron-open-guards:test-jar:tests</scan></configuration>"
                + "</plugin></plugins></build>")).isEmpty();
    }

    private static final String OWN = "<groupId>de.dappit</groupId><artifactId>suite-lib</artifactId>";

    /**
     * A repository of version 1: its root names {@code lib}, {@code group}, {@code svc}, {@code bom} and, in a profile, {@code extra}, and
     * {@code group} names {@code below}. {@code managed} is what the root manages, {@code svc} is put into the pom of that module.
     */
    private Path suite(String name, String managed, String svc) throws IOException {
        Path root = tmp.resolve(name);
        Planted.pom(root, "<groupId>de.dappit</groupId><artifactId>suite</artifactId><version>${revision}</version><properties><revision>1</revision>"
                + "<old>0.9</old></properties><modules><module>lib</module><module>group</module><module>svc/pom.xml</module><module>./bom</module></modules>"
                + "<profiles><profile><id>x</id><modules><module>extra</module></modules></profile></profiles>"
                + "<dependencyManagement><dependencies>" + managed + "</dependencies></dependencyManagement>");
        String parent = "<parent><groupId>de.dappit</groupId><artifactId>suite</artifactId><version>${revision}</version>";
        Planted.pom(root.resolve("lib"), parent + "</parent><artifactId>suite-lib</artifactId>");
        Planted.pom(root.resolve("extra"), parent + "</parent><artifactId>suite-extra</artifactId>");
        Planted.pom(root.resolve("group"), parent + "</parent><artifactId>suite-group</artifactId><modules><module>below</module></modules>");
        Planted.pom(root.resolve("group/below"), parent + "<relativePath>../../pom.xml</relativePath></parent><groupId>de.dappit.suite</groupId><artifactId>below</artifactId>");
        Planted.pom(root.resolve("bom"), parent + "</parent><artifactId>suite-bom</artifactId><dependencyManagement><dependencies><dependency>" + OWN
                + "<version>${project.version}</version></dependency></dependencies></dependencyManagement>");
        Planted.pom(root.resolve("svc"), parent + "</parent><artifactId>suite-svc</artifactId>" + svc);
        return root;
    }

    private static String dependency(String body) {
        return "<dependencies><dependency>" + body + "</dependency></dependencies>";
    }

    private static String scan(String text) {
        return "<build><plugins><plugin><artifactId>p</artifactId><configuration><scan>" + text + "</scan></configuration></plugin></plugins></build>";
    }

    /** A repository's own modules are the ones its root names, down through theirs: the list is for what comes from elsewhere. */
    @Test
    void aRepositorysOwnModulesNeedNoEntryOnTheList() throws IOException {
        String managed = "<dependency>" + OWN + "<version>${project.version}</version></dependency>";
        String imported = "<dependency><groupId>de.dappit</groupId><artifactId>suite-bom</artifactId><version>1</version><type>pom</type><scope>import</scope></dependency>";
        int i = 0;
        for (List<String> one : List.of(
                List.of("", ""), List.of(managed, dependency(OWN)), List.of(imported, dependency(OWN)),
                List.of(managed, "<profiles><profile><id>y</id>" + dependency(OWN) + "</profile></profiles>"),
                List.of("", dependency(OWN + "<version>1</version>")), List.of("", dependency(OWN + "<version>${revision}</version>")),
                List.of("", dependency(OWN + "<version>${project.version}</version><type>test-jar</type><scope>test</scope>")),
                List.of("", "<properties><lib>${project.parent.version}</lib></properties>" + dependency(OWN + "<version>${lib}</version>")),
                List.of("", dependency("<groupId>de.dappit</groupId><artifactId>suite-extra</artifactId><version>1</version>")),
                List.of("", dependency("<groupId>de.dappit.suite</groupId><artifactId>below</artifactId><version>1</version>")),
                List.of(managed, "<build><plugins><plugin><artifactId>p</artifactId><configuration><paths><path>" + OWN + "</path></paths></configuration></plugin></plugins></build>"),
                List.of("", scan("de.dappit:suite-lib:test-jar:tests")), List.of("", scan("de.dappit:suite-lib:1")), List.of("", scan("de.dappit:suite-lib:jar:${revision}")))) {
            Path root = suite("own-" + i++, one.get(0), one.get(1));
            assertThat(faults(root, Repository.poms(root))).as(one.toString()).isEmpty();
        }
    }

    /** A version the build's command line sets is the repository's own then, in place of the one its root writes. */
    @Test
    void theVersionOnTheCommandLineIsTheRepositorysOwn() throws IOException {
        Path root = suite("command-line", "", dependency(OWN + "<version>${revision}</version>"));
        assertThat(faults(root, Repository.poms(root), OwnModules.of(root, Map.of("revision", "3")))).isEmpty();

        Path written = suite("written", "", dependency(OWN + "<version>1</version>"));
        assertThat(faults(written, Repository.poms(written), OwnModules.of(written, Map.of("revision", "3")))).singleElement().asString()
                .startsWith("svc/pom.xml: dependencies/dependency de.dappit:suite-lib is not on the list").contains("in version 1 ");
    }

    /** An artifact of the same name in another version is no module of this repository: it comes from elsewhere. */
    @Test
    void anOwnModuleInAnotherVersionIsRefused() throws IOException {
        int i = 0;
        for (String body : List.of(dependency(OWN + "<version>0.9</version>"), dependency(OWN + "<version>${old}</version>"), dependency(OWN + "<version>[1,2)</version>"),
                dependency(OWN + "<version>LATEST</version>"), dependency(OWN + "<version>${nobody.says}</version>"), dependency(OWN + "<version>10</version>"),
                "<properties><revision>0.9</revision></properties>" + dependency(OWN + "<version>${revision}</version>"),
                "<build><plugins><plugin>" + OWN + "<version>0.9</version></plugin></plugins></build>", scan("de.dappit:suite-lib:0.9"),
                scan("de.dappit:suite-lib:jar:tests:${old}"), scan("de.dappit:suite-lib:LATEST"))) {
            Path root = suite("version-" + i++, "", body);
            assertThat(faults(root, Repository.poms(root))).as(body).singleElement().asString()
                    .startsWith("svc/pom.xml: ").contains("de.dappit:suite-lib is not on the list of the open artifacts");
        }

        Path unsaid = suite("unsaid", "", dependency(OWN));
        assertThat(faults(unsaid, Repository.poms(unsaid))).as("no pom here says the version, so another one does").singleElement().asString()
                .startsWith("svc/pom.xml: dependencies/dependency de.dappit:suite-lib is not on the list");

        Path managed = suite("managed", "<dependency>" + OWN + "<version>0.9</version></dependency>", dependency(OWN));
        assertThat(faults(managed, Repository.poms(managed))).as("where the version stands, and where it is used").satisfiesExactly(
                one -> assertThat(one).startsWith("pom.xml: dependencyManagement/dependencies/dependency de.dappit:suite-lib is not on the list").contains("in version 0.9"),
                one -> assertThat(one).startsWith("svc/pom.xml: dependencies/dependency de.dappit:suite-lib is not on the list").contains("in version 0.9"));

        Path parent = suite("parent", "", "");
        Planted.pom(parent.resolve("svc"), "<parent><groupId>de.dappit</groupId><artifactId>suite</artifactId><version>0.9</version></parent><artifactId>suite-svc</artifactId>");
        assertThat(faults(parent, Repository.poms(parent))).singleElement().asString().startsWith("svc/pom.xml: parent de.dappit:suite is not on the list");

        Path apart = suite("apart", "", dependency(OWN + "<version>2</version>"));
        Planted.pom(apart.resolve("lib"), "<parent><groupId>de.dappit</groupId><artifactId>suite</artifactId><version>${revision}</version></parent><artifactId>suite-lib</artifactId><version>2</version>");
        Planted.pom(apart.resolve("bom"), "<groupId>org.example</groupId><artifactId>bom</artifactId><version>1</version>");
        assertThat(faults(apart, Repository.poms(apart))).as("a module that leaves the repository's version").singleElement().asString()
                .startsWith("svc/pom.xml: dependencies/dependency de.dappit:suite-lib is not on the list");
    }

    /** A pom the build does not reach makes nothing the repository's own, wherever it lies. */
    @Test
    void aPomNoModuleNamesMakesNothingTheRepositorysOwn() throws IOException {
        for (String place : List.of("tools", "lib/tools", "group/other", "lib/src/test/resources/x", "lib/src/main/java/x", "lib/src/it/x")) {
            Path root = suite("stray-" + place.replace('/', '-'), "", dependency(INTERNAL + "<version>1</version>"));
            Planted.pom(root.resolve(place), "<groupId>de.dappit</groupId><artifactId>iron-auth</artifactId><version>1</version>");
            assertThat(faults(root, Repository.poms(root))).as(place).singleElement().asString()
                    .startsWith("svc/pom.xml: dependencies/dependency de.dappit:iron-auth is not on the list");
        }
        Path root = suite("outside", "", dependency(INTERNAL + "<version>1</version>"));
        Files.writeString(root.resolve("pom.xml"), Files.readString(root.resolve("pom.xml")).replace("<module>lib</module>", "<module>lib</module><module>../beside</module>"));
        Planted.pom(tmp.resolve("beside"), "<groupId>de.dappit</groupId><artifactId>iron-auth</artifactId><version>1</version>");
        assertThat(faults(root, Repository.poms(root))).as("a module outside the repository").singleElement().asString().contains("de.dappit:iron-auth is not on the list");

        Path other = suite("other-group", "", dependency("<groupId>de.dappit</groupId><artifactId>below</artifactId><version>1</version>"));
        assertThat(faults(other, Repository.poms(other))).as("a name in another group").hasSize(1);
    }

    @Test
    void aModuleOfTheFormerGroupIsRefusedInItsOwnRepositoryToo() throws IOException {
        Path root = tmp.resolve("former");
        Planted.pom(root, "<groupId>com.dappit</groupId><artifactId>suite</artifactId><version>1</version>");
        Planted.pom(root.resolve("lib"), Planted.parentInRepo("com.dappit", "suite") + "<artifactId>lib</artifactId>");

        assertThat(faults(root, Repository.poms(root))).hasSize(2).allMatch(f -> f.contains("com.dappit:suite is of the Iron-Flow main repository's build"));
    }

    /** An exclusion keeps an artifact out: it is the one place where a pom may name one it must not have. */
    @Test
    void anExclusionMayNameWhatItKeepsOut() throws IOException {
        for (String out : List.of(INTERNAL, "<groupId>com.dappit</groupId><artifactId>iron-auth</artifactId>",
                "<groupId>" + DGS_GROUP + "</groupId><artifactId>graphql-dgs</artifactId>", "<groupId>de.dappit</groupId><artifactId>*</artifactId>")) {
            String exclusions = "<exclusions><exclusion>" + out + "</exclusion></exclusions>";
            assertThat(judge("lib", "<dependencies><dependency><groupId>g</groupId><artifactId>a</artifactId>" + exclusions + "</dependency></dependencies>"))
                    .as(out).isEmpty();
            assertThat(judge("lib", "<dependencies><dependency>" + INTERNAL + exclusions + "</dependency></dependencies>")).as("what it stands in is judged")
                    .singleElement().asString().contains("dependencies/dependency de.dappit:iron-auth is not on the list");
            assertThat(judge("lib", "<build><plugins><plugin><artifactId>p</artifactId><configuration>" + exclusions + "</configuration></plugin></plugins></build>"))
                    .as("a plugin's setting of that name is no exclusion of Maven's").hasSize(1);
        }
    }

    @Test
    void aListThatIsMissingEmptyOrNotAListOfNamesFails() throws IOException {
        assertThat(OpenArtifacts.all()).contains("iron-open-parent", "iron-common-dto").doesNotContain("iron-auth");
        assertThat(OpenArtifacts.read("# words\n\n  iron-a \n")).containsExactly("iron-a");
        assertThatThrownBy(() -> OpenArtifacts.read((java.io.InputStream) null)).isInstanceOf(IOException.class).hasMessageContaining("is not on the class path");
        assertThatThrownBy(() -> OpenArtifacts.read("# iron-a\n")).isInstanceOf(IOException.class).hasMessageContaining("names no artifact");
        assertThatThrownBy(() -> OpenArtifacts.read("iron-a\n*\n")).isInstanceOf(IOException.class).hasMessageContaining("'*' is no name of an artifact");
        assertThatThrownBy(() -> OpenArtifacts.read("iron-a\niron-a\n")).isInstanceOf(IOException.class).hasMessageContaining("stands there twice");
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
