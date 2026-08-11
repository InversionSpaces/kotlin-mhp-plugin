# AGENTS.md - Kotlin MHP Compiler Plugin

## Project Overview

A **Kotlin K2 compiler plugin** for static analysis of coroutine usage patterns. Builds access trees to track coroutine scopes at compile-time, enabling "May Happen in Parallel" (MHP) analysis to detect potential data races.

- **Language**: Kotlin 2.3.0, **JVM**: Java 21, **Build**: Gradle 8.14 (Kotlin DSL)
- **Version catalog**: `gradle/libs.versions.toml`
- **Test Framework**: Kotlin compiler internal test framework + JUnit 5

## Build & Test Commands

```bash
./gradlew build                    # Build the project
./gradlew test                     # Run all tests
./gradlew clean build              # Clean build
./gradlew publishToMavenLocal      # Publish to local Maven repo

# Single test class / method / pattern
./gradlew test --tests "org.jetbrains.kotlin.mhp.AccessTreeTest"
./gradlew test --tests "org.jetbrains.kotlin.mhp.AccessTreeTest.testSimple"
./gradlew test --tests "*AccessTree*"
```

No separate lint command. Uses `kotlin.code.style=official` (in `gradle.properties`).

## Project Structure

```
src/main/kotlin/org/example/mhp/
├── MhpCompilerPluginRegistrar.kt       # Plugin entry point
├── FirMhpExtensionRegistrar.kt         # FIR extension registrar
├── FunctionNames.kt                    # CallableId constants
├── MhpDiagnostics.kt                   # Diagnostic definitions
├── analysis/                            # MHP analysis algorithms
├── checker/                             # FIR checkers
├── models/                              # Domain models (AccessTree, CoroutineScope, etc.)
├── services/                            # FIR session components
└── visitor/                             # FIR visitors
src/test/kotlin/…                        # Test classes
src/test/resources/testData/             # Test data (.kt input + .txt expected output)
src/testFixtures/kotlin/…               # Shared test infrastructure
    ├── handlers/                         # FirAnalysisHandler implementations
    ├── runners/                          # Abstract test base classes
    └── services/                         # Test configurators
```

## Architecture & Data Flow

### Plugin Entry Point

```
MhpCompilerPluginRegistrar
  → registers FirMhpExtensionRegistrar
    → registers MhpAccessTreeStorage (FIR session component)
    → registers FirMhpAdditionalCheckersExtension
      → provides FirMhpFunctionChecker (runs on every FirSimpleFunction)
```

### Checker → Visitor → Analysis Pipeline

`FirMhpFunctionChecker.check(declaration)` is the entry point for each function:

1. Creates `UsageBuildingVisitor(context, messageCollector)`
2. Calls `visitor.getAccessTree(symbol, body)` → returns `AccessTree?` (the `full` variant)
3. Runs `tree.mhpAnalyze()` → returns `MHPState` with `mhp` pairs
4. Filters pairs where same symbol + same scope → reports `POSSIBLE_DATA_RACE`

### UsageBuildingVisitor (FirVisitor<AccessTree?, Unit>)

Traverses FIR elements, building an `AccessTree`:

- **Blocks** → `AccessTree.Seq(children)`
- **Loops** → `AccessTree.Repeat(child)`
- **When/if** → `AccessTree.Branch(branches)`
- **Function calls** → looks up/computes callee's tree, substitutes parameters, prepends call-site location
- **Implicit invoke calls** (lambda invocations) → `AccessTree.Invoke(symbol, args)`
- **Return expressions** → recurses into the result expression

**Lambda handling** (in `toArgumentValue()`, `FirAnonymousFunctionExpression` branch):
1. Collects lambda-local properties via `LocalPropertyCollector.collect(lambdaBody)`
2. Builds body tree via `lambdaBody.toLambdaCallTree()`
3. Prunes only lambda-local properties: `bodyTree.pruneProperties(lambdaLocalProperties)`
4. Wraps as `ArgumentValue.Tree(prunedBody, parameterSymbols)`

**Interprocedural analysis**: when visiting a call, `getComputedOr(callee)` checks `MhpAccessTreeStorage`:
- Cache hit → returns stored `AccessTreeVariants`
- Cache miss → calls `analyzeFunction(callee, body)` which traverses the callee's body
- No body (stdlib/library) → `synthesizeAccess(call)` creates `AccessTree.access(allArgs)`

### AccessTree (sealed class)

Central data model — a tree of coroutine access patterns:

| Node | Meaning | Children |
|------|---------|----------|
| `Empty` | No accesses | none |
| `Access(vars)` | Leaf — accesses to variables | none |
| `Invoke(symbol, args)` | Invocation of a callable (lambda param) | none |
| `Seq` | Sequential composition | ordered list |
| `Branch` | If/when branching | alternatives |
| `Repeat` | Loop body | single |
| `Scope(scope)` | coroutineScope boundary | single |
| `Launch(scope)` | Coroutine launch | single |
| `Context(context)` | withContext boundary | single |

Key operations:
- `fold(combine)` — bottom-up tree fold
- `substituteParameters(sub: Substitution)` — replaces parameter references with actual arguments (interprocedural inlining)
- `pruneLocalVars()` — removes all local properties (used for function-level pruning in `MhpAccessTreeStorage`)
- `pruneProperties(set)` — removes only properties in the given set (used for lambda-level pruning)
- Instantiation tokens distinguish fresh synthetic scopes and dynamic context expressions across calls and loop iterations

Smart constructors in companion object auto-simplify (e.g., single-child Seq → the child, empty children filtered).

### AccessTreeVariants

```kotlin
class AccessTreeVariants(val full: AccessTree, val pruned: AccessTree)
```

- `full` — complete tree with all local vars (used for the test function's own output)
- `pruned` — local vars removed via `pruneLocalVars()` (used when inlining this function's tree at call sites)

Created by `MhpAccessTreeStorage.finishComputing()`.

### Pruning: Local vs Captured Properties

Two pruning mechanisms:

1. **Function-level** (`pruneLocalVars()`): strips ALL local properties from a function's tree. Used in `MhpAccessTreeStorage.finishComputing()` to create the `pruned` variant for interprocedural use — callers can't see a callee's local variables.

2. **Lambda-level** (`pruneProperties(lambdaLocalProperties)`): strips only properties declared INSIDE a lambda body. Used in `UsageBuildingVisitor.toArgumentValue()`. Properties captured from an enclosing function are preserved — they are visible to the caller and relevant for MHP analysis.

`LocalPropertyCollector` (a `FirVisitor`) collects `FirPropertySymbol`s declared within a FIR element, stopping at lambda boundaries (`visitAnonymousFunction` is a no-op). This means `collect(lambdaBody)` returns only properties declared in that lambda, not captured ones.

### ArgumentValue (sealed interface)

Represents what a function argument can be:

| Variant | Meaning |
|---------|---------|
| `Reference(symbol: ValueSymbol)` | A variable/parameter/property reference |
| `Tree(tree, args)` | A lambda body with its parameter list |
| `Irrelevant` | Literal values or untracked things |

### ValueSymbol (sealed interface)

Wraps FIR symbols and synthetic values: `Value(FirValueParameterSymbol)`, `Receiver(FirReceiverParameterSymbol)`, `Property(FirPropertySymbol)`, `FreshCoroutineScope`, `InheritedCoroutineContext`, and `ExpressionValue`.

### Coroutine Scope and Context Values

`coroutineScope` and `withContext` create `SyntheticValue.FreshCoroutineScope` values. Their allocation location and instantiation tokens distinguish repeated and inlined calls without a separate scope-ID type.

`CoroutineScope` and `CoroutineContext` retain only the semantic states needed by MHP analysis: `Current`, `Reference`, and `Unknown`.

During analysis, an omitted `launch` or `async` `context` argument is bound to `Resolution.Instance(SyntheticValue.InheritedCoroutineContext)`. `ReferenceResolver.resolve(CoroutineContext)` maps this value to `CoroutineContext.Current`, allowing an enclosing `withContext` or builder context to propagate to the launched body. An explicitly supplied context remains a regular reference or expression value.

### MhpAccessTreeStorage (FIR session component)

Caches per-function access trees. State machine: `NotFound → Computing → Computed/Failed`.
- Detects recursive functions via `Computing` state
- Hardcoded trees for `coroutineScope`, `launch`, `withContext` (modeled, not analyzed from source)
- Access via `FirSession.mhpAccessTreeStorage` extension property

### MHP Analysis (`mhp.kt`)

`AccessTree.mhpAnalyze()` folds the tree into `MHPState(acs, par, mhp)`:
- `acs` — all accesses seen
- `par` — accesses potentially running in parallel
- `mhp` — pairs of accesses that may happen in parallel

Rules: seq adds cross-products of next.acs × current.par; launch moves acs to par; scoped removes par within that scope; branch unions.

### Call resolution (`AnalysisScope` / `ArgumentBindings` / `Resolution`)

`ArgumentValue` is what the access tree *records* for an argument; `Resolution` is what it *means* in a scope — `Instance` (a tracked value), `Opaque` (untracked), or `Closure` (a lambda body plus its definition scope).

`ArgumentBindings` maps one call's formal parameters to the `Resolution`s of its actual arguments, plus the source each came from. It plays two roles: it is the frame pushed onto `AnalysisScope` while walking the callee, and it is the substitution applied to the callee's accesses on the way back out (`bindArguments`). Unbound symbols resolve to themselves, which makes both roles the same lookup.

`AnalysisScope` is a stack of those frames. References and closures are two independent namespaces: a lookup skips a frame that binds the symbol to the other kind and keeps walking. Both `AnalysisScope` and `ArgumentBindings` implement `ReferenceResolver`, which is where coroutine scope/context rebinding lives.

### Key Constants (FunctionNames)

`coroutineScope`, `launch`, `withContext` — `CallableId` constants for the three specially-handled coroutine functions.

### Diagnostics (MhpDiagnostics)

- `DEBUG_INFO` — warning with String message
- `POSSIBLE_DATA_RACE` — warning with Name

## Test Infrastructure

Tests use the **Kotlin compiler internal test framework**. Architecture:

1. **Abstract runner** (`testFixtures/runners/`) extends `AbstractKotlinCompilerTest`, registers configurators and handlers
2. **Configurators** (`testFixtures/services/`) set up plugin and classpath for test compilation
3. **Handlers** (`testFixtures/handlers/`) extract and assert results from compiled FIR
4. **Concrete test class** (`test/`) extends the runner; each `@Test` method calls `runTest("path/to/testData.kt")`

### Test Data Convention

Each test case is a **pair of files** in `src/test/resources/testData/<category>/`:
- `<name>.kt` — source compiled with the plugin; must contain a top-level function named `test`
- `<name>.txt` — expected output from `AccessTree.render()`

If the `.txt` doesn't exist, it's auto-created on first run. Review for correctness, then commit both files.

### Adding a New Test

1. Create `src/test/resources/testData/accessTree/<name>.kt` with a `test` function
2. Add in `AccessTreeTest.kt`:
   ```kotlin
   @Test fun testMyCase() { runTest("src/test/resources/testData/accessTree/myCase.kt") }
   ```
3. Run once to generate `.txt`, verify, commit both files

## Code Style Guidelines

### Imports
- **Internal first** (`org.jetbrains.kotlin.mhp.*`), then external (`org.jetbrains.kotlin.*`)
- Alphabetically sorted within each group; one per line; no wildcards

### Naming Conventions

| Element | Convention | Example |
|---------|------------|---------|
| Classes | PascalCase with domain prefix | `FirMhpFunctionChecker`, `UsageBuildingVisitor` |
| Functions | camelCase | `visitElement`, `replaceCurrentScope` |
| Private impl methods | `*Impl` suffix | `visitBlockImpl`, `visitCallImpl` |
| Constants | SCREAMING_SNAKE_CASE | `DEBUG_INFO`, `POSSIBLE_DATA_RACE` |
| Test classes | `<Feature>Test` | `AccessTreeTest` |
| Abstract runners | `Abstract<Feature>Test` | `AbstractAccessTreeTest` |
| Test methods | `test<Description>` | `testSimple` |
| Handlers | `<Feature>DumpHandler` | `AccessTreeDumpHandler` |
| Configurators | `<Purpose>Configurator` | `MhpExtensionRegistrarConfigurator` |

### Class/Type Prefixes: `Fir*` (FIR), `Mhp*`/`MHP*` (plugin-specific), suffixes: `*Extension`, `*Registrar`, `*Checker`, `*Visitor`, `*Storage`

### Type Modeling

- **Sealed interfaces** for type hierarchies with no shared state: `CoroutineScope`, `ArgumentValue`, `ValueSymbol`
- **Sealed classes** when subtypes share constructor params: `AccessTree(children)`, `Location`
- **Data classes** for value types: `FreshCoroutineScope`, `ExpressionValue`, `MHPAccess`
- **Data objects** for stateless sealed subtypes: `InheritedCoroutineContext`, `AccessTreeState.Computing`, `AccessTreeResult.NotFound`
- **Object declarations** for singletons: `FunctionNames`, `MhpDiagnostics`, `CoroutineScope.Current`
- No enums — prefer sealed interfaces

### Error Handling

Use `require`/`requireNotNull` with descriptive messages:
```kotlin
require(result.args.size == argSubs.size) { "Expected ${argSubs.size} arguments, got ${result.args.size}" }
requireNotNull(callee) { "Call has no resolved callee" }
```

Use `error()` for impossible states in `when` branches:
```kotlin
else -> error("Unknown option: ${option.optionName}")
```

Early returns with elvis: `val body = declaration.body ?: return`

### Null Handling
- Prefer `?.` and `?:` over `!!` — no `!!` in the codebase
- Use `?.let { }` for null-conditional operations
- Return nullable types when operations may not produce a result

### Type Annotations
- **Explicit return types** on public/override functions
- **Inferred types** for local variables and private functions

### Class Organization
1. Constructor parameters (trailing commas) → 2. Properties → 3. Public/override methods → 4. Private helpers → 5. Companion object (last)

### File Organization
- One primary class per file (matching filename)
- Top-level extension functions in purpose-named files (e.g., `utils.kt`, `mhp.kt`)

### Comments
- **No explanatory comments** — code should be self-documenting
- Only TODOs or non-obvious edge cases

## Compiler Plugin Patterns

### Context Parameters (experimental, via `-Xcontext-parameters`)
```kotlin
context(context: CheckerContext, reporter: DiagnosticReporter)
override fun check(declaration: FirSimpleFunction) { }
```

### Opt-in for Internal APIs
```kotlin
@OptIn(SymbolInternals::class)
private fun visitCallImpl(call: FirCall): AccessTree? { }
```

### FIR Session Components
```kotlin
val FirSession.mhpAccessTreeStorage: MhpAccessTreeStorage by FirSession.sessionComponentAccessor()
```

### Service Registration
Register via `META-INF/services/org.jetbrains.kotlin.compiler.plugin.CompilerPluginRegistrar`.

## Dependencies

- `kotlin-compiler-embeddable` — compiler API (compileOnly, production)
- `kotlin-compiler` — full compiler (testFixturesApi/testImplementation)
- `kotlin-compiler-internal-test-framework` — test infrastructure (testFixturesApi)
- `kotlinx-coroutines-core` — on test classpath for coroutine-using test data

## Notes for Agents

1. **K2 compiler only** — targets new K2 compiler (FIR), not K1
2. **Experimental features** — context parameters via `-Xcontext-parameters`
3. **Use IntelliJ MCP** — prefer IntelliJ MCP server when available for running tests, debugging, refactoring
4. **Test working directory** — tests run with `workingDir = rootDir`; test data paths are relative to project root
5. **Never read JAR contents** — use source checkouts and IntelliJ MCP for API lookups. If reading a JAR seems necessary, stop and ask the user what to do.
