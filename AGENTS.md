# AGENTS.md - Kotlin MHP Compiler Plugin

## Project Overview

A **Kotlin K2 compiler plugin** for static analysis of coroutine usage patterns. Builds access trees to track coroutine scopes at compile-time, enabling "May Happen in Parallel" (MHP) analysis to detect potential data races.

- **Language**: Kotlin 2.2.20, **JVM**: Java 21, **Build**: Gradle 8.14 (Kotlin DSL)
- **Version catalog**: `gradle/libs.versions.toml`
- **Test Framework**: Kotlin compiler internal test framework + JUnit 5

## Build & Test Commands

```bash
./gradlew build                    # Build the project
./gradlew test                     # Run all tests
./gradlew clean build              # Clean build
./gradlew publishToMavenLocal      # Publish to local Maven repo

# Single test class / method / pattern
./gradlew test --tests "org.example.mhp.AccessTreeTest"
./gradlew test --tests "org.example.mhp.AccessTreeTest.testSimple"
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
- **Internal first** (`org.example.mhp.*`), then external (`org.jetbrains.kotlin.*`)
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
- **Data classes** for value types: `ScopeId`, `MHPAccess`
- **Data objects** for stateless sealed subtypes: `AccessTreeState.Computing`, `AccessTreeResult.NotFound`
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
is ArgumentValue.Scope -> error("Can't substitute access to scope")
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
