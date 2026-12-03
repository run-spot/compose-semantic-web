package run.thespot.semantic.core

/**
 * Marks a `@Composable` function for automatic semantic HTML tagging by the
 * `:semantic-compiler-plugin` K2 IR plugin.
 *
 * When applied to a composable that accepts a `Modifier` parameter, the compiler plugin rewrites
 * call sites to automatically attach [Modifier.htmlSemanticAuto] with [tag], an optional [role],
 * and a deterministic compile-time stable key derived from the call site and [keyPrefix].
 */
@Target(AnnotationTarget.FUNCTION)
@Retention(AnnotationRetention.BINARY)
annotation class AutoHtmlSemantic(
    val tag: HtmlTag,
    val role: String = "",
    val keyPrefix: String = "",
)
