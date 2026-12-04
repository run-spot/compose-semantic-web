@file:OptIn(org.jetbrains.kotlin.ir.symbols.UnsafeDuringIrConstructionAPI::class)

package run.thespot.semantic.compiler

import org.jetbrains.kotlin.backend.common.IrElementTransformerVoidWithContext
import org.jetbrains.kotlin.backend.common.extensions.IrPluginContext
import org.jetbrains.kotlin.ir.IrElement
import org.jetbrains.kotlin.ir.declarations.IrEnumEntry
import org.jetbrains.kotlin.ir.declarations.IrParameterKind
import org.jetbrains.kotlin.ir.declarations.IrSimpleFunction
import org.jetbrains.kotlin.ir.declarations.IrValueParameter
import org.jetbrains.kotlin.ir.expressions.IrAnnotation
import org.jetbrains.kotlin.ir.expressions.IrCall
import org.jetbrains.kotlin.ir.expressions.IrConst
import org.jetbrains.kotlin.ir.expressions.IrExpression
import org.jetbrains.kotlin.ir.expressions.IrGetEnumValue
import org.jetbrains.kotlin.ir.expressions.impl.IrCallImpl
import org.jetbrains.kotlin.ir.expressions.impl.IrConstImpl
import org.jetbrains.kotlin.ir.expressions.impl.IrGetEnumValueImpl
import org.jetbrains.kotlin.ir.expressions.impl.IrGetObjectValueImpl
import org.jetbrains.kotlin.ir.expressions.impl.fromSymbolOwner
import org.jetbrains.kotlin.ir.symbols.IrEnumEntrySymbol
import org.jetbrains.kotlin.ir.types.classFqName
import org.jetbrains.kotlin.ir.types.defaultType
import org.jetbrains.kotlin.ir.types.makeNullable
import org.jetbrains.kotlin.ir.util.deepCopyWithSymbols
import org.jetbrains.kotlin.ir.util.fqNameWhenAvailable
import org.jetbrains.kotlin.ir.util.getAnnotation
import org.jetbrains.kotlin.ir.visitors.IrVisitorVoid
import org.jetbrains.kotlin.ir.visitors.acceptChildrenVoid
import org.jetbrains.kotlin.ir.visitors.acceptVoid
import org.jetbrains.kotlin.name.FqName
import org.jetbrains.kotlin.name.Name

/**
 * K2 IR element transformer that wraps the `Modifier` argument of targeted composable calls with
 * `run.thespot.semantic.core.htmlSemanticAuto(...)`.
 *
 * Targeting order:
 * 1. Explicit `@AutoHtmlSemantic(tag, role, keyPrefix)` annotation on the callee function.
 * 2. When [autoTagStandard] is `true`, built-in standard Compose UI mappings:
 *    - `androidx.compose.foundation.text.BasicText` -> `HtmlTag.P` (extracting `text` when `String`)
 *    - `androidx.compose.foundation.text.BasicTextField` -> `HtmlTag.Input`
 *    - `androidx.compose.foundation.Image` -> `HtmlTag.Img`
 *
 * Call sites whose `Modifier` argument already contains `htmlSemantic`, `htmlSemanticAuto`, or
 * `htmlSemanticInput` are left untouched to prevent double-tagging.
 */
internal class SemanticIrTransformer(
    private val pluginContext: IrPluginContext,
    private val symbols: SemanticIrSymbols,
    private val autoTagStandard: Boolean,
) : IrElementTransformerVoidWithContext() {

    override fun visitCall(expression: IrCall): IrExpression {
        val transformed = super.visitCall(expression)
        if (transformed !is IrCall) return transformed

        val callee = transformed.symbol.owner
        val calleeFqName = callee.fqNameWhenAvailable
        if (calleeFqName != null && calleeFqName in SEMANTIC_MODIFIER_FQ_NAMES) {
            return transformed
        }

        val target = resolveSemanticTarget(callee) ?: return transformed
        val modifierParam = findModifierParameter(callee) ?: return transformed
        if (modifierParam.indexInParameters !in transformed.arguments.indices) {
            return transformed
        }

        val existingModifier = transformed.arguments[modifierParam]
        if (existingModifier != null && containsSemanticTagCall(existingModifier)) {
            return transformed
        }

        val tagEnumEntry = resolveHtmlTagEntry(target) ?: return transformed
        val startOffset = transformed.startOffset
        val endOffset = transformed.endOffset

        val stableKey = SemanticStableKeyGenerator.generate(
            prefix = target.keyPrefix,
            filePath = currentFile.fileEntry.name,
            fqName = calleeFqName?.asString() ?: callee.name.asString(),
            startOffset = startOffset,
        )

        val textExpression = if (target.extractTextArgument) {
            extractStringTextArgument(callee, transformed, startOffset, endOffset)
        } else {
            null
        }

        val baseModifier = existingModifier ?: IrGetObjectValueImpl(
            startOffset = startOffset,
            endOffset = endOffset,
            type = symbols.modifierCompanionClass.defaultType,
            symbol = symbols.modifierCompanionClass,
        )

        val autoCall = buildHtmlSemanticAutoCall(
            startOffset = startOffset,
            endOffset = endOffset,
            receiver = baseModifier,
            tagSymbol = tagEnumEntry,
            stableKey = stableKey,
            textExpression = textExpression,
            role = target.role,
        )

        transformed.arguments[modifierParam] = autoCall
        return transformed
    }

    private fun resolveSemanticTarget(callee: IrSimpleFunction): SemanticTarget? {
        val annotation = callee.getAnnotation(AUTO_HTML_SEMANTIC_FQ_NAME)
        if (annotation != null) {
            val tagExpr = annotation.getArgument(name = "tag", index = 0)
            val tagEnumValue = tagExpr as? IrGetEnumValue ?: return null
            val tagName = tagEnumValue.symbol.owner.name.asString()
            val role = (annotation.getArgument(name = "role", index = 1) as? IrConst)?.value as? String ?: ""
            val keyPrefix = (annotation.getArgument(name = "keyPrefix", index = 2) as? IrConst)?.value as? String ?: ""
            return SemanticTarget(
                tagName = tagName,
                directTagSymbol = tagEnumValue.symbol,
                role = role,
                keyPrefix = keyPrefix,
                extractTextArgument = false,
            )
        }

        if (!autoTagStandard) return null

        val fqName = callee.fqNameWhenAvailable?.asString() ?: return null
        return when (fqName) {
            BASIC_TEXT_FQ_NAME,
            MATERIAL3_TEXT_FQ_NAME,
            -> SemanticTarget(
                tagName = "P",
                directTagSymbol = null,
                role = "",
                keyPrefix = "",
                extractTextArgument = true,
            )

            BASIC_TEXT_FIELD_FQ_NAME,
            MATERIAL3_TEXT_FIELD_FQ_NAME,
            MATERIAL3_OUTLINED_TEXT_FIELD_FQ_NAME,
            -> SemanticTarget(
                tagName = "Input",
                directTagSymbol = null,
                role = "",
                keyPrefix = "",
                extractTextArgument = false,
            )

            IMAGE_FQ_NAME -> SemanticTarget(
                tagName = "Img",
                directTagSymbol = null,
                role = "",
                keyPrefix = "",
                extractTextArgument = false,
            )

            MATERIAL3_BUTTON_FQ_NAME,
            MATERIAL3_OUTLINED_BUTTON_FQ_NAME,
            MATERIAL3_TEXT_BUTTON_FQ_NAME,
            MATERIAL3_FILLED_TONAL_BUTTON_FQ_NAME,
            MATERIAL3_ELEVATED_BUTTON_FQ_NAME,
            MATERIAL3_ICON_BUTTON_FQ_NAME,
            -> SemanticTarget(
                tagName = "Button",
                directTagSymbol = null,
                role = "",
                keyPrefix = "",
                extractTextArgument = false,
            )

            MATERIAL3_TAB_FQ_NAME -> SemanticTarget(
                tagName = "Button",
                directTagSymbol = null,
                role = "tab",
                keyPrefix = "",
                extractTextArgument = false,
            )

            MATERIAL3_CHECKBOX_FQ_NAME -> SemanticTarget(
                tagName = "Button",
                directTagSymbol = null,
                role = "checkbox",
                keyPrefix = "",
                extractTextArgument = false,
            )

            MATERIAL3_SWITCH_FQ_NAME -> SemanticTarget(
                tagName = "Button",
                directTagSymbol = null,
                role = "switch",
                keyPrefix = "",
                extractTextArgument = false,
            )

            MATERIAL3_RADIO_BUTTON_FQ_NAME -> SemanticTarget(
                tagName = "Button",
                directTagSymbol = null,
                role = "radio",
                keyPrefix = "",
                extractTextArgument = false,
            )

            else -> null
        }
    }

    private fun IrAnnotation.getArgument(name: String, index: Int): IrExpression? {
        return argumentMapping[Name.identifier(name)] ?: arguments.getOrNull(index)
    }

    private fun findModifierParameter(callee: IrSimpleFunction): IrValueParameter? {
        val regularParams = callee.parameters.filter { it.kind == IrParameterKind.Regular }
        return regularParams.firstOrNull { param ->
            param.name.asString() == MODIFIER_PARAM_NAME &&
                param.type.classFqName == SemanticIrSymbols.MODIFIER_FQ_NAME
        } ?: regularParams.firstOrNull { param ->
            param.type.classFqName == SemanticIrSymbols.MODIFIER_FQ_NAME
        }
    }

    private fun containsSemanticTagCall(expression: IrExpression): Boolean {
        var found = false
        expression.acceptVoid(
            object : IrVisitorVoid() {
                override fun visitElement(element: IrElement) {
                    if (!found) {
                        element.acceptChildrenVoid(this)
                    }
                }

                override fun visitCall(expression: IrCall) {
                    if (found) return
                    val fqName = expression.symbol.owner.fqNameWhenAvailable
                    if (fqName != null && fqName in SEMANTIC_MODIFIER_FQ_NAMES) {
                        found = true
                        return
                    }
                    expression.acceptChildrenVoid(this)
                }
            },
        )
        return found
    }

    private fun resolveHtmlTagEntry(target: SemanticTarget): IrEnumEntrySymbol? {
        val byName = symbols.htmlTagClass.owner.declarations
            .filterIsInstance<IrEnumEntry>()
            .firstOrNull { it.name.asString() == target.tagName }
            ?.symbol
        return byName ?: target.directTagSymbol
    }

    private fun extractStringTextArgument(
        callee: IrSimpleFunction,
        call: IrCall,
        startOffset: Int,
        endOffset: Int,
    ): IrExpression? {
        val textParam = callee.parameters.firstOrNull { param ->
            param.kind == IrParameterKind.Regular &&
                param.name.asString() == TEXT_PARAM_NAME &&
                param.type.classFqName == STRING_FQ_NAME
        } ?: return null

        if (textParam.indexInParameters !in call.arguments.indices) return null
        val textArg = call.arguments[textParam] ?: return null

        val constString = (textArg as? IrConst)?.value as? String
        if (constString != null) {
            return IrConstImpl.string(
                startOffset = startOffset,
                endOffset = endOffset,
                type = pluginContext.irBuiltIns.stringType,
                value = constString,
            )
        }
        return textArg.deepCopyWithSymbols(currentDeclarationParent)
    }

    private fun buildHtmlSemanticAutoCall(
        startOffset: Int,
        endOffset: Int,
        receiver: IrExpression,
        tagSymbol: IrEnumEntrySymbol,
        stableKey: String,
        textExpression: IrExpression?,
        role: String,
    ): IrCall {
        val autoFunction = symbols.htmlSemanticAuto.owner
        val autoCall = IrCallImpl.fromSymbolOwner(
            startOffset = startOffset,
            endOffset = endOffset,
            symbol = symbols.htmlSemanticAuto,
        )

        val receiverParam = autoFunction.parameters.first {
            it.kind == IrParameterKind.ExtensionReceiver
        }
        val regularParams = autoFunction.parameters.filter { it.kind == IrParameterKind.Regular }
        val tagParam = regularParams.firstOrNull { it.name.asString() == "tag" } ?: regularParams[0]
        val stableKeyParam = regularParams.firstOrNull { it.name.asString() == "stableKey" } ?: regularParams[1]
        val textParam = regularParams.firstOrNull { it.name.asString() == "text" } ?: regularParams[2]
        val roleParam = regularParams.firstOrNull { it.name.asString() == "role" } ?: regularParams[3]

        val nullableStringType = pluginContext.irBuiltIns.stringType.makeNullable()

        autoCall.arguments[receiverParam] = receiver
        autoCall.arguments[tagParam] = IrGetEnumValueImpl(
            startOffset = startOffset,
            endOffset = endOffset,
            type = symbols.htmlTagClass.defaultType,
            symbol = tagSymbol,
        )
        autoCall.arguments[stableKeyParam] = IrConstImpl.string(
            startOffset = startOffset,
            endOffset = endOffset,
            type = pluginContext.irBuiltIns.stringType,
            value = stableKey,
        )
        autoCall.arguments[textParam] = textExpression ?: IrConstImpl.constNull(
            startOffset = startOffset,
            endOffset = endOffset,
            type = nullableStringType,
        )
        autoCall.arguments[roleParam] = if (role.isNotEmpty()) {
            IrConstImpl.string(
                startOffset = startOffset,
                endOffset = endOffset,
                type = pluginContext.irBuiltIns.stringType,
                value = role,
            )
        } else {
            IrConstImpl.constNull(
                startOffset = startOffset,
                endOffset = endOffset,
                type = nullableStringType,
            )
        }

        return autoCall
    }

    private data class SemanticTarget(
        val tagName: String,
        val directTagSymbol: IrEnumEntrySymbol?,
        val role: String,
        val keyPrefix: String,
        val extractTextArgument: Boolean,
    )

    companion object {
        private val AUTO_HTML_SEMANTIC_FQ_NAME = FqName("run.thespot.semantic.core.AutoHtmlSemantic")
        private val STRING_FQ_NAME = FqName("kotlin.String")

        private val SEMANTIC_MODIFIER_FQ_NAMES: Set<FqName> = setOf(
            FqName("run.thespot.semantic.core.htmlSemantic"),
            FqName("run.thespot.semantic.core.htmlSemanticAuto"),
            FqName("run.thespot.semantic.core.htmlSemanticInput"),
        )

        private const val BASIC_TEXT_FQ_NAME = "androidx.compose.foundation.text.BasicText"
        private const val BASIC_TEXT_FIELD_FQ_NAME = "androidx.compose.foundation.text.BasicTextField"
        private const val IMAGE_FQ_NAME = "androidx.compose.foundation.Image"

        private const val MATERIAL3_TEXT_FQ_NAME = "androidx.compose.material3.Text"
        private const val MATERIAL3_BUTTON_FQ_NAME = "androidx.compose.material3.Button"
        private const val MATERIAL3_OUTLINED_BUTTON_FQ_NAME = "androidx.compose.material3.OutlinedButton"
        private const val MATERIAL3_TEXT_BUTTON_FQ_NAME = "androidx.compose.material3.TextButton"
        private const val MATERIAL3_FILLED_TONAL_BUTTON_FQ_NAME = "androidx.compose.material3.FilledTonalButton"
        private const val MATERIAL3_ELEVATED_BUTTON_FQ_NAME = "androidx.compose.material3.ElevatedButton"
        private const val MATERIAL3_ICON_BUTTON_FQ_NAME = "androidx.compose.material3.IconButton"
        private const val MATERIAL3_TEXT_FIELD_FQ_NAME = "androidx.compose.material3.TextField"
        private const val MATERIAL3_OUTLINED_TEXT_FIELD_FQ_NAME = "androidx.compose.material3.OutlinedTextField"
        private const val MATERIAL3_TAB_FQ_NAME = "androidx.compose.material3.Tab"
        private const val MATERIAL3_CHECKBOX_FQ_NAME = "androidx.compose.material3.Checkbox"
        private const val MATERIAL3_SWITCH_FQ_NAME = "androidx.compose.material3.Switch"
        private const val MATERIAL3_RADIO_BUTTON_FQ_NAME = "androidx.compose.material3.RadioButton"

        private const val MODIFIER_PARAM_NAME = "modifier"
        private const val TEXT_PARAM_NAME = "text"
    }
}
