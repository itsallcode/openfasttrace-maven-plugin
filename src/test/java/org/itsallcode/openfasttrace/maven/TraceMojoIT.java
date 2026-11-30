package org.itsallcode.openfasttrace.maven;

import static com.exasol.mavenprojectversiongetter.MavenProjectVersionGetter.getCurrentProjectVersion;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.*;
import static org.hamcrest.io.FileMatchers.anExistingFile;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.io.IOException;
import java.nio.file.*;
import java.util.ArrayList;
import java.util.List;
import java.util.logging.Logger;
import java.util.stream.Stream;

import org.apache.maven.it.VerificationException;
import org.apache.maven.it.Verifier;
import org.junit.jupiter.api.*;
import org.junit.jupiter.params.ParameterizedClass;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;

import com.exasol.mavenpluginintegrationtesting.MavenIntegrationTestEnvironment;

@ParameterizedClass
@MethodSource("mavenVersions")
class TraceMojoIT
{
    private static final Logger LOG = Logger.getLogger(TraceMojoIT.class.getName());
    private static final Path BASE_TEST_DIR = Paths.get("src/test/resources").toAbsolutePath();
    private static final String CURRENT_PLUGIN_VERSION = getCurrentProjectVersion();
    private static final String OFT_GOAL = "org.itsallcode:openfasttrace-maven-plugin:" + CURRENT_PLUGIN_VERSION
            + ":trace";
    private static final Path CURRENT_PLUGIN_JAR = Path
            .of("target", "openfasttrace-maven-plugin-" + CURRENT_PLUGIN_VERSION + ".jar")
            .toAbsolutePath();
    private static final Path CURRENT_PLUGIN_POM = Path.of("pom.xml").toAbsolutePath();
    private static final Path PROJECT_WITH_MULTIPLE_LANGUAGES = BASE_TEST_DIR
            .resolve("project-with-multiple-languages");
    private static final Path PROJECT_WITH_SUB_MODULE = BASE_TEST_DIR.resolve("project-with-sub-module");
    private static final Path PROJECT_WITH_NESTED_SUB_MODULE = BASE_TEST_DIR.resolve("project-with-nested-sub-module");
    private static final Path EMPTY_PROJECT = BASE_TEST_DIR.resolve("empty-project");
    private static final Path SIMPLE_PROJECT = BASE_TEST_DIR.resolve("simple-project");
    private static final Path PROJECT_WITH_PLUGINS = BASE_TEST_DIR.resolve("project-with-plugins");
    private static final Path PROJECT_WITH_TAGS = BASE_TEST_DIR.resolve("project-with-tags");
    private static final Path TRACING_DEFECTS = BASE_TEST_DIR.resolve("project-with-tracing-defects");
    private static final Path TRACING_DEFECTS_FAIL_BUILD = BASE_TEST_DIR
            .resolve("project-with-tracing-defects-fail-build");
    private static final Path HTML_REPORT_PROJECT = BASE_TEST_DIR
            .resolve("html-report");
    public static final Path PARTIAL_ARTIFACT_COVERAGE_PROJECT = BASE_TEST_DIR
            .resolve("project-with-partial-artifact-coverage");
    private static final Path PROJECT_WITH_STATUSES = BASE_TEST_DIR.resolve("project-with-statuses");
    private static final String MAVEN_3_9_11_SHA256 = "0d7125e8c91097b36edb990ea5934e6c68b4440eef4ea96510a0f6815e7eeadb";
    private static final String MAVEN_3_9_16_SHA256 = "5af3b743dd8b876b5c45da33b676251e5f1687712644abb4ee519ca56e1d89ce";
    private static final String MAVEN_3_10_2_SHA256 = "7d69999d218e025cf1c14691ba748a09706e47999bd505009403cef9d757c2df";
    private static final String MAVEN_4_0_0_RC_7_SHA256 = "6ef648cbd5d06c4669fb43256b2fd03954019d97ab4f42fdfaa0a2d46ede9f2e";
    private final String mavenVersion;
    private MavenIntegrationTestEnvironment mvnITEnv;

    TraceMojoIT(final String mavenVersion)
    {
        this.mavenVersion = mavenVersion;
    }

    static Stream<String> mavenVersions()
    {
        return Stream.of(
                // Fedora 45's default Maven version.
                "3.9.11",
                "3.9.16",
                "3.10.2",
                "4.0.0-rc-7");
    }

    @BeforeEach
    void setUpMavenEnvironment(final TestInfo testInfo)
    {
        mvnITEnv = MavenIntegrationTestEnvironment.builder()
                .mavenVersion(mavenVersion, mavenSha256(mavenVersion))
                .build();
        mvnITEnv.installPlugin(CURRENT_PLUGIN_JAR.toFile(), CURRENT_PLUGIN_POM.toFile());
        LOG.info(() -> "Running integration test '" + testInfo.getDisplayName() + "' with Maven " + mavenVersion);
    }

    private static String mavenSha256(final String version)
    {
        return switch (version)
        {
            case "3.9.11" -> MAVEN_3_9_11_SHA256;
            case "3.9.16" -> MAVEN_3_9_16_SHA256;
            case "3.10.2" -> MAVEN_3_10_2_SHA256;
            case "4.0.0-rc-7" -> MAVEN_4_0_0_RC_7_SHA256;
            default -> throw new IllegalArgumentException("No SHA-256 configured for Maven " + version);
        };
    }

    private Verifier getVerifier(final Path projectDirectory)
    {
        final Verifier verifier = mvnITEnv.getVerifier(projectDirectory);
        setCliOptions(verifier, List.of());
        return verifier;
    }

    private void setCliOptions(final Verifier verifier, final List<String> options)
    {
        final List<String> cliOptions = new ArrayList<>(options);
        if (mavenVersion.startsWith("4."))
        {
            // Without --raw-streams, Maven 4 can log "Unable to close context"
            // when the verifier closes the CLI context: LoggingOutputStream
            // tries to flush a null output stream.
            cliOptions.add("--raw-streams");
        }
        verifier.setCliOptions(cliOptions);
    }

    @Test
    void testTracingWithMultipleLanguages() throws Exception
    {
        final Verifier verifier = getVerifier(PROJECT_WITH_MULTIPLE_LANGUAGES);
        setCliOptions(verifier, List.of("-pl ."));
        verifier.executeGoals(List.of("generate-sources", "generate-test-sources", OFT_GOAL));
        verifier.verifyErrorFreeLog();
        assertThat(fileContent(PROJECT_WITH_MULTIPLE_LANGUAGES.resolve("target/tracing-report.txt")),
                equalTo("ok - 8 total\n"));
    }

    @Test
    void testTracingWithSubModule() throws Exception
    {
        final Verifier verifier = getVerifier(PROJECT_WITH_SUB_MODULE);
        setCliOptions(verifier, List.of("--non-recursive"));
        verifier.executeGoal(OFT_GOAL);
        verifier.verifyErrorFreeLog();
        assertThat(fileContent(PROJECT_WITH_SUB_MODULE.resolve("target/tracing-report.txt")),
                equalTo("ok - 3 total\n"));
    }

    @Test
    void testTracingWithNestedSubModule() throws Exception
    {
        final Verifier verifier = getVerifier(PROJECT_WITH_NESTED_SUB_MODULE);
        setCliOptions(verifier, List.of("--non-recursive")); // only check root project
        verifier.executeGoal(OFT_GOAL);
        verifier.verifyErrorFreeLog();
        assertThat(fileContent(PROJECT_WITH_NESTED_SUB_MODULE.resolve("target/tracing-report.txt")),
                equalTo("ok - 3 total\n"));
    }

    @Test
    void testTracingParallel() throws Exception
    {
        final Verifier verifier = getVerifier(PROJECT_WITH_NESTED_SUB_MODULE);
        setCliOptions(verifier, List.of("--non-recursive", "-T 2"));
        verifier.executeGoal(OFT_GOAL);
        verifier.verifyErrorFreeLog();
        assertThat(fileContent(PROJECT_WITH_NESTED_SUB_MODULE.resolve("target/tracing-report.txt")),
                equalTo("ok - 3 total\n"));
    }

    static void assertFileContent(final Path file, final String... lines) throws IOException
    {
        final String fileContent = fileContent(file);
        for (final String line : lines)
        {
            assertThat(fileContent, containsString(line));
        }
    }

    static String fileContent(final Path file) throws IOException
    {
        Assertions.assertTrue(Files.exists(file), "File does not exist: " + file);
        return Files.readString(file);
    }

    @Test
    void testEmptyProject() throws Exception
    {
        runTracingMojo(EMPTY_PROJECT);
        assertFileContent(EMPTY_PROJECT.resolve("target/tracing-report.txt"), "ok - 0 total");
    }

    @Test
    void testTracingSuccessful() throws Exception
    {
        runTracingMojo(SIMPLE_PROJECT);

        assertThat(fileContent(SIMPLE_PROJECT.resolve("target/reports/tracing-report.txt")),
                equalTo("ok - 3 total\n"));
    }

    @Test
    void testTracingWithPlugins() throws Exception
    {
        runTracingMojo(PROJECT_WITH_PLUGINS);

        assertThat(fileContent(PROJECT_WITH_PLUGINS.resolve("target/reports/tracing-report.txt")),
                equalTo("ok - 6 total\n"));
    }

    @Test
    void testTracingFindsDefects() throws Exception
    {
        runTracingMojo(TRACING_DEFECTS);

        assertThat(fileContent(TRACING_DEFECTS.resolve("target/tracing-report.txt")),
                containsString("not ok - 2 total, 1 direct, 0 transitive defects"));
    }

    @Test
    void testTracingSkipped() throws Exception
    {
        final Verifier verifier = getVerifier(TRACING_DEFECTS);
        verifier.addCliOption("-Dopenfasttrace.skip=true");
        verifier.executeGoal(OFT_GOAL);
        verifier.verifyErrorFreeLog();

        assertAll(
                () -> verifier.verifyTextInLog(
                        "Skipping OFT tracing because property 'openfasttrace.skip' was set to 'true'."),
                () -> assertThat(TRACING_DEFECTS.resolve("target/tracing-report.txt").toFile(),
                        not(anExistingFile())));
    }

    @Test
    void testTracingFindsDefectsFailBuild()
    {
        final VerificationException exception = assertThrows(VerificationException.class,
                () -> runTracingMojo(TRACING_DEFECTS_FAIL_BUILD));
        assertAll(() -> assertThat(exception.getMessage(), containsString("Tracing found 1 defects out of 2 items")),
                () -> assertThat(exception.getMessage(), not(containsString("Unable to close context"))),
                        () -> assertThat(fileContent(TRACING_DEFECTS_FAIL_BUILD.resolve("target/tracing-report.txt")),
                        containsString("not ok - 2 total, 1 direct, 0 transitive defects")));
    }

    @Test
    void testHtmlReport() throws Exception
    {
        runTracingMojo(HTML_REPORT_PROJECT);

        final String content = fileContent(HTML_REPORT_PROJECT.resolve("target/tracing-report.html"));
        assertAll(() -> assertThat(content, containsString("<span class=\"green\">&check;</span> 3 total")),
                () -> assertThat(content, containsString("<details>")));
    }

    @Test
    void testHtmlReportWithExpandedDetails() throws Exception
    {
        final Verifier verifier = getVerifier(HTML_REPORT_PROJECT);
        verifier.addCliOption("-Dopenfasttrace.detailsSectionDisplay=EXPAND");
        verifier.executeGoal(OFT_GOAL);
        verifier.verifyErrorFreeLog();

        assertThat(fileContent(HTML_REPORT_PROJECT.resolve("target/tracing-report.html")),
                containsString("<details open>"));
    }

    @Test
    void testTracingSelectedArtifactTypes() throws Exception
    {
        final Verifier verifier = getVerifier(PARTIAL_ARTIFACT_COVERAGE_PROJECT);
        verifier.addCliOption("-Dopenfasttrace.artifactTypes=one,two");
        verifier.executeGoal(OFT_GOAL);
        verifier.verifyErrorFreeLog();
        assertThat(fileContent(PARTIAL_ARTIFACT_COVERAGE_PROJECT.resolve("target/tracing-report.txt")),
                equalTo("ok - 2 total\n"));
    }

    @ParameterizedTest(name = "wanted tags {0} finds {1} items")
    @CsvSource(delimiter = ';', nullValues = "NULL", value =
    { "NULL; 3", "tagA; 1", "tagB; 1", "tagA,tagB; 2", "tagA,tagB,_; 3", "tagC; 0", "_,tagA; 2",
            // This should find 1 item but finds 3 due to a bug in OFT:
            // https://github.com/itsallcode/openfasttrace/issues/432
            "_; 3" })
    void testTracingSelectedTags(final String tags, final int expectedItemCount) throws Exception
    {
        final Verifier verifier = getVerifier(PROJECT_WITH_TAGS);
        verifier.addCliOption("-Dopenfasttrace.failBuild=false");
        if (tags != null)
        {
            verifier.addCliOption("-Dopenfasttrace.tags=" + tags);
        }
        verifier.executeGoal(OFT_GOAL);
        verifier.verifyErrorFreeLog();
        final String expectedResult;
        if (expectedItemCount > 0)
        {
            expectedResult = "not ok - %1$d total, %1$d direct, 0 transitive defects".formatted(expectedItemCount);
        }
        else
        {
            expectedResult = "ok - 0 total";
        }
        assertThat(fileContent(PROJECT_WITH_TAGS.resolve("target/tracing-report.txt")),
                containsString(expectedResult));
    }

    @ParameterizedTest(name = "wanted statuses {0} finds {1} items")
    @CsvSource(delimiter = ';', nullValues = "NULL", value =
    { "NULL; 2", "APPROVED; 2", "PROPOSED; 1", "APPROVED,PROPOSED; 3", "DRAFT; 0" })
    void testTracingSelectedStatuses(final String statuses, final int expectedItemCount) throws Exception
    {
        final Verifier verifier = getVerifier(PROJECT_WITH_STATUSES);
        verifier.addCliOption("-Dopenfasttrace.failBuild=false");
        if (statuses != null)
        {
            verifier.addCliOption("-Dopenfasttrace.statuses=" + statuses);
        }
        verifier.executeGoal(OFT_GOAL);
        verifier.verifyErrorFreeLog();
        final String expectedResult;
        if (expectedItemCount > 0)
        {
            expectedResult = "not ok - %1$d total".formatted(expectedItemCount);
        }
        else
        {
            expectedResult = "ok - 0 total";
        }
        assertThat(fileContent(PROJECT_WITH_STATUSES.resolve("target/tracing-report.txt")),
                containsString(expectedResult));
    }

    private void runTracingMojo(final Path projectDir) throws Exception
    {
        LOG.info("Running tracing in " + projectDir + "...");
        final Verifier verifier = getVerifier(projectDir);
        verifier.executeGoal(OFT_GOAL);
        verifier.verifyErrorFreeLog();
    }
}
