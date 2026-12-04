package run.thespot.semantic.compiler

import org.jetbrains.kotlin.backend.common.extensions.IrGenerationExtension
import org.jetbrains.kotlin.backend.common.extensions.IrPluginContext
import org.jetbrains.kotlin.ir.declarations.IrFile
import org.jetbrains.kotlin.ir.declarations.IrModuleFragment
import org.jetbrains.kotlin.ir.declarations.IrParameterKind
import org.jetbrains.kotlin.ir.symbols.IrClassSymbol
import org.jetbrains.kotlin.ir.symbols.IrSimpleFunctionSymbol
import org.jetbrains.kotlin.ir.types.classFqName
import org.jetbrains.kotlin.ir.util.companionObject
import org.jetbrains.kotlin.name.CallableId
import org.jetbrains.kotlin.name.ClassId
import org.jetbrains.kotlin.name.FqName
import org.jetbrains.kotlin.name.Name

/**
 * K2 IR generation extension that rewrites call sites of `@AutoHtmlSemantic`-annotated
 * composables and (optionally) standard Compose UI composables to inject
 * `Modifier.htmlSemanticAuto(...)`.
 */
class SemanticIrGenerationExtension(
    private val autoTagStandard: Boolean = true,
) : IrGenerationExtension {
    override fun generate(
        moduleFragment: IrModuleFragment,
        pluginContext: IrPluginContext,
    ) {
        for (file in moduleFragment.files) {
            val symbols = SemanticIrSymbols.resolve(pluginContext, file) ?: continue
            val transformer = SemanticIrTransformer(
                pluginContext = pluginContext,
                symbols = symbols,
                autoTagStandard = autoTagStandard,
            )
            transformer.visitFile(file)
        }
    }
}

/**
 * Resolved IR symbols from `:semantic-core` and Compose UI required for call-site rewriting.
 */
internal data class SemanticIrSymbols(
    val htmlTagClass: IrClassSymbol,
    val modifierCompanionClass: IrClassSymbol,
    val htmlSemanticAuto: IrSimpleFunctionSymbol,
) {
    companion object {
        private val CORE_PACKAGE_FQ_NAME = FqName("run.thespot.semantic.core")
        private val COMPOSE_UI_PACKAGE_FQ_NAME = FqName("androidx.compose.ui")

        internal val MODIFIER_FQ_NAME = FqName("androidx.compose.ui.Modifier")

        private val HTML_TAG_CLASS_ID = ClassId(CORE_PACKAGE_FQ_NAME, Name.identifier("HtmlTag"))
        private val MODIFIER_CLASS_ID = ClassId(COMPOSE_UI_PACKAGE_FQ_NAME, Name.identifier("Modifier"))
        private val MODIFIER_COMPANION_CLASS_ID = ClassId(
            COMPOSE_UI_PACKAGE_FQ_NAME,
            FqName("Modifier.Companion"),
            isLocal = false,
        )
        private val HTML_SEMANTIC_AUTO_CALLABLE_ID = CallableId(
            CORE_PACKAGE_FQ_NAME,
            Name.identifier("htmlSemanticAuto"),
        )

        fun resolve(pluginContext: IrPluginContext, file: IrFile): SemanticIrSymbols? {
            val finder = pluginContext.finderForSource(file)

            val htmlTagClass = finder.findClass(HTML_TAG_CLASS_ID) ?: return null
            val modifierClass = finder.findClass(MODIFIER_CLASS_ID) ?: return null
            val modifierCompanionClass = modifierClass.owner.companionObject()?.symbol
                ?: finder.findClass(MODIFIER_COMPANION_CLASS_ID)
                ?: return null

            val htmlSemanticAuto = finder.findFunctions(HTML_SEMANTIC_AUTO_CALLABLE_ID)
                .firstOrNull { candidate ->
                    val params = candidate.owner.parameters
                    val hasModifierReceiver = params.any { param ->
                        param.kind == IrParameterKind.ExtensionReceiver &&
                            param.type.classFqName == MODIFIER_FQ_NAME
                    }
                    val regularParams = params.filter { it.kind == IrParameterKind.Regular }
                    hasModifierReceiver && regularParams.size == 4
                }
                ?: return null

            return SemanticIrSymbols(
                htmlTagClass = htmlTagClass,
                modifierCompanionClass = modifierCompanionClass,
                htmlSemanticAuto = htmlSemanticAuto,
            )
        }
    }
}
