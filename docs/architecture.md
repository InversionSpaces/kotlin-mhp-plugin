# Architecture Overview

The plugin analyzes every named and anonymous function through three stages:

1. **FIR traversal** builds a simplified access tree.
2. **MHP analysis** finds accesses that may happen in parallel.
3. **Diagnostics** reports pairs that may represent data races.

When configured, the collected results are written to a JSON report after compilation.

## FIR Traversal

[`AccessBuildingVisitor`](../src/main/kotlin/org/jetbrains/kotlin/mhp/visitor/AccessBuildingVisitor.kt)
converts FIR into an `AccessTree`. The tree retains relevant control flow, coroutine structure,
variable accesses, function calls, and source locations.

The traversal also tracks property paths and lexical scopes. This distinguishes accesses to
different properties or object instances and prevents local variables from leaking into
surrounding analysis.

## Interprocedural Analysis

Function calls retain their callee and argument mapping in the access tree. During analysis,
the callee tree is loaded or built, its parameters are bound to the call arguments, and its
result is interpreted in the caller's scope. Reusable results are cached.

Lambdas and callable references are represented as tree-valued arguments. Their bodies are
interpreted when the corresponding callable parameter is invoked, preserving captured values
and argument flow.

Calls without an available body are approximated conservatively. The plugin also provides
models for common coroutine, standard-library, collection, and builder functions. Recursive
calls are cut off while preserving the analysis completed before the recursive edge.

## MHP Analysis

[`MhpAnalysisVisitor`](../src/main/kotlin/org/jetbrains/kotlin/mhp/visitor/MhpAnalysisVisitor.kt)
interprets the tree into a state containing:

- all accesses in the subtree;
- accesses that may still execute in parallel after the subtree execution;
- pairs of accesses that may be executed in parallel in the subtree.

Coroutine launches introduce parallel activity, while structured scopes join their children.
Branches, loops, and coroutine contexts refine how states are combined.

See [MHP Analysis](mhp-analysis.md) for the model and analysis rules.

## Diagnostics

Potentially parallel accesses are filtered using their access path, access kind, and coroutine
context. The plugin suppresses pairs known to be safe, including compatible reads and accesses
confined to the same single-thread context.

Each remaining pair produces compiler diagnostics at both access sites. The analysis uses
exact access paths and does not perform general alias analysis.

## Reporting

If `reportDirectory` is configured, the plugin writes one JSON report per Kotlin compilation.
Reports contain function analysis results, access trees, findings, source traces, warnings,
and summary counts. Different compilations may contain duplicate findings.
