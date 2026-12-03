package run.thespot.semantic.compiler

import org.jetbrains.kotlin.compiler.plugin.AbstractCliOption
import org.jetbrains.kotlin.compiler.plugin.CliOption
import org.jetbrains.kotlin.compiler.plugin.CliOptionProcessingException
import org.jetbrains.kotlin.compiler.plugin.CommandLineProcessor
import org.jetbrains.kotlin.compiler.plugin.ExperimentalCompilerApi
import org.jetbrains.kotlin.config.CompilerConfiguration
import org.jetbrains.kotlin.config.CompilerConfigurationKey

/**
 * CLI option processor for the `:semantic-compiler-plugin` K2 compiler plugin.
 *
 * Supported options (`-P plugin:run.thespot.compose.semantic.compiler:<name>=<value>`):
 * - `enabled` (`true` | `false`, default `true`): toggles automatic semantic HTML IR rewriting.
 * - `autoTagStandard` (`true` | `false`, default `true`): toggles automatic tagging of standard
 *   Compose UI composables (`BasicText`, `BasicTextField`, `Image`).
 */
@OptIn(ExperimentalCompilerApi::class)
class SemanticCommandLineProcessor : CommandLineProcessor {
    override val pluginId: String = PLUGIN_ID

    override val pluginOptions: Collection<AbstractCliOption> = listOf(
        OPTION_ENABLED,
        OPTION_AUTO_TAG_STANDARD,
    )

    override fun processOption(
        option: AbstractCliOption,
        value: String,
        configuration: CompilerConfiguration,
    ) {
        when (option.optionName) {
            OPTION_NAME_ENABLED -> configuration.put(
                KEY_ENABLED,
                parseBooleanOption(option.optionName, value),
            )

            OPTION_NAME_AUTO_TAG_STANDARD -> configuration.put(
                KEY_AUTO_TAG_STANDARD,
                parseBooleanOption(option.optionName, value),
            )

            else -> throw CliOptionProcessingException(
                "Unknown option '${option.optionName}' for plugin '$PLUGIN_ID'.",
            )
        }
    }

    private fun parseBooleanOption(optionName: String, rawValue: String): Boolean {
        return rawValue.trim().lowercase().toBooleanStrictOrNull()
            ?: throw CliOptionProcessingException(
                "Invalid boolean value '$rawValue' for option '$optionName' (expected 'true' or 'false').",
            )
    }

    companion object {
        /** Compiler plugin identifier used in `-P plugin:<pluginId>:<option>=<value>`. */
        const val PLUGIN_ID: String = "run.thespot.compose.semantic.compiler"

        const val OPTION_NAME_ENABLED: String = "enabled"
        const val OPTION_NAME_AUTO_TAG_STANDARD: String = "autoTagStandard"

        /** Configuration key controlling whether the IR plugin is enabled (default: `true`). */
        val KEY_ENABLED: CompilerConfigurationKey<Boolean> =
            CompilerConfigurationKey.create("$PLUGIN_ID.$OPTION_NAME_ENABLED")

        /**
         * Configuration key controlling whether standard Compose UI composables are automatically
         * tagged (default: `true`).
         */
        val KEY_AUTO_TAG_STANDARD: CompilerConfigurationKey<Boolean> =
            CompilerConfigurationKey.create("$PLUGIN_ID.$OPTION_NAME_AUTO_TAG_STANDARD")

        val OPTION_ENABLED: CliOption = CliOption(
            optionName = OPTION_NAME_ENABLED,
            valueDescription = "<true|false>",
            description = "Enable or disable automatic semantic HTML IR rewriting (default: true).",
            required = false,
            allowMultipleOccurrences = false,
        )

        val OPTION_AUTO_TAG_STANDARD: CliOption = CliOption(
            optionName = OPTION_NAME_AUTO_TAG_STANDARD,
            valueDescription = "<true|false>",
            description = "Automatically tag standard Compose UI composables such as BasicText, BasicTextField, and Image (default: true).",
            required = false,
            allowMultipleOccurrences = false,
        )
    }
}
