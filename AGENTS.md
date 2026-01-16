# AGENTS.md - Kotlin MHP Compiler Plugin

This document provides guidance for AI coding agents working in this repository.

## Project Overview

This is a **Kotlin K2 compiler plugin** that performs static analysis on coroutine usage patterns. The plugin builds usage trees to track coroutine scopes and function calls at compile-time, enabling "May Happen in Parallel" (MHP) analysis.

- **Language**: Kotlin 2.2.20
- **JVM**: Java 21
- **Build System**: Gradle 8.14 (Kotlin DSL)
- **Test Framework**: JUnit 5 (JUnit Platform)

## Build Commands

```bash
# Build the project
./gradlew build

# Run all tests
./gradlew test

# Run a single test class
./gradlew test --tests "org.example.mhp.SomeTestClass"

# Run a single test method
./gradlew test --tests "org.example.mhp.SomeTestClass.testMethodName"

# Run tests matching a pattern
./gradlew test --tests "*FunctionChecker*"

# Clean build
./gradlew clean build

# Publish to local Maven repository
./gradlew publishToMavenLocal
```

## Project Structure

```
src/main/kotlin/org/example/mhp/
├── MhpCompilerPluginRegistrar.kt    # Plugin entry point
├── FirMhpExtensionRegistrar.kt      # FIR extension registrar
├── FirMhpAdditionalCheckersExtension.kt
├── FunctionNames.kt                 # Function name constants
├── MhpDiagnostics.kt                # Diagnostic definitions
├── checker/                         # FIR checkers
├── models/                          # Domain models (UsageTree, CoroutineScope)
└── visitor/                         # FIR visitors
```

## Code Style Guidelines

### Import Conventions
- **Internal imports first** (`org.example.mhp.*`), then external (`org.jetbrains.kotlin.*`)
- Alphabetically sorted within each group
- One import per line (no wildcard imports)

### Naming Conventions
| Element | Convention | Example |
|---------|------------|---------|
| Classes | PascalCase with domain prefix | `FirMhpFunctionChecker`, `UsageBuildingVisitor` |
| Functions | camelCase | `visitElement`, `replaceReceiverScope` |
| Implementation methods | `*Impl` suffix | `visitBlockImpl`, `visitCallImpl` |
| Constants | SCREAMING_SNAKE_CASE | `DEBUG_INFO` |

### Class Prefixes
- `Fir*` - FIR (Frontend IR) related classes
- `Mhp*` - Plugin-specific classes
- `*Extension`, `*Registrar`, `*Checker`, `*Visitor` - Role-based suffixes

### Error Handling
Use `require`/`requireNotNull` with descriptive messages:
```kotlin
require(arg is FirAnonymousFunctionExpression) {
    "Expected anonymous function as coroutineScope argument, got $arg"
}
requireNotNull(body) { "Anonymous function body is null" }
```

Use early returns with elvis operator:
```kotlin
val body = declaration.body ?: return
val callee = call.calleeReference.toResolvedCallableSymbol() ?: return null
```

### Null Handling
- Prefer safe calls (`?.`) and elvis (`?:`) over `!!`
- Use `let` for null-conditional operations
- Return nullable types when operations may not produce a result

### Type Annotations
- **Explicit return types** on all public/override functions
- **Inferred types** for local variables

### Class Organization
1. Constructor parameters (with trailing commas)
2. Properties
3. Public/override methods
4. Private helper methods
5. Companion object (last)

### File Organization
- One primary class per file (matching filename)
- Package structure mirrors domain: `models/`, `visitor/`, `checker/`

## Kotlin Features Used

- **Sealed classes/interfaces** for domain modeling (`UsageTree`, `CoroutineScope`)
- **Data classes** for value types (`ScopeId`)
- **Object declarations** for singletons (`FunctionNames`, `MhpDiagnostics`)
- **Context parameters** (experimental) for checker context
- **Extension functions** for FIR element traversal
- **When expressions** for type-based dispatching
- **Delegated properties** for diagnostic factories

## Compiler Plugin Patterns

### Service Registration
Register via `META-INF/services/org.jetbrains.kotlin.compiler.plugin.CompilerPluginRegistrar`

### Opt-in for Internal APIs
```kotlin
@OptIn(SymbolInternals::class)
private fun visitCoroutineScope(call: FirFunctionCall): UsageTree? { }
```

## Dependencies
- `kotlin-compiler-embeddable` - Kotlin compiler API (compileOnly)
- `kotlin-stdlib` - Kotlin standard library (compileOnly)
- `kotlin-test` - Test utilities (testImplementation)

## Notes for Agents

1. **No tests exist yet** - Create tests in `src/test/kotlin/`
2. **Official Kotlin code style** - Configured via `kotlin.code.style=official`
3. **Experimental features** - Context parameters enabled via `-Xcontext-parameters`
4. **K2 compiler only** - This plugin targets the new K2 compiler (FIR), not K1
5. **Use IntelliJ MCP** - This project is developed with IntelliJ IDEA; prefer using the IntelliJ MCP server when available for IDE-related operations (running tests, debugging, refactoring, etc.)
6. **No explanatory comments** - Do not add comments explaining what the code does; the code should be self-documenting. Only use comments for TODOs or non-obvious edge cases.
