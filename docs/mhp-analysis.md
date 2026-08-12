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

Conceptual tree with call effects expanded and tracking details omitted:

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
| `Locals` | Lexical locals whose identities belong to the subtree. |

## Accesses and State

Each access contains:

- the identity of the accessed value and its property path;
- the access kind;
- coroutine scope and context;
- source location, execution history, and value-flow history.

The analysis state contains three sets:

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

For a `Call`, the analyzer obtains the callee tree, resolves its value and receiver arguments,
and interprets the tree using those values. Coroutine scopes and contexts flow through
arguments in the same way. A repeated recursive call site contributes an empty state and a
report warning.

#### Unknown Function Bodies

If no callee body or known model exists, the call is approximated as follows:

- every tracked receiver and argument may be accessed;
- the same value passed through different arguments retains each value-flow history;
- lambda and callable-reference arguments are assumed to run once, with unavailable
  parameters ignored;
- no additional launches, scopes, or context changes are invented beyond those already
  present in supplied callable bodies.

Accesses through known immutable or thread-safe types are marked safe. Other accesses retain
an unknown effect, which may race with reads or writes. This provides a conservative boundary
for library and cross-module calls without inventing concurrency that is not visible at the
call site.

### Invoke

For `Invoke`, a resolved closure is analyzed using its captured values and invocation
arguments.

If no closure body is available, the invocation conservatively accesses the callable and
argument values that remain trackable.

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
    first = child with first-iteration identities
    next = child with next-iteration identities
    result = seq(first, next)
```

Two representative iterations account for accesses that may execute in parallel across loop
iterations. Values whose identity belongs to the loop are distinguished between them.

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

### Access History

Each access retains its source location, the calls or closures through which it executed, and
the arguments through which its value flowed. Execution and value flow remain separate, so 
captured access executed by a lambda is distinct from a value passed as a lambda argument.

### Value Identity

Lexical locals receive distinct identities across calls and loop iterations.

## Race Filtering

After a function is analyzed, an MHP pair becomes a possible data race only when:

1. both accesses refer to the same value instance and property path;
2. at least one access is `WRITE` or `UNKNOWN`;
3. both accesses are not confined to the same stable single-thread context.

`READ`/`READ`, `READ`/`THREAD_SAFE`, and `THREAD_SAFE`/`THREAD_SAFE` pairs do not race.
Unknown context identity is handled conservatively. General alias analysis is not performed.
