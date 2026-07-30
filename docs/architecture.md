# Architecture Overview

FIR checker runs on each function declaration (including anonymous functions).
The following stages are performed:

1. **FIR Traversal** - builds an `AccessTree` modeling the function
2. **MHP Analysis** - folds `AccessTree` producing may-happen-in-parallel pairs of variable accesses
3. **Diagnostics Generation** - filters may-happen-in-parallel pairs, emits diagnostics

After the whole compilation, the plugin dumps the overall report to a JSON file.

## FIR Traversal

[`AccessBuildingVisitor`](../src/main/kotlin/org/jetbrains/kotlin/mhp/visitor/AccessBuildingVisitor.kt)
traverses FIR of the function body, building an `AccessTree` which captures only
the following code structures relevant for the MHP analysis:
- Control flow: `if/when`, `for/while`, `try/catch`
- Structured concurrency: `launch`, `withContext`, `coroutineScope`
- Variable accesses

Currently, reads and writes are not distinguished.
This can be refined in the future to reduce false positives.

Traversal is interprocedural, if a call to another function is encountered,
it is analyzed recursively (or retrieved from cache) and inlined into the current one
substituting actual arguments.
Similarly, anonymous function expressions are inlined.

Higher order functions are also supported to an extent.
For example:

```kotlin
fun higherOrder(
    arg: MutableList<String>, 
    f: (MutableList<String>) -> Unit
) = f(arg)

fun main() {
    val list = mutableListOf()
    higherOrder(list) { it.add("a") }
}
```

Result of analysis for `main` is the same as if it contained just `list.add("a")`.

If the body of a function is unavailable during the analysis,
it is assumed to access all of its arguments without 
doing anything concurrency-related.
Its lambda arguments are assumed to be invoked once with unknown arguments.

This naturally provides "base case" variable access.
For example, in `list.add("a")` call, we don't know the body
of `List#add`, so the call is interpreted as an access to `list` variable.

Additionally, results of the analysis are hard-coded for
a set of well-known stdlib/coroutines functions, e.g. `launch`,
`withContext`, `coroutineScope`, `repeat`, `map` and others.

In the future, we can develop a way for a developer to provide
such information for functions that can't be analyzed.
This can be done through special annotations or contracts, for example.

### Field-Sensitivity

During the analysis described above, field accesses are preserved when possible.
Variable accesses track not only the variable itself, but also
its field, which is being accessed (if any).
So the analysis distinguishes accesses to different fields of
the same class instance, for example.

### Data-Flow

Note that sometimes the analysis cannot statically determine
what exact variable is accessed, passed as an argument, etc.
For example:

```kotlin
fun main() {
    val list1 = mutableListOf("a")
    val list2 = mutableListOf("b")
    foo(if (TODO()) list2 else list1)
}
```

Here `if (TODO()) list2 else list1` is essentially dropped 
as an unknown variable and the analysis continues.
Model can be improved by somehow tracking data-flow in such cases.
For example, we can operate on sets of possible variables instead of just one.

### Local Variables

Each scope (loop body, branch, lambda) can declare local variables.
The plugin tracks them to avoid two kinds of false reports:

- **Local name collisions**: a variable declared inside a loop is a fresh
  instance on each iteration. So it cannot race with itself from a different iteration.
  It can create a data race inside the loop body, however.

- **Callee internals leaking to callers**: when a function's tree is inlined at a
  call site, its local variables are stripped. 
  Callee local variable cannot race with another instance of itself
  from a different call site in the same caller.
  Also, data races on a callee's locals are the callee's own problem, 
  and they will be reported when the callee itself is analyzed.

## MHP Analysis

May-Happen-in-Parallel (MHP) [analysis](../src/main/kotlin/org/jetbrains/kotlin/mhp/analysis/mhp.kt)
folds the `AccessTree` of a function and produces pairs of variable accesses
that potentially may happen in parallel.
The analysis is an over-approximation, so it may produce false positives.

MHP model in details: [mhp-analysis.md](mhp-analysis.md)

## Diagnostics Generation

The resulting MHP pairs are filtered to get possible data races:
- The same variable has to be accessed in the pair
- At least one access has to be `WRITE` or `UNKNOWN`; two `READ` accesses cannot race
- Coroutine contexts where accesses happen are different, or it is the same, but without single-thread confinement (not implemented yet)

Here the plugin can be extended with aliasing analysis to ease
the first condition above, allowing variables that are potentially aliases.
This could allow detecting more possible data races.

The plugin generates a compiler diagnostic for each access in each pair that passes the filter.

## Final Report Dumping

After the FIR compilation stage, the plugin dumps the results of the analysis to a JSON file, if configured.
Report includes `AccessTree`s for functions, found possible data races and internal errors of the plugin.
Note that the plugin is rerun for each compilation target individually,
so a report is generated also for each target.
Reports can contain duplicate results.
Use tool scripts to analyze them: [TODO]
