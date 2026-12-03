# `:semantic-compiler-plugin`

## Role

`:semantic-compiler-plugin` is a K2-native Kotlin IR compiler plugin that automatically attaches
`Modifier.htmlSemanticAuto(...)` at call sites of `@AutoHtmlSemantic`-annotated composables and
standard Compose UI composables (`BasicText`, `BasicTextField`, `Image`). It removes repetitive
manual `Modifier.htmlSemantic(...)` boilerplate while preserving explicit user overrides and
deterministic compile-time stable keys.

## Entry points

- `SemanticCommandLineProcessor.kt` — `CommandLineProcessor` registered under plugin id
  `run.thespot.compose.semantic.compiler`. Parses boolean CLI options `enabled` (default `true`)
  and `autoTagStandard` (default `true`) into `KEY_ENABLED` and `KEY_AUTO_TAG_STANDARD`.
- `SemanticCompilerPluginRegistrar.kt` — K2 `CompilerPluginRegistrar` (`supportsK2 = true`) that
  registers `SemanticIrGenerationExtension` when `KEY_ENABLED` is `true`.
- `SemanticStableKeyGenerator.kt` — deterministic 32-bit FNV-1a key generator computing
  `"<sanitizedPrefix>_<8-hex>"` (or `"auto_<8-hex>"`) from `(prefix, filePath, fqName, startOffset)`
  over normalized UTF-8 input with zero randomness, clock usage, or JVM `hashCode`.
- `SemanticIrGenerationExtension.kt` — `IrGenerationExtension` resolving `:semantic-core` and
  Compose UI symbols per `IrFile` via `IrPluginContext.finderForSource(file)` and driving
  `SemanticIrTransformer`.
- `SemanticIrTransformer.kt` — `IrElementTransformerVoidWithContext` that inspects `IrCall`
  expressions, resolves `@AutoHtmlSemantic` or standard Compose UI mappings, guards against
  double-tagging (`htmlSemantic`, `htmlSemanticAuto`, `htmlSemanticInput`), supplies `Modifier`
  companion when the argument is omitted, and wraps the modifier expression in
  `run.thespot.semantic.core.htmlSemanticAuto(...)`.
- `src/main/resources/META-INF/services/` — `ServiceLoader` registrations for both
  `CompilerPluginRegistrar` and `CommandLineProcessor`.

## Dependencies

- Compile-only dependency on `org.jetbrains.kotlin:kotlin-compiler-embeddable` matching
  `libs.versions.kotlin`.
- Test dependencies on `kotlin-compiler-embeddable`, `:semantic-core`, and `kotlin("test")`
  running on JUnit Platform.

## Module rules

- **Kotlin 2.4.21 K2 IR APIs.** `CompilerPluginRegistrar` implements `pluginId` and `supportsK2 = true`.
  Use `IrFunction.parameters` with `IrParameterKind`, `IrMemberAccessExpression.arguments[param]`,
  `IrPluginContext.finderForSource(file)`, and `IrCallImpl.fromSymbolOwner`.
- **Deterministic keys only.** Keys derive exclusively from normalized file path, callee FQN, call
  start offset, and sanitized prefix using FNV-1a 32-bit hashing. Never seed keys from time,
  randomness, object identity, or `String.hashCode()`.
- **No double-tagging.** Before rewriting any `Modifier` expression, walk its IR subtree and skip
  rewriting if `htmlSemantic`, `htmlSemanticAuto`, or `htmlSemanticInput` is already present.
- **No duplicate IR nodes.** When extracting a `BasicText` `String` argument for `htmlSemanticAuto`,
  construct a fresh `IrConstImpl.string` or `deepCopyWithSymbols(currentDeclarationParent)` rather
  than reusing the original `IrExpression` node in two tree positions.
- **Graceful opt-out when `:semantic-core` is absent.** If `HtmlTag`, `Modifier`, or
  `htmlSemanticAuto` cannot be resolved for a file, skip rewriting that file cleanly.

## Verification

~~~bash
./gradlew :semantic-compiler-plugin:test
~~~

`SemanticCompilerPluginTest` verifies `SemanticStableKeyGenerator` determinism and sanitization,
CLI option parsing/error handling, and end-to-end K2 JVM compilation via `K2JVMCompiler` with
`URLClassLoader` execution confirming `@AutoHtmlSemantic` rewriting, omitted-modifier handling,
modifier-chain preservation, double-tagging prevention, standard Compose UI auto-tagging, CLI
toggle flags (`enabled=false`, `autoTagStandard=false`), and cross-run key determinism.
