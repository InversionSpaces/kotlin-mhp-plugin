# Architecture Overview

The Kotlin MHP Plugin is a **K2 compiler plugin** that performs static "May Happen in Parallel" (MHP) analysis on Kotlin coroutine code. It operates entirely at the FIR (Frontend Intermediate Representation) level of the new K2 compiler, building abstract models of coroutine execution patterns and using them to detect potential data races at compile time.

Given a function like:

```kotlin
suspend fun example(list: MutableList<String>) {
    coroutineScope {
        launch { list.add("a") }
        launch { list.add("b") }
    }
}
```

The plugin constructs a tree representation of the coroutine access patterns, then analyzes which variable accesses may execute in parallel. If two accesses to the same mutable state can run concurrently, it reports a `POSSIBLE_DATA_RACE` warning.


## Analysis Pipeline

The plugin processes every function declaration through a four-stage pipeline:

```
  FIR Declaration
        |
        v
  +-----------+     +-----------------------+     +---------------+     +-----------+
  |  Checker  | --> | AccessBuildingVisitor  | --> | MHP Analysis  | --> | Reporting |
  +-----------+     +-----------------------+     +---------------+     +-----------+
   Triggered by      Walks FIR, builds an         Folds tree into       Filters race
   K2 on each        AccessTree modeling           MHPState with        pairs, emits
   function decl     coroutine structure           parallel pairs       diagnostics
```

### Stage 1: Checkers

The K2 compiler invokes the plugin's checkers on every function declaration during the `CHECKERS` phase. Two checkers cover the two kinds of function declarations in FIR:

- **`FirMhpFunctionChecker`** -- handles named functions (`FirSimpleFunction`)
- **`FirMhpAnonymousFunctionChecker`** -- handles anonymous functions / lambdas (`FirAnonymousFunction`)

Both are thin wrappers that delegate to a single entry point:

```
MhpAnalysisHelper.checkFunction(symbol, body)
```

This is where the actual analysis pipeline runs. The checkers themselves contain no logic beyond extracting the function symbol and body, then forwarding them.

> **Source**: `checker/FirMhpFunctionChecker.kt`, `checker/FirMhpAnonymousFunctionChecker.kt`, `checker/MhpAnalysisHelper.kt`

### Stage 2: Access Tree Construction

`MhpAnalysisHelper` creates an `AccessBuildingVisitor` -- a `FirVisitor` that walks the function's FIR body and produces an **AccessTree**. The AccessTree is a lightweight abstract model that captures only the information relevant to parallel execution:

- Which variables are accessed
- Sequential ordering of statements
- Branching (if/when)
- Loops
- Coroutine boundaries (`coroutineScope`, `launch`, `withContext`)

The visitor maps FIR elements to tree nodes:

| FIR Element | AccessTree Node |
|---|---|
| Block | `Seq` (sequential composition) |
| If / When | `Branch` (alternatives) |
| While / For | `Repeat` (loop body) |
| `coroutineScope { }` | `Scope` (synchronization boundary) |
| `launch { }` | `Launch` (parallel coroutine) |
| `withContext { }` | `Context` (dispatcher change) |
| Variable read/write | `Access` (leaf) |
| Function call | Inlined callee tree or `Invoke` |

The construction process is described in more detail in [Access Tree Construction](#access-tree-construction).

> **Source**: `visitor/AccessBuildingVisitor.kt`

### Stage 3: MHP Analysis

Once the AccessTree is built, `MhpAnalysisHelper` calls `tree.mhpAnalyze()`. This is a bottom-up fold over the tree that computes an `MHPState` containing three sets:

- **`acs`** -- all variable accesses seen so far
- **`par`** -- accesses currently running in parallel (inside launched coroutines)
- **`mhp`** -- pairs of accesses that may happen in parallel

Each tree node type defines how these sets combine. The key insight: when a `Launch` node is encountered, all accesses inside it move from `acs` to `par`. When subsequent accesses occur, they form cross-products with `par`, producing MHP pairs. A `Scope` node acts as a synchronization barrier, clearing `par` for that scope.

> **Source**: `analysis/mhp.kt`

### Stage 4: Race Filtering and Reporting

The raw MHP pairs from Stage 3 include all variable accesses that may run concurrently. Not all of these represent data races -- two reads of the same variable are harmless, and accesses to different variables don't conflict.

`MhpAnalysisHelper.filterRacePairs()` keeps only pairs where:

1. **Same variable** -- both accesses refer to the same symbol
2. **Same coroutine scope** -- both accesses are within the same `coroutineScope` boundary

Each surviving pair is reported as a `POSSIBLE_DATA_RACE` compiler warning on both access sites. The warning includes the variable name and a description of the conflicting access.

> **Source**: `checker/MhpAnalysisHelper.kt`


## Access Tree Construction

This section provides a high-level overview of how AccessTrees are built. For detailed documentation of tree node types, operations, and the substitution mechanism, see [access-tree.md](access-tree.md).

### FIR Traversal

The `AccessBuildingVisitor` is a `FirVisitor<VisitResult, Unit>` that visits each FIR element and returns a `VisitResult`:

- **`StatementResult(tree)`** -- for statements that produce only a tree
- **`ExpressionResult(tree, value)`** -- for expressions that also carry a value (variable reference, lambda body, etc.)

The visitor walks the FIR top-down, building the AccessTree bottom-up. Each visit method handles one kind of FIR element (blocks, loops, calls, assignments, etc.) and produces the corresponding tree node.

### Interprocedural Analysis

When the visitor encounters a function call, it does not just record the call -- it looks up (or computes) the callee's AccessTree and inlines it at the call site. This is the interprocedural aspect of the analysis.

The `MhpAccessTreeStorage` FIR session component serves as a per-session cache of computed trees:

1. **Cache hit** -- returns the previously computed tree
2. **Cache miss** -- recursively analyzes the callee's body, caches the result
3. **Recursive function** -- detected via a `Computing` sentinel state, reported as an analysis failure

When inlining a callee's tree, formal parameters are substituted with actual arguments (a `Substitution`), so the caller's variables flow through into the callee's access patterns.

### Hardcoded Models

For standard library and coroutines library functions whose source is not available during compilation, the plugin provides **18 hand-written AccessTree models**. These cover:

- **Coroutine primitives**: `coroutineScope`, `launch`, `withContext`
- **Scope functions**: `let`, `run`, `also`, `apply`, `with`, `synchronized`
- **Collection operations**: `forEach`, `map`, `filter`, `flatMap`
- **Builders**: `buildList`, `buildSet`, `buildMap`, `buildString`
- **Other**: `repeat`

Each model captures how the function forwards its arguments and invokes its lambda parameters, enabling accurate analysis through these standard patterns.

### Local Variable Pruning

Not all variables in a function's tree are relevant to callers. Local variables declared inside a function cannot be accessed from outside, so they are pruned when the tree is stored for interprocedural use.

The `MhpAccessTreeStorage` maintains two variants of each function's tree:

- **`full`** -- the complete tree with all accesses (used for the function's own analysis)
- **`pruned`** -- local variables removed (used when inlining this function at call sites)

A similar pruning applies at lambda boundaries: variables declared inside a lambda are removed from the lambda's tree, but captured variables from enclosing scopes are preserved.


## Plugin Registration

The plugin registers itself through the standard K2 compiler plugin mechanism:

```
MhpCompilerPluginRegistrar
  |
  +-- Creates MhpFindingsCollector (thread-safe report accumulator)
  |
  +-- [if reportFile configured] Registers MhpReportFlusher (IrGenerationExtension)
  |
  +-- Registers FirMhpExtensionRegistrar
        |
        +-- MhpAccessTreeStorage (FIR session component, per-function cache)
        |
        +-- MhpFindingsStorage (bridge to MhpFindingsCollector)
        |
        +-- FirMhpAdditionalCheckersExtension
              |
              +-- FirMhpFunctionChecker
              +-- FirMhpAnonymousFunctionChecker
```

The entry point is `MhpCompilerPluginRegistrar`, registered via `META-INF/services`. It creates shared infrastructure (the findings collector), then registers the FIR extension registrar which sets up the session-scoped components and checkers.

The plugin targets **K2 only** (`supportsK2 = true`) and operates entirely within the FIR phase. The sole use of `IrGenerationExtension` is as a lifecycle hook to flush the JSON report after analysis completes -- no IR transformation is performed.

> **Source**: `MhpCompilerPluginRegistrar.kt`, `FirMhpExtensionRegistrar.kt`, `FirMhpAdditionalCheckersExtension.kt`


## Report Dumping Strategy

The plugin produces analysis results through two independent output channels.

### Channel 1: Compiler Diagnostics

Data race findings are reported as standard K2 compiler warnings using the `DiagnosticReporter` API. Each `POSSIBLE_DATA_RACE` warning is attached to the source element where the access occurs, so IDEs display them inline.

For each race pair, two warnings are emitted -- one at each access site -- with a message describing the conflicting access. This is the primary output for interactive development.

Analysis failures (e.g., recursive functions, missing callees) emit `MHP_ANALYSIS_FAILED` warnings.

### Channel 2: JSON Report

When the `reportFile` compiler option is set, the plugin writes a structured JSON report containing the full analysis results. This is designed for batch processing, CI integration, and external tooling.

**Activation**: CLI option `reportFile=<path>` passed by the Gradle plugin or directly.

**Pipeline**:
```
FirMhpFunctionChecker / FirMhpAnonymousFunctionChecker
    |
    v
MhpFindingsCollector          (accumulates results during compilation, thread-safe)
    |
    v
MhpReportFlusher.generate()   (IrGenerationExtension, runs after FIR phase)
    |
    v
MhpReportWriter.writeReport() (serializes to JSON, writes to disk)
```

**Report structure** (abbreviated):
```json
{
  "version": "1.0",
  "tool": { "name": "kotlin-mhp-plugin", "version": "..." },
  "analysisTimestamp": "...",
  "functions": [
    {
      "fqName": "com.example.MyClass.myFunction",
      "location": { "file": "...", "startLine": 10 },
      "status": "analyzed",
      "findings": [
        {
          "ruleId": "POSSIBLE_DATA_RACE",
          "variable": { "accessPath": "list", "fqNames": ["..."] },
          "first":  { "message": "...", "location": {...}, "trace": [...] },
          "second": { "message": "...", "location": {...}, "trace": [...] }
        }
      ],
      "accessTree": "(scope scope-0 ...)"
    }
  ],
  "warnings": [],
  "summary": { "totalFunctions": 42, "analyzedFunctions": 40, "totalFindings": 3 }
}
```

Each function entry records its analysis status (`analyzed`, `skipped`, or `failed`), any findings, and the serialized AccessTree. Failed functions include `errorKey` and `errorDetail` for debugging.

### Gradle Plugin Integration

The `gradle-plugin/` submodule provides `MhpGradlePlugin`, a `KotlinCompilerPluginSupportPlugin` that:

1. Applies the compiler plugin artifact to Kotlin compilations
2. Exposes an `mhp { reportDirectory = ... }` extension for build scripts
3. Generates a report file path per compilation: `$targetName-$compilationName.json`

> **Source**: `report/MhpFindingsCollector.kt`, `report/MhpReportFlusher.kt`, `report/MhpReportWriter.kt`, `report/MhpReport.kt`, `gradle-plugin/`


## Tool Scripts

The `tools/` directory contains Python utilities for working with MHP JSON reports. These are independent of the compiler plugin and operate on the JSON output.

### `analyze_mhp_reports.py` -- Report Aggregation

Discovers and aggregates JSON reports from `reports/mhp/` (or a custom directory). Handles multi-module projects by merging reports and deduplicating findings across compilation units.

Commands:
- `--races` -- lists all detected data races with source locations
- `--show-function <name>` -- displays detailed analysis for a specific function
- `--dump-findings` -- exports findings to a standalone JSON file for downstream tools

### `verify_findings.py` -- LLM-Based Verification

Automates verification of data race findings using large language models. Connects to a running IntelliJ IDE via the MCP (Model Context Protocol) SSE interface and uses read-only IDE tools to provide code context to the LLM.

For each finding, the LLM inspects the surrounding code and returns a structured verdict:
- **TRUE_POSITIVE** -- the data race is real
- **FALSE_POSITIVE** -- the finding is spurious
- **UNCERTAIN** -- insufficient information to determine

Supports multiple models for cross-validation, resume on interruption, and parallel verification.

**Dependencies**: `litellm`, `mcp`, `pydantic` (see `requirements.txt`)

### `show_verdicts.py` -- Verdict Presentation

Reads the AI verification results and presents them in a human-readable format. Supports filtering by model, verdict type, and disagreement detection (where different models reach different conclusions).

### `utils.py` -- Shared Utilities

Common functions used by the other scripts:
- `finding_hash()` -- SHA256-based deduplication key for findings
- `aggregate_summaries()` -- per-model statistics aggregation

> **Source**: `tools/`
