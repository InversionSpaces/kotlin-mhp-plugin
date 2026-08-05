# MHP Analysis

May-Happen-in-Parallel (MHP) analysis determines which variable accesses may be executed in
parallel in a coroutine program. It is a conservative static analysis and may produce false
positives.

The model is based on the [`async`/`finish` analysis](https://web.cs.ucla.edu/~palsberg/paper/sas12.pdf).
Here, `launch` corresponds to `async`, while structured scopes provide `finish`-like joins.

## Access Tree

`AccessTree` is a simplified representation of a function. It retains control flow,
structured concurrency, calls, and variable accesses.

```kotlin
suspend fun test(list: MutableList<String>) {
    coroutineScope {
        launch {
            repeat(10) { list.add("a") }
        }
        launch { list.add("b") }
    }
}
```

Conceptual tree with calls shown as if they were inlined and metadata omitted:

```text
(scope S
  (seq
    (launch S current-context
      (repeat (unknown list)))
    (launch S current-context
      (unknown list))))
```

The actual `AccessTree` does not inline regular calls. It retains `Call` nodes, which are
resolved and interpreted by the MHP analysis.

### Nodes

| Node | Meaning |
|---|---|
| `Empty` | No relevant activity. |
| `Access(type, values)` | `READ`, `WRITE`, `THREAD_SAFE`, or `UNKNOWN` access. |
| `Call` | Resolved function call with argument mapping and call-site identity. |
| `Invoke` | Invocation of a callable parameter. |
| `Seq` | Children execute in order. |
| `Branch` | Mutually exclusive alternatives. |
| `Repeat` | A body that may execute multiple times. |
| `Scope` | Structured-concurrency join boundary. |
| `Launch` | Launched body with a scope and coroutine context. |
| `Context` | `withContext` boundary. |
| `Meta.Sources` | Source locations used for diagnostics and inlining traces. |
| `Meta.Locals` | Lexical locals that must not escape the subtree. |
| `Meta.Inlined` | In-place lambda body whose internal races are reported separately. |

Smart constructors remove empty wrappers and collapse sequences with zero or one child.

## Accesses and State

An `MHPAccess` contains:

- the accessed symbol or property path;
- its `AccessType`;
- coroutine scope and context;
- source locations across inlined calls.

`MHPState` contains three sets:

- `acs`: all accesses in the subtree;
- `par`: accesses that may remain active after the subtree;
- `mhp`: pairs that may happen in parallel.

Scope and context values may be `current` until replaced by a surrounding call, launch, or
context boundary.

## Analysis Rules

The analyzer evaluates the tree bottom-up. Let `A × B` denote the Cartesian product of access
sets.

### Leaves

```text
Empty:
    acs = {}, par = {}, mhp = {}

Access(type, values):
    acs = resolved tracked values, par = {}, mhp = {}
```

Tree-valued entries in an `Access` are executed in sequence with its direct accesses.

### Call

For a `Call`, the analyzer obtains the callee tree and binds its formal value and receiver
parameters to the actual arguments. Coroutine scopes and `CoroutineContext` values passed
through ordinary value parameters are substituted like other values. Call-site locations are
prepended to generated scope identifiers.

Callee states without tree-valued arguments are cached and substituted at each call site.
Calls with lambda or callable-reference arguments are interpreted directly so their trees can
be invoked in the correct lexical scope. A repeated recursive call site contributes an empty
state and a report warning.

#### Unknown Function Bodies

If no callee body or hardcoded model exists, the call is approximated as follows:

- every tracked receiver and argument may be accessed;
- duplicate references passed through several arguments produce one access;
- lambda and callable-reference arguments are assumed to run once, with unavailable
  parameters treated as unknown values;
- no additional launches, scopes, or context changes are invented beyond those already
  present in supplied callable bodies.

Accesses through known immutable or thread-safe types are marked safe. Other accesses retain
an unknown effect, which may race with reads or writes. This provides a conservative boundary
for library and cross-module calls without inventing concurrency that is not visible at the
call site.

### Invoke

For `Invoke`, a resolved tree-valued argument is bound and analyzed. An unresolved callable is
treated conservatively as accessing itself and its tracked arguments.

### Sequence and Branch

```text
seq(left, right):
    acs = left.acs ∪ right.acs
    par = left.par ∪ right.par
    mhp = left.mhp ∪ right.mhp ∪ (right.acs × left.par)

branch(left, right):
    acs = left.acs ∪ right.acs
    par = left.par ∪ right.par
    mhp = left.mhp ∪ right.mhp
```

A later access may execute in parallel with an earlier launched access. Different branches
are mutually exclusive, so no cross-branch pairs are added.

### Repeat

```text
repeat(child):
    acs = child.acs
    par = child.par
    mhp = child.mhp ∪ (child.acs × child.par)
```

The cross-product accounts for accesses that may execute in parallel across iterations.
Dynamic context instances are freshened before this rule, because each iteration may construct
a distinct dispatcher.

### Launch

```text
launch(scope, context, child):
    resolved = child with current scope and context replaced
    acs = resolved.acs
    par = resolved.acs
    mhp = resolved.mhp
```

All launched accesses may remain active alongside following code.

### Scope

```text
scope(S, child):
    acs = child.acs
    par = child.par excluding accesses launched in S
    mhp = child.mhp
```

Children launched in a structured scope complete before the scope returns.
`withContext` is modeled as both a context boundary and a structured scope, so its launched
children also join before following code.

### Context

```text
context(C, child):
    replace current context with C in acs, par, and mhp
```

Context identity is retained for the final race filter. A stable single-thread context can
therefore suppress pairs confined to the same dispatcher.

### Metadata

`Meta.Sources` prepends argument-specific or call-site source locations to every access.

`Meta.Locals` removes accesses to its locals from `acs` and `par`, but retains `mhp` pairs
already found inside the scope. Confined contexts rooted in escaping locals are freshened
before those locals are removed.

`Meta.Inlined` preserves `acs` and `par` but clears the child's `mhp`. Races internal to the
lambda are reported when the anonymous function itself is checked; its accesses still
participate in races introduced by the caller.

## Race Filtering

After a function is analyzed, an MHP pair becomes a possible data race only when:

1. both accesses have the same symbol/property path;
2. at least one access is `WRITE` or `UNKNOWN`;
3. both accesses are not confined to the same stable single-thread context.

`READ`/`READ`, `READ`/`THREAD_SAFE`, and `THREAD_SAFE`/`THREAD_SAFE` pairs do not race.
Unknown context identity is handled conservatively. General alias analysis is not performed.
