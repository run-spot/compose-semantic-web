package run.thespot.semantic.compiler

import org.jetbrains.kotlin.backend.common.extensions.IrGenerationExtension
import org.jetbrains.kotlin.compiler.plugin.CompilerPluginRegistrar
import org.jetbrains.kotlin.compiler.plugin.ExperimentalCompilerApi
import org.jetbrains.kotlin.config.CompilerConfiguration

/**
 * K2 compiler plugin registrar that installs [SemanticIrGenerationExtension] when enabled.
 */
@OptIn(ExperimentalCompilerApi::class)
class SemanticCompilerPluginRegistrar : CompilerPluginRegistrar() {
    override val pluginId: String = SemanticCommandLineProcessor.PLUGIN_ID

    override val supportsK2: Boolean = true

    override fun ExtensionStorage.registerExtensions(configuration: CompilerConfiguration) {
        val enabled = configuration.get(SemanticCommandLineProcessor.KEY_ENABLED, true)
        if (!enabled) return

        val autoTagStandard = configuration.get(
            SemanticCommandLineProcessor.KEY_AUTO_TAG_STANDARD,
            true,
        )
        IrGenerationExtension.registerExtension(
            SemanticIrGenerationExtension(autoTagStandard = autoTagStandard),
        )
    }
}
