// SPDX-License-Identifier: Apache-2.0
// Copyright (c) Dapp-IT Solutions GmbH in der Gründung

package de.dappit.iron.open.guards;

import static de.dappit.iron.open.guards.OpenPomGuardTest.DGS_BOM;
import static de.dappit.iron.open.guards.OpenPomGuardTest.DGS_GROUP;
import static de.dappit.iron.open.guards.OpenPomGuardTest.IMPORTS_DGS_BOM;
import static de.dappit.iron.open.guards.OpenPomGuardTest.NETFLIX_HOST;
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
 * <b>A DGS user asks Netflix's candidate repository for DGS alone, and fails closed.</b> Maven asks every repository it knows for
 * every artifact, so a repository added for one library could answer for any other. A pom repository is not inherited through an
 * import, so every pom that imports {@code de.dappit:iron-open-dgs-bom}, and that BOM itself, declares the repository on its own.
 * Each such pom needs:
 * <ul>
 *   <li>the repository {@code netflix-oss-candidates} at Netflix's candidates URL, its releases with {@code checksumPolicy}
 *       {@code fail} and its snapshots disabled (Maven's defaults are {@code warn} and enabled); no Netflix repository under
 *       another id, which the filter below does not reach, and no Netflix plugin repository;</li>
 *   <li>{@code .mvn/maven.config} at the repository root with {@code --strict-checksums},
 *       {@code -Daether.remoteRepositoryFilter.groupId=true} and the basedir line, each on its own line, and no line that
 *       loosens them;</li>
 *   <li>{@code .mvn/rrf/groupId-netflix-oss-candidates.txt} admitting {@code com.netflix.graphql.dgs} and nothing else:
 *       without that file the filter lets the repository answer for every groupId.</li>
 * </ul>
 * Each fault names the pom and the missing or loose item. A pom that neither is nor imports the BOM declares no Netflix
 * repository at all: {@link OpenPomGuardTest} holds that. The poms are read as written, like there.
 */
class DgsRepositoryGuardTest {

    static final String ID = "netflix-oss-candidates";
    static final String URL = "https://artifactory-oss.prod.netflix.net/artifactory/maven-oss-candidates";
    static final String CONFIG = ".mvn/maven.config";
    static final String FILTER = ".mvn/rrf/groupId-" + ID + ".txt";
    static final List<String> CONFIG_LINES = List.of("--strict-checksums", "-Daether.remoteRepositoryFilter.groupId=true",
            "-Daether.remoteRepositoryFilter.groupId.basedir=${session.rootDirectory}/.mvn/rrf");
    /** The options a line of maven.config sets otherwise than {@link #CONFIG_LINES}, each a prefix of a line. */
    static final List<String> SET_OTHERWISE = List.of("-Daether.remoteRepositoryFilter.groupId=",
            "-Daether.remoteRepositoryFilter.groupId.basedir=");
    /** Maven's options that let a checksum mismatch pass. */
    static final List<String> LAX = List.of("--lax-checksums", "-c");

    @Test
    void everyDgsUserOfTheRepositoryFailsClosed() throws IOException {
        Path root = Repository.root();
        List<Path> poms = Repository.poms(root);

        assertThat(poms).as("poms of the repository").isNotEmpty();
        assertThat(faults(root, poms)).as("DGS users whose Netflix repository or filter is loose").isEmpty();
    }

    /** Every rule above, over these poms of the repository at {@code root}; each fault names the pom and the item. */
    static List<String> faults(Path root, List<Path> poms) throws IOException {
        List<String> out = new ArrayList<>();
        List<String> build = null;
        for (Path file : poms) {
            Poms.Pom pom = Poms.read(file);
            if (!DGS_BOM.equals(pom.artifactId()) && !OpenPomGuardTest.importsDgsBom(pom.project())) {
                continue;
            }
            if (build == null) {
                build = buildFaults(root);
            }
            String rel = Repository.relative(root, file);
            for (String fault : repositoryFaults(pom.project())) {
                out.add(rel + ": " + fault);
            }
            for (String fault : build) {
                out.add(rel + ": " + fault);
            }
        }
        return out;
    }

    /** How this DGS user's pom declares Netflix's repositories. */
    static List<String> repositoryFaults(Element project) {
        List<String> out = new ArrayList<>();
        boolean declared = false;
        for (Element repository : Poms.descendants(project, "repository")) {
            if (!"repositories".equals(((Element) repository.getParentNode()).getTagName()) || !netflix(repository)) {
                continue;
            }
            String id = Poms.text(repository, "id");
            if (!ID.equals(id)) {
                out.add(Poms.where(repository) + " declares Netflix's repository " + Poms.text(repository, "url") + " under the id "
                        + id + ", which the groupId filter " + FILTER + " does not reach; its id is " + ID);
                continue;
            }
            declared = true;
            String url = Poms.text(repository, "url");
            if (!URL.equals(url)) {
                out.add(Poms.where(repository) + " " + ID + " points at " + url + "; it points at " + URL);
            }
            String policy = Poms.text(Poms.child(repository, "releases"), "checksumPolicy");
            if (!"fail".equals(policy)) {
                out.add(Poms.where(repository) + " " + ID + " has the releases checksumPolicy "
                        + (policy == null ? "unset, which Maven reads as warn" : policy) + "; it is fail");
            }
            String snapshots = Poms.text(Poms.child(repository, "snapshots"), "enabled");
            if (!"false".equals(snapshots)) {
                out.add(Poms.where(repository) + " " + ID + " has snapshots "
                        + (snapshots == null ? "unset, which Maven reads as enabled" : "enabled " + snapshots) + "; they are disabled");
            }
        }
        for (Element repository : Poms.descendants(project, "pluginRepository")) {
            if (netflix(repository)) {
                out.add(Poms.where(repository) + " declares Netflix's repository for plugins; DGS is no plugin, and no plugin comes"
                        + " from there");
            }
        }
        if (!declared) {
            out.add("declares no repository " + ID + " (releases checksumPolicy fail, snapshots disabled): a pom repository is not"
                    + " inherited through an import, so a DGS user declares it itself");
        }
        return out;
    }

    /** The repository's maven.config and groupId filter, the same for every DGS user of the repository. */
    static List<String> buildFaults(Path root) throws IOException {
        List<String> out = new ArrayList<>();
        Path config = root.resolve(CONFIG);
        if (!Files.isRegularFile(config)) {
            out.add(CONFIG + " is missing: it holds " + String.join(", ", CONFIG_LINES));
        } else {
            List<String> lines = lines(config);
            for (String line : CONFIG_LINES) {
                if (!lines.contains(line)) {
                    out.add(CONFIG + " lacks the line " + line);
                }
            }
            for (String line : lines) {
                for (String option : SET_OTHERWISE) {
                    if (line.startsWith(option) && !CONFIG_LINES.contains(line)) {
                        out.add(CONFIG + " sets " + line + ", which loosens or moves the groupId filter");
                    }
                }
                for (String word : line.split("\\s+")) {
                    if (LAX.contains(word)) {
                        out.add(CONFIG + " holds " + word + ", which lets a checksum mismatch pass");
                    }
                }
            }
        }
        Path filter = root.resolve(FILTER);
        if (!Files.isRegularFile(filter)) {
            out.add(FILTER + " is missing, so the filter lets " + ID + " answer for every groupId; it admits " + DGS_GROUP + " alone");
            return out;
        }
        List<String> groups = lines(filter);
        if (!groups.contains(DGS_GROUP)) {
            out.add(FILTER + " does not admit " + DGS_GROUP);
        }
        for (String group : groups) {
            if (!DGS_GROUP.equals(group)) {
                out.add(FILTER + " admits " + group + " too; it admits " + DGS_GROUP + " alone");
            }
        }
        return out;
    }

    /** Whether a repository element names Netflix, by its id or its URL. */
    private static boolean netflix(Element repository) {
        String url = Poms.text(repository, "url");
        return ID.equals(Poms.text(repository, "id")) || (url != null && url.contains(NETFLIX_HOST));
    }

    /** The trimmed lines of a file, without blank lines and {@code #} comments. */
    private static List<String> lines(Path file) throws IOException {
        return Files.readAllLines(file).stream().map(String::trim).filter(l -> !l.isEmpty() && !l.startsWith("#")).toList();
    }

    // ---- the guard proves each verdict on planted repositories --------------------------------------------------------

    @TempDir
    Path tmp;

    private int planted;

    static final String RELEASES_FAIL = "<releases><enabled>true</enabled><checksumPolicy>fail</checksumPolicy></releases>";
    static final String SNAPSHOTS_OFF = "<snapshots><enabled>false</enabled></snapshots>";

    private static String repository(String inner) {
        return "<repositories><repository><id>" + ID + "</id><url>" + URL + "</url>" + inner + "</repository></repositories>";
    }

    /** A repository whose one pom is {@code artifact} with {@code body}, and whose .mvn holds omphalos's config and filter. */
    private Path plant(String artifact, String body) throws IOException {
        Path dir = Files.createDirectories(tmp.resolve("repo-" + ++planted));
        Planted.pom(dir, "<groupId>de.dappit</groupId><artifactId>" + artifact + "</artifactId><version>1</version>" + body);
        Planted.write(dir.resolve(CONFIG), String.join("\n", CONFIG_LINES) + "\n");
        Planted.write(dir.resolve(FILTER), DGS_GROUP + "\n");
        return dir;
    }

    /** A DGS user: a pom that imports the DGS BOM, with {@code body}. */
    private Path consumer(String body) throws IOException {
        return plant("scheria", IMPORTS_DGS_BOM + body);
    }

    private static List<String> judge(Path dir) throws IOException {
        return faults(dir, Repository.poms(dir));
    }

    @Test
    void aCleanConsumerTheBomAndAPomWithoutDgsPass() throws IOException {
        assertThat(judge(consumer(repository(RELEASES_FAIL + SNAPSHOTS_OFF)))).as("the clean consumer").isEmpty();
        assertThat(judge(plant(DGS_BOM, repository(RELEASES_FAIL + SNAPSHOTS_OFF)))).as("the DGS BOM itself").isEmpty();
        Path plain = plant("lib", "");
        Files.delete(plain.resolve(FILTER));
        Files.delete(plain.resolve(CONFIG));
        assertThat(judge(plain)).as("a pom that is no DGS user needs neither repository nor filter").isEmpty();
    }

    @Test
    void aLooseRepositoryIsNamedItemByItem() throws IOException {
        assertThat(judge(consumer(repository("<releases><checksumPolicy>warn</checksumPolicy></releases>" + SNAPSHOTS_OFF))))
                .singleElement().asString().startsWith("pom.xml: repositories/repository " + ID)
                .contains("releases checksumPolicy warn; it is fail");
        assertThat(judge(consumer(repository(SNAPSHOTS_OFF)))).singleElement().asString()
                .contains("releases checksumPolicy unset, which Maven reads as warn");
        assertThat(judge(consumer(repository(RELEASES_FAIL + "<snapshots><enabled>true</enabled></snapshots>"))))
                .singleElement().asString().contains("snapshots enabled true; they are disabled");
        assertThat(judge(consumer(repository(RELEASES_FAIL)))).singleElement().asString()
                .contains("snapshots unset, which Maven reads as enabled");
        assertThat(judge(consumer(repository(RELEASES_FAIL + SNAPSHOTS_OFF).replace(URL, "http://example.org/maven"))))
                .singleElement().asString().contains(ID + " points at http://example.org/maven");
    }

    @Test
    void aMissingRepositoryOrOneUnderAnotherIdFails() throws IOException {
        assertThat(judge(consumer(""))).singleElement().asString()
                .isEqualTo("pom.xml: declares no repository " + ID + " (releases checksumPolicy fail, snapshots disabled): a pom"
                        + " repository is not inherited through an import, so a DGS user declares it itself");
        assertThat(judge(consumer(repository(RELEASES_FAIL + SNAPSHOTS_OFF).replace("<id>" + ID, "<id>netflix")))).hasSize(2)
                .anySatisfy(f -> assertThat(f).contains("under the id netflix, which the groupId filter " + FILTER + " does not reach"))
                .anySatisfy(f -> assertThat(f).contains("declares no repository " + ID));
        assertThat(judge(consumer(repository(RELEASES_FAIL + SNAPSHOTS_OFF) + "<pluginRepositories><pluginRepository><id>" + ID
                + "</id><url>" + URL + "</url></pluginRepository></pluginRepositories>"))).singleElement().asString()
                .contains("pluginRepositories/pluginRepository declares Netflix's repository for plugins");
        assertThat(judge(consumer("<profiles><profile><id>p</id>" + repository(SNAPSHOTS_OFF) + "</profile></profiles>")))
                .as("a repository in a profile is judged too").hasSize(1).singleElement().asString()
                .contains("profiles/profile/repositories/repository " + ID + " has the releases checksumPolicy unset");
    }

    @Test
    void aMissingOrLooseMavenConfigIsNamedLineByLine() throws IOException {
        for (String line : CONFIG_LINES) {
            Path dir = consumer(repository(RELEASES_FAIL + SNAPSHOTS_OFF));
            Files.writeString(dir.resolve(CONFIG), String.join("\n", CONFIG_LINES).replace(line + "\n", "").replace("\n" + line, ""));
            assertThat(judge(dir)).singleElement().asString().isEqualTo("pom.xml: " + CONFIG + " lacks the line " + line);
        }
        Path missing = consumer(repository(RELEASES_FAIL + SNAPSHOTS_OFF));
        Files.delete(missing.resolve(CONFIG));
        assertThat(judge(missing)).singleElement().asString().contains(CONFIG + " is missing");

        Path off = consumer(repository(RELEASES_FAIL + SNAPSHOTS_OFF));
        Files.writeString(off.resolve(CONFIG), String.join("\n", CONFIG_LINES) + "\n-Daether.remoteRepositoryFilter.groupId=false\n");
        assertThat(judge(off)).singleElement().asString()
                .contains("sets -Daether.remoteRepositoryFilter.groupId=false, which loosens or moves the groupId filter");
        Path lax = consumer(repository(RELEASES_FAIL + SNAPSHOTS_OFF));
        Files.writeString(lax.resolve(CONFIG), String.join("\n", CONFIG_LINES) + "\n--lax-checksums\n");
        assertThat(judge(lax)).singleElement().asString().contains("holds --lax-checksums, which lets a checksum mismatch pass");
    }

    @Test
    void aMissingOrWiderFilterFails() throws IOException {
        Path missing = consumer(repository(RELEASES_FAIL + SNAPSHOTS_OFF));
        Files.delete(missing.resolve(FILTER));
        assertThat(judge(missing)).singleElement().asString()
                .isEqualTo("pom.xml: " + FILTER + " is missing, so the filter lets " + ID + " answer for every groupId; it admits "
                        + DGS_GROUP + " alone");
        Path wider = consumer(repository(RELEASES_FAIL + SNAPSHOTS_OFF));
        Files.writeString(wider.resolve(FILTER), "# DGS only\n" + DGS_GROUP + "\norg.example\n");
        assertThat(judge(wider)).singleElement().asString().contains(FILTER + " admits org.example too");
        Path other = consumer(repository(RELEASES_FAIL + SNAPSHOTS_OFF));
        Files.writeString(other.resolve(FILTER), "com.netflix\n");
        assertThat(judge(other)).hasSize(2).anySatisfy(f -> assertThat(f).contains("does not admit " + DGS_GROUP))
                .anySatisfy(f -> assertThat(f).contains("admits com.netflix too"));
    }

    @Test
    void aRepositoryElsewhereIsNoDeclarationAndOneWithoutAUrlIsReadByItsId() throws IOException {
        String deploys = "<distributionManagement><repository><id>" + ID + "</id><url>" + URL + "</url></repository></distributionManagement>";
        assertThat(judge(consumer(deploys + repository(RELEASES_FAIL + SNAPSHOTS_OFF)))).as("where a build deploys to is not where it reads from").isEmpty();
        assertThat(judge(consumer(deploys))).singleElement().asString().startsWith("pom.xml: declares no repository " + ID);
        String other = "<repositories><repository><id>somebody</id></repository>";
        assertThat(judge(consumer(repository(RELEASES_FAIL + SNAPSHOTS_OFF).replace("<repositories>", other)))).as("no url and another id: not Netflix's").isEmpty();
        assertThat(judge(consumer(repository(RELEASES_FAIL + SNAPSHOTS_OFF).replace("<url>" + URL + "</url>", "")))).singleElement().asString()
                .contains(ID + " points at null; it points at " + URL);
    }
}
