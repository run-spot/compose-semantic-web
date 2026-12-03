package run.thespot.semantic.compiler

import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsModifier
import androidx.compose.ui.semantics.SemanticsProperties
import org.jetbrains.kotlin.cli.common.ExitCode
import org.jetbrains.kotlin.cli.common.arguments.K2JVMCompilerArguments
import org.jetbrains.kotlin.cli.common.messages.MessageRenderer
import org.jetbrains.kotlin.cli.common.messages.PrintingMessageCollector
import org.jetbrains.kotlin.cli.jvm.K2JVMCompiler
import org.jetbrains.kotlin.compiler.plugin.CliOptionProcessingException
import org.jetbrains.kotlin.compiler.plugin.ExperimentalCompilerApi
import org.jetbrains.kotlin.config.CompilerConfiguration
import org.jetbrains.kotlin.config.Services
import run.thespot.semantic.core.HtmlSemanticPropertyKey
import run.thespot.semantic.core.HtmlSemanticSpec
import run.thespot.semantic.core.HtmlTag
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.PrintStream
import java.net.URLClassLoader
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.Path
import kotlin.io.path.createTempDirectory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SemanticCompilerPluginTest {

    @Test
    fun stableKeyGeneratorIsDeterministicAndSanitizesPrefixes() {
        val keyA = SemanticStableKeyGenerator.generate(
            prefix = "hero",
            filePath = "src/commonMain/kotlin/Home.kt",
            fqName = "com.example.HeroTitle",
            startOffset = 42,
        )
        val keyB = SemanticStableKeyGenerator.generate(
            prefix = "hero",
            filePath = "src/commonMain/kotlin/Home.kt",
            fqName = "com.example.HeroTitle",
            startOffset = 42,
        )
        assertEquals(keyA, keyB)
        assertTrue(keyA.matches(Regex("^hero_[0-9a-f]{8}$")), "Unexpected key format: $keyA")

        // Windows and Unix separators normalize identically.
        val windowsPathKey = SemanticStableKeyGenerator.generate(
            prefix = "hero",
            filePath = "src\\commonMain\\kotlin\\Home.kt",
            fqName = "com.example.HeroTitle",
            startOffset = 42,
        )
        assertEquals(keyA, windowsPathKey)

        // Different offsets, fqNames, or files yield distinct keys.
        assertNotEquals(
            keyA,
            SemanticStableKeyGenerator.generate(
                prefix = "hero",
                filePath = "src/commonMain/kotlin/Home.kt",
                fqName = "com.example.HeroTitle",
                startOffset = 43,
            ),
        )
        assertNotEquals(
            keyA,
            SemanticStableKeyGenerator.generate(
                prefix = "hero",
                filePath = "src/commonMain/kotlin/Home.kt",
                fqName = "com.example.OtherTitle",
                startOffset = 42,
            ),
        )
        assertNotEquals(
            keyA,
            SemanticStableKeyGenerator.generate(
                prefix = "hero",
                filePath = "src/commonMain/kotlin/About.kt",
                fqName = "com.example.HeroTitle",
                startOffset = 42,
            ),
        )

        // Blank or non-identifier prefix falls back to "auto".
        val defaultPrefixKey = SemanticStableKeyGenerator.generate(
            prefix = "   ",
            filePath = "Home.kt",
            fqName = "com.example.Title",
            startOffset = 10,
        )
        assertTrue(defaultPrefixKey.startsWith("auto_"), "Expected auto_ prefix, got $defaultPrefixKey")

        val sanitizedPrefixKey = SemanticStableKeyGenerator.generate(
            prefix = " Hero Title! ",
            filePath = "Home.kt",
            fqName = "com.example.Title",
            startOffset = 10,
        )
        assertTrue(
            sanitizedPrefixKey.startsWith("Hero_Title_"),
            "Expected sanitized prefix, got $sanitizedPrefixKey",
        )
    }

    @OptIn(ExperimentalCompilerApi::class, CompilerConfiguration.Internals::class)
    @Test
    fun commandLineProcessorParsesBooleanOptionsAndRejectsInvalidValues() {
        val processor = SemanticCommandLineProcessor()
        assertEquals("run.thespot.compose.semantic.compiler", processor.pluginId)

        val config = CompilerConfiguration()
        processor.processOption(SemanticCommandLineProcessor.OPTION_ENABLED, "false", config)
        processor.processOption(SemanticCommandLineProcessor.OPTION_AUTO_TAG_STANDARD, "false", config)

        assertFalse(config.get(SemanticCommandLineProcessor.KEY_ENABLED, true))
        assertFalse(config.get(SemanticCommandLineProcessor.KEY_AUTO_TAG_STANDARD, true))

        assertFailsWith<CliOptionProcessingException> {
            processor.processOption(SemanticCommandLineProcessor.OPTION_ENABLED, "maybe", config)
        }
    }

    @Test
    fun k2CompilationInjectsHtmlSemanticAutoAndPreventsDoubleTagging() {
        val source = """
            package test.sample

            import androidx.compose.ui.Modifier
            import androidx.compose.ui.semantics.contentDescription
            import androidx.compose.ui.semantics.semantics
            import run.thespot.semantic.core.AutoHtmlSemantic
            import run.thespot.semantic.core.HtmlTag
            import run.thespot.semantic.core.htmlSemantic
            import run.thespot.semantic.core.htmlSemanticAuto
            import run.thespot.semantic.core.htmlSemanticInput

            @AutoHtmlSemantic(tag = HtmlTag.H1, role = "heading", keyPrefix = "hero")
            fun HeroHeading(title: String, modifier: Modifier = Modifier): Modifier = modifier

            @AutoHtmlSemantic(tag = HtmlTag.Button)
            fun ActionButton(modifier: Modifier = Modifier): Modifier = modifier

            class Harness {
                fun omittedModifier(): Modifier = HeroHeading("Welcome")

                fun chainedModifier(): Modifier = ActionButton(
                    modifier = Modifier.semantics { contentDescription = "Submit form" },
                )

                fun alreadyTaggedWithHtmlSemantic(): Modifier = HeroHeading(
                    title = "Override",
                    modifier = Modifier.htmlSemantic(
                        tag = HtmlTag.H2,
                        text = "Manual",
                        key = "manual_heading",
                    ),
                )

                fun alreadyTaggedWithAuto(): Modifier = HeroHeading(
                    title = "Auto",
                    modifier = Modifier.htmlSemanticAuto(
                        tag = HtmlTag.H3,
                        stableKey = "pre_tagged",
                    ),
                )

                fun alreadyTaggedWithInput(): Modifier = ActionButton(
                    modifier = Modifier.htmlSemanticInput(
                        value = "hello",
                        onValueChange = {},
                        key = "input_key",
                    ),
                )
            }
        """.trimIndent()

        withCompiledClasses(mapOf("Sample.kt" to source)) { classLoader ->
            val harnessClass = classLoader.loadClass("test.sample.Harness")
            val harness = harnessClass.getDeclaredConstructor().newInstance()

            // 1. Omitted modifier receives Modifier companion wrapped in htmlSemanticAuto.
            val omittedModifier = harnessClass.getMethod("omittedModifier").invoke(harness) as Modifier
            val omittedSpecs = omittedModifier.extractSemanticSpecs()
            assertEquals(1, omittedSpecs.size, "Expected single injected HtmlSemanticSpec")
            val heroSpec = omittedSpecs.single()
            assertEquals(HtmlTag.H1, heroSpec.tag)
            assertEquals("heading", heroSpec.role)
            val heroKey = assertNotNull(heroSpec.key)
            assertTrue(heroKey.matches(Regex("^hero_[0-9a-f]{8}$")), "Unexpected key: $heroKey")

            // 2. Existing modifier chain is preserved and wrapped with htmlSemanticAuto.
            val chainedModifier = harnessClass.getMethod("chainedModifier").invoke(harness) as Modifier
            val chainedSpecs = chainedModifier.extractSemanticSpecs()
            assertEquals(1, chainedSpecs.size, "Expected single injected HtmlSemanticSpec on chained modifier")
            val buttonSpec = chainedSpecs.single()
            assertEquals(HtmlTag.Button, buttonSpec.tag)
            assertNull(buttonSpec.role)
            val buttonKey = assertNotNull(buttonSpec.key)
            assertTrue(buttonKey.matches(Regex("^auto_[0-9a-f]{8}$")), "Unexpected key: $buttonKey")
            assertEquals(listOf("Submit form"), chainedModifier.extractContentDescriptions())

            // 3. Existing htmlSemantic call is not double-tagged.
            val manualModifier = harnessClass.getMethod("alreadyTaggedWithHtmlSemantic").invoke(harness) as Modifier
            val manualSpecs = manualModifier.extractSemanticSpecs()
            assertEquals(1, manualSpecs.size, "Manual htmlSemantic must not be double-tagged")
            assertEquals(HtmlTag.H2, manualSpecs.single().tag)
            assertEquals("Manual", manualSpecs.single().text)
            assertEquals("manual_heading", manualSpecs.single().key)

            // 4. Existing htmlSemanticAuto call is not double-tagged.
            val autoModifier = harnessClass.getMethod("alreadyTaggedWithAuto").invoke(harness) as Modifier
            val autoSpecs = autoModifier.extractSemanticSpecs()
            assertEquals(1, autoSpecs.size, "Pre-existing htmlSemanticAuto must not be double-tagged")
            assertEquals(HtmlTag.H3, autoSpecs.single().tag)
            assertEquals("pre_tagged", autoSpecs.single().key)

            // 5. Existing htmlSemanticInput call is not double-tagged.
            val inputModifier = harnessClass.getMethod("alreadyTaggedWithInput").invoke(harness) as Modifier
            val inputSpecs = inputModifier.extractSemanticSpecs()
            assertEquals(1, inputSpecs.size, "Pre-existing htmlSemanticInput must not be double-tagged")
            assertEquals(HtmlTag.Input, inputSpecs.single().tag)
            assertEquals("input_key", inputSpecs.single().key)
        }
    }

    @Test
    fun k2CompilationAutoTagsStandardComposeUiAndRespectsCliOptions() {
        val standardStubs = """
            package androidx.compose.foundation.text

            import androidx.compose.ui.Modifier

            fun BasicText(text: String, modifier: Modifier = Modifier): Modifier = modifier

            fun BasicTextField(value: String, modifier: Modifier = Modifier): Modifier = modifier
        """.trimIndent()

        val imageStub = """
            package androidx.compose.foundation

            import androidx.compose.ui.Modifier

            fun Image(contentDescription: String?, modifier: Modifier = Modifier): Modifier = modifier
        """.trimIndent()

        val consumer = """
            package test.standard

            import androidx.compose.foundation.Image
            import androidx.compose.foundation.text.BasicText
            import androidx.compose.foundation.text.BasicTextField
            import androidx.compose.ui.Modifier
            import run.thespot.semantic.core.AutoHtmlSemantic
            import run.thespot.semantic.core.HtmlTag

            @AutoHtmlSemantic(tag = HtmlTag.Section, keyPrefix = "sec")
            fun AnnotatedSection(modifier: Modifier = Modifier): Modifier = modifier

            class StandardHarness {
                fun literalText(): Modifier = BasicText("Hello semantic web")

                fun dynamicText(label: String): Modifier = BasicText(text = label)

                fun textField(): Modifier = BasicTextField(value = "query")

                fun image(): Modifier = Image(contentDescription = "Logo")

                fun annotated(): Modifier = AnnotatedSection()
            }
        """.trimIndent()

        val sources = mapOf(
            "BasicTextStub.kt" to standardStubs,
            "ImageStub.kt" to imageStub,
            "StandardConsumer.kt" to consumer,
        )

        // Default options: both @AutoHtmlSemantic and standard Compose UI composables are tagged.
        withCompiledClasses(sources) { classLoader ->
            val harnessClass = classLoader.loadClass("test.standard.StandardHarness")
            val harness = harnessClass.getDeclaredConstructor().newInstance()

            val literalSpec = (harnessClass.getMethod("literalText").invoke(harness) as Modifier)
                .extractSemanticSpecs()
                .single()
            assertEquals(HtmlTag.P, literalSpec.tag)
            assertEquals("Hello semantic web", literalSpec.text)
            assertTrue(assertNotNull(literalSpec.key).startsWith("auto_"))

            val dynamicSpec = (harnessClass.getMethod("dynamicText", String::class.java)
                .invoke(harness, "Dynamic paragraph") as Modifier)
                .extractSemanticSpecs()
                .single()
            assertEquals(HtmlTag.P, dynamicSpec.tag)
            assertEquals("Dynamic paragraph", dynamicSpec.text)
            assertTrue(assertNotNull(dynamicSpec.key).startsWith("auto_"))

            val fieldSpec = (harnessClass.getMethod("textField").invoke(harness) as Modifier)
                .extractSemanticSpecs()
                .single()
            assertEquals(HtmlTag.Input, fieldSpec.tag)
            assertTrue(assertNotNull(fieldSpec.key).startsWith("auto_"))

            val imageSpec = (harnessClass.getMethod("image").invoke(harness) as Modifier)
                .extractSemanticSpecs()
                .single()
            assertEquals(HtmlTag.Img, imageSpec.tag)
            assertTrue(assertNotNull(imageSpec.key).startsWith("auto_"))

            val sectionSpec = (harnessClass.getMethod("annotated").invoke(harness) as Modifier)
                .extractSemanticSpecs()
                .single()
            assertEquals(HtmlTag.Section, sectionSpec.tag)
            assertTrue(assertNotNull(sectionSpec.key).startsWith("sec_"))
        }

        // autoTagStandard=false: standard composables are skipped, @AutoHtmlSemantic stays active.
        withCompiledClasses(sources, pluginOptions = listOf("autoTagStandard=false")) { classLoader ->
            val harnessClass = classLoader.loadClass("test.standard.StandardHarness")
            val harness = harnessClass.getDeclaredConstructor().newInstance()

            assertTrue((harnessClass.getMethod("literalText").invoke(harness) as Modifier).extractSemanticSpecs().isEmpty())
            assertTrue((harnessClass.getMethod("textField").invoke(harness) as Modifier).extractSemanticSpecs().isEmpty())
            assertTrue((harnessClass.getMethod("image").invoke(harness) as Modifier).extractSemanticSpecs().isEmpty())

            val sectionSpecs = (harnessClass.getMethod("annotated").invoke(harness) as Modifier).extractSemanticSpecs()
            assertEquals(1, sectionSpecs.size)
            assertEquals(HtmlTag.Section, sectionSpecs.single().tag)
        }

        // enabled=false: all rewriting is disabled.
        withCompiledClasses(sources, pluginOptions = listOf("enabled=false")) { classLoader ->
            val harnessClass = classLoader.loadClass("test.standard.StandardHarness")
            val harness = harnessClass.getDeclaredConstructor().newInstance()

            assertTrue((harnessClass.getMethod("literalText").invoke(harness) as Modifier).extractSemanticSpecs().isEmpty())
            assertTrue((harnessClass.getMethod("annotated").invoke(harness) as Modifier).extractSemanticSpecs().isEmpty())
        }
    }

    @Test
    fun repeatedK2CompilationsProduceIdenticalStableKeys() {
        val tempRoot = createTempDirectory("semantic-compiler-determinism")
        try {
            val sourceFile = tempRoot.resolve("Deterministic.kt").toFile()
            sourceFile.writeText(
                """
                package test.det

                import androidx.compose.ui.Modifier
                import run.thespot.semantic.core.AutoHtmlSemantic
                import run.thespot.semantic.core.HtmlTag

                @AutoHtmlSemantic(tag = HtmlTag.Article, keyPrefix = "card")
                fun Card(modifier: Modifier = Modifier): Modifier = modifier

                class DetHarness {
                    fun first(): Modifier = Card()
                    fun second(): Modifier = Card()
                }
                """.trimIndent(),
            )

            val out1 = tempRoot.resolve("out1").toFile().apply { mkdirs() }
            val out2 = tempRoot.resolve("out2").toFile().apply { mkdirs() }

            compileFiles(listOf(sourceFile), out1, emptyList())
            compileFiles(listOf(sourceFile), out2, emptyList())

            val keysRun1 = readDetKeys(out1)
            val keysRun2 = readDetKeys(out2)

            assertEquals(keysRun1, keysRun2)
            assertNotEquals(keysRun1.first, keysRun1.second)
        } finally {
            tempRoot.toFile().deleteRecursively()
        }
    }

    private fun readDetKeys(classesDir: File): Pair<String, String> {
        URLClassLoader(arrayOf(classesDir.toURI().toURL()), this::class.java.classLoader).use { loader ->
            val cls = loader.loadClass("test.det.DetHarness")
            val instance = cls.getDeclaredConstructor().newInstance()
            val firstKey = (cls.getMethod("first").invoke(instance) as Modifier)
                .extractSemanticSpecs()
                .single()
                .key
            val secondKey = (cls.getMethod("second").invoke(instance) as Modifier)
                .extractSemanticSpecs()
                .single()
                .key
            return assertNotNull(firstKey) to assertNotNull(secondKey)
        }
    }

    private fun withCompiledClasses(
        sources: Map<String, String>,
        pluginOptions: List<String> = emptyList(),
        block: (ClassLoader) -> Unit,
    ) {
        val tempDir: Path = createTempDirectory("semantic-compiler-test")
        try {
            val srcDir = tempDir.resolve("src").toFile().apply { mkdirs() }
            val outDir = tempDir.resolve("out").toFile().apply { mkdirs() }
            val sourceFiles = sources.map { (name, content) ->
                File(srcDir, name).apply {
                    parentFile?.mkdirs()
                    writeText(content)
                }
            }

            compileFiles(sourceFiles, outDir, pluginOptions)

            URLClassLoader(arrayOf(outDir.toURI().toURL()), this::class.java.classLoader).use { loader ->
                block(loader)
            }
        } finally {
            tempDir.toFile().deleteRecursively()
        }
    }

    private fun compileFiles(
        sourceFiles: List<File>,
        outputDir: File,
        pluginOptions: List<String>,
    ) {
        val logBuffer = ByteArrayOutputStream()
        val collector = PrintingMessageCollector(
            PrintStream(logBuffer, true, StandardCharsets.UTF_8),
            MessageRenderer.PLAIN_FULL_PATHS,
            false,
        )

        val arguments = K2JVMCompilerArguments().apply {
            destination = outputDir.absolutePath
            classpath = resolveCompilationClasspath()
            jvmTarget = "17"
            noStdlib = true
            noReflect = true
            pluginClasspaths = resolvePluginClasspaths()
            this.pluginOptions = pluginOptions
                .map { "plugin:${SemanticCommandLineProcessor.PLUGIN_ID}:$it" }
                .toTypedArray()
            freeArgs = sourceFiles.map { it.absolutePath }
        }

        val exitCode = K2JVMCompiler().exec(collector, Services.EMPTY, arguments)
        val output = logBuffer.toString(StandardCharsets.UTF_8)
        assertEquals(
            ExitCode.OK,
            exitCode,
            "K2JVMCompiler failed with exitCode=$exitCode.\nCompiler output:\n$output",
        )
    }

    private fun resolvePluginClasspaths(): Array<String> {
        val configuredJar = System.getProperty("semantic.compiler.plugin.jar")
        if (!configuredJar.isNullOrBlank() && File(configuredJar).isFile) {
            return arrayOf(configuredJar)
        }

        val paths = linkedSetOf<String>()
        val classesLocation = SemanticCompilerPluginRegistrar::class.java.protectionDomain.codeSource?.location
        if (classesLocation != null) {
            paths += File(classesLocation.toURI()).absolutePath
        }

        val servicePath = "META-INF/services/org.jetbrains.kotlin.compiler.plugin.CompilerPluginRegistrar"
        val serviceUrl = SemanticCompilerPluginRegistrar::class.java.classLoader.getResource(servicePath)
        if (serviceUrl != null && serviceUrl.protocol == "file") {
            val serviceFile = File(serviceUrl.toURI())
            val resourcesRoot = serviceFile.parentFile?.parentFile?.parentFile
            if (resourcesRoot != null && resourcesRoot.exists()) {
                paths += resourcesRoot.absolutePath
            }
        }

        check(paths.isNotEmpty()) { "Could not resolve semantic-compiler-plugin classpath for K2JVMCompiler." }
        return paths.toTypedArray()
    }

    private fun resolveCompilationClasspath(): String {
        val rawClasspath = System.getProperty("java.class.path").orEmpty()
        return rawClasspath
            .split(File.pathSeparator)
            .filter { entry ->
                entry.isNotBlank() &&
                    !entry.contains("kotlin-compiler-embeddable") &&
                    Files.exists(Path.of(entry))
            }
            .joinToString(File.pathSeparator)
    }

    private fun Modifier.extractSemanticSpecs(): List<HtmlSemanticSpec> =
        foldIn(mutableListOf()) { acc, element ->
            if (element is SemanticsModifier) {
                element.semanticsConfiguration
                    .getOrElseNullable(HtmlSemanticPropertyKey) { null }
                    ?.let(acc::add)
            }
            acc
        }

    private fun Modifier.extractContentDescriptions(): List<String> =
        foldIn(mutableListOf()) { acc, element ->
            if (element is SemanticsModifier) {
                element.semanticsConfiguration
                    .getOrElseNullable(SemanticsProperties.ContentDescription) { null }
                    ?.let(acc::addAll)
            }
            acc
        }
}
