package run.thespot.semantic.gradle

import org.gradle.testkit.runner.GradleRunner
import org.gradle.testkit.runner.TaskOutcome
import org.junit.Rule
import org.junit.rules.TemporaryFolder
import java.io.File
import java.nio.charset.StandardCharsets
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class SemanticWebPluginTest {
    @Rule
    @JvmField
    val projectDir = TemporaryFolder()

    @Test
    fun registersTasksWithExpectedDefaultsAndDependencies() {
        writeSettings()
        writeBuildScript(
            """
            plugins {
                id("run.thespot.compose.semantic")
            }

            tasks.register("verifyWiring") {
                doLast {
                    val gen = tasks.named("generateSemanticHtml", run.thespot.semantic.gradle.GenerateSemanticHtmlTask::class.java).get()
                    val merge = tasks.named("mergeSemanticSiteIntoWasmDist").get()
                    val defaultOut = layout.buildDirectory.dir("semantic-site").get().asFile.absolutePath
                    check(gen.group == "semantic") { "Expected group 'semantic', got ${'$'}{gen.group}" }
                    check(merge.group == "semantic") { "Expected merge group 'semantic', got ${'$'}{merge.group}" }
                    check(gen.outputDirectory.get().asFile.absolutePath == defaultOut) {
                        "Expected default output ${'$'}defaultOut, got ${'$'}{gen.outputDirectory.get().asFile.absolutePath}"
                    }
                    val mergeDeps = merge.taskDependencies.getDependencies(merge).map { it.name }
                    check("generateSemanticHtml" in mergeDeps) {
                        "Expected mergeSemanticSiteIntoWasmDist to depend on generateSemanticHtml, got ${'$'}mergeDeps"
                    }
                    println("WIRING_OK")
                }
            }
            """.trimIndent(),
        )

        val result = runner("verifyWiring").build()
        assertEquals(TaskOutcome.SUCCESS, result.task(":verifyWiring")?.outcome)
        assertTrue(result.output.contains("WIRING_OK"))
    }

    @Test
    fun failsWithPropertyNameWhenProviderClassOrBaseUrlIsMissing() {
        writeSettings()
        writeBuildScript(
            """
            plugins {
                id("run.thespot.compose.semantic")
            }
            semanticWeb {
                baseUrl.set("https://example.com")
            }
            """.trimIndent(),
        )
        val missingProvider = runner("generateSemanticHtml").buildAndFail()
        assertTrue(
            missingProvider.output.contains("providerClass"),
            "Expected failure to mention providerClass:\n${missingProvider.output}",
        )

        writeBuildScript(
            """
            plugins {
                id("run.thespot.compose.semantic")
            }
            semanticWeb {
                providerClass.set("com.example.SiteProvider")
            }
            """.trimIndent(),
        )
        val missingBaseUrl = runner("generateSemanticHtml").buildAndFail()
        assertTrue(
            missingBaseUrl.output.contains("baseUrl"),
            "Expected failure to mention baseUrl:\n${missingBaseUrl.output}",
        )
    }

    @Test
    fun failsWithSiteClasspathGuidanceWhenEmptyAndNoConventionExists() {
        writeSettings()
        writeBuildScript(
            """
            plugins {
                id("run.thespot.compose.semantic")
            }
            semanticWeb {
                providerClass.set("com.example.SiteProvider")
                baseUrl.set("https://example.com")
            }
            """.trimIndent(),
        )

        val result = runner("generateSemanticHtml").buildAndFail()
        assertTrue(
            result.output.contains("siteClasspath"),
            "Expected failure to explain how to configure siteClasspath:\n${result.output}",
        )
        assertTrue(
            result.output.contains("jvmRuntimeClasspath"),
            "Expected failure to include example siteClasspath configuration:\n${result.output}",
        )
    }

    @Test
    fun runsGeneratorEndToEndAndMarksSecondExecutionUpToDate() {
        writeSettings()
        writeFakeGeneratorJavaSource()
        writeBuildScript(
            """
            plugins {
                java
                id("run.thespot.compose.semantic")
            }

            semanticWeb {
                providerClass.set("com.example.MyProvider")
                baseUrl.set("https://fixture.example")
                generatorMainClass.set("fixture.FakeSiteGenerator")
                siteClasspath.from(sourceSets["main"].runtimeClasspath)
            }
            """.trimIndent(),
        )

        val firstRun = runner("generateSemanticHtml").build()
        assertEquals(TaskOutcome.SUCCESS, firstRun.task(":generateSemanticHtml")?.outcome)

        val outDir = File(projectDir.root, "build/semantic-site")
        val indexHtml = File(outDir, "index.html")
        val sitemapXml = File(outDir, "sitemap.xml")
        val robotsTxt = File(outDir, "robots.txt")

        assertTrue(indexHtml.isFile, "Expected index.html at $indexHtml")
        assertTrue(sitemapXml.isFile, "Expected sitemap.xml at $sitemapXml")
        assertTrue(robotsTxt.isFile, "Expected robots.txt at $robotsTxt")

        val indexText = indexHtml.readText(StandardCharsets.UTF_8)
        assertTrue(indexText.contains("com.example.MyProvider"))
        assertTrue(indexText.contains("https://fixture.example"))
        assertTrue(sitemapXml.readText(StandardCharsets.UTF_8).contains("https://fixture.example"))
        assertTrue(robotsTxt.readText(StandardCharsets.UTF_8).contains("https://fixture.example/sitemap.xml"))

        val secondRun = runner("generateSemanticHtml").build()
        assertEquals(TaskOutcome.UP_TO_DATE, secondRun.task(":generateSemanticHtml")?.outcome)
    }

    @Test
    fun forwardsCustomOutputDirectoryAndLangToGeneratorArguments() {
        writeSettings()
        writeFakeGeneratorJavaSource()
        writeBuildScript(
            """
            plugins {
                java
                id("run.thespot.compose.semantic")
            }

            semanticWeb {
                providerClass.set("com.example.CustomProvider")
                baseUrl.set("https://custom.example")
                outputDirectory.set(layout.buildDirectory.dir("custom-static"))
                lang.set("ko")
                scriptSrc.set("/custom.js")
                generatorMainClass.set("fixture.FakeSiteGenerator")
                siteClasspath.from(sourceSets["main"].runtimeClasspath)
            }
            """.trimIndent(),
        )

        val result = runner("generateSemanticHtml").build()
        assertEquals(TaskOutcome.SUCCESS, result.task(":generateSemanticHtml")?.outcome)

        val customDir = File(projectDir.root, "build/custom-static")
        val argvFile = File(customDir, "argv.txt")
        assertTrue(argvFile.isFile, "Expected argv.txt in $customDir")

        val argvLines = argvFile.readLines(StandardCharsets.UTF_8)
        assertEquals(
            listOf(
                "--provider", "com.example.CustomProvider",
                "--base-url", "https://custom.example",
                "--output", customDir.canonicalPath,
                "--lang", "ko",
                "--script-src", "/custom.js",
            ),
            argvLines,
        )
    }

    @Test
    fun mergeTaskCopiesGeneratedSiteIntoConfiguredWasmDistDirectory() {
        writeSettings()
        writeFakeGeneratorJavaSource()
        writeBuildScript(
            """
            plugins {
                java
                id("run.thespot.compose.semantic")
            }

            semanticWeb {
                providerClass.set("com.example.MergeProvider")
                baseUrl.set("https://merge.example")
                generatorMainClass.set("fixture.FakeSiteGenerator")
                siteClasspath.from(sourceSets["main"].runtimeClasspath)
                wasmDistDirectory.set(layout.buildDirectory.dir("fake-wasm-dist"))
            }
            """.trimIndent(),
        )

        // Pre-populate a bundle file to verify Copy preserves existing Wasm artifacts.
        val wasmDist = File(projectDir.root, "build/fake-wasm-dist").apply { mkdirs() }
        File(wasmDist, "app.wasm").writeText("binary-placeholder", StandardCharsets.UTF_8)

        val result = runner("mergeSemanticSiteIntoWasmDist").build()
        assertEquals(TaskOutcome.SUCCESS, result.task(":generateSemanticHtml")?.outcome)
        assertEquals(TaskOutcome.SUCCESS, result.task(":mergeSemanticSiteIntoWasmDist")?.outcome)

        assertTrue(File(wasmDist, "index.html").isFile)
        assertTrue(File(wasmDist, "sitemap.xml").isFile)
        assertTrue(File(wasmDist, "robots.txt").isFile)
        assertTrue(File(wasmDist, "app.wasm").isFile, "Existing Wasm bundle files must be preserved")
    }

    private fun runner(vararg tasks: String): GradleRunner =
        GradleRunner.create()
            .withProjectDir(projectDir.root)
            .withPluginClasspath()
            .withArguments(*tasks, "--stacktrace", "--console=plain")

    private fun writeSettings() {
        File(projectDir.root, "settings.gradle.kts").writeText(
            "rootProject.name = \"fixture\"\n",
            StandardCharsets.UTF_8,
        )
    }

    private fun writeBuildScript(content: String) {
        File(projectDir.root, "build.gradle.kts").writeText(
            content + "\n",
            StandardCharsets.UTF_8,
        )
    }

    private fun writeFakeGeneratorJavaSource() {
        val srcDir = File(projectDir.root, "src/main/java/fixture").apply { mkdirs() }
        File(srcDir, "FakeSiteGenerator.java").writeText(
            """
            package fixture;

            import java.nio.charset.StandardCharsets;
            import java.nio.file.Files;
            import java.nio.file.Path;
            import java.util.Arrays;

            public final class FakeSiteGenerator {
                public static void main(String[] args) throws Exception {
                    String provider = "";
                    String baseUrl = "";
                    String output = "";
                    String lang = "";
                    for (int i = 0; i + 1 < args.length; i += 2) {
                        switch (args[i]) {
                            case "--provider": provider = args[i + 1]; break;
                            case "--base-url": baseUrl = args[i + 1]; break;
                            case "--output": output = args[i + 1]; break;
                            case "--lang": lang = args[i + 1]; break;
                            default: break;
                        }
                    }
                    Path dir = Path.of(output);
                    Files.createDirectories(dir);
                    Files.writeString(
                        dir.resolve("index.html"),
                        "<html lang=\"" + lang + "\"><body>" + provider + "|" + baseUrl + "</body></html>\n",
                        StandardCharsets.UTF_8
                    );
                    Files.writeString(
                        dir.resolve("sitemap.xml"),
                        "<urlset><url><loc>" + baseUrl + "/</loc></url></urlset>\n",
                        StandardCharsets.UTF_8
                    );
                    Files.writeString(
                        dir.resolve("robots.txt"),
                        "User-agent: *\n\nSitemap: " + baseUrl + "/sitemap.xml\n",
                        StandardCharsets.UTF_8
                    );
                    Files.write(dir.resolve("argv.txt"), Arrays.asList(args), StandardCharsets.UTF_8);
                }
            }
            """.trimIndent() + "\n",
            StandardCharsets.UTF_8,
        )
    }
}
