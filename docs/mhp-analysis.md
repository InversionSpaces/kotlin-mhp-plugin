# MHP Analysis

May-Happen-in-Parallel analysis is performed on `AccessTree` representation
of a function source code to determine variable accesses that potentially may happen in parallel.

## Access Tree

`AccessTree` is a tree representation of a function code which captures
information relevant to MHP analysis, in particular:
- Control flow structure: branches and loops
- Structured concurrency information: coroutine scopes, coroutine contexts, launches
- Variable accesses

Note that this representation is an "inlined" one, i.e.,
it does not contain calls to other functions; 
their bodies are inlined into the tree with
arguments substituted correspondingly and local
variables pruned as they are irrelevant for the analysis of the caller.
However, there is a representation for a call to a lambda parameter.
Recursive functions are not considered.

The algorithm for generating this representation is ommitted for brevity.

### Example

```kotlin
suspend fun test(list: MutableList<String>) {
    coroutineScope {
        launch {
            repeat(10) {
                list.add("a")
            }
        }
        launch { list.add("b") }
    }
}
```

Simplified access tree (meta nodes omitted for clarity):

```
(scope scope-0
  (seq
    (launch scope-0
      (repeat
        (access list)))
    (launch scope-0
      (access list))))
```

### Node Types

#### Leaf Nodes

#### `Empty`

Represents absence of any relevant activity. 
Produced for functions with no variable accesses, empty blocks, or as a result of pruning.
Mostly for algebraic completeness.

#### `Access`

Contains a list of references identifying which variables are accessed. 
Does not distinguish reads from writes.

```kotlin
x = 1           // (access x)
list.add("a")   // (access list)
```

#### `Invoke`

A call to a lambda parameter whose body is not yet known. 
Stores the parameter reference and the arguments passed to the call.

```kotlin
fun helper(action: () -> Unit) { 
    action() // (invoke action)
}
```

#### Control Flow Nodes

#### `Seq`

Sequential composition. Children execute one after another, in order.
Produced from blocks and statement sequences.

```kotlin
list.add("a")
list.add("b")
// (seq (access list) (access list))
```

#### `Branch`

Mutually exclusive alternatives. 
Produced from `if`/`when` expressions.
Each branch is a child.

```kotlin
if (flag) list.add("a") else list.add("b")
// (branch (access list) (access list))
```

#### `Repeat`

Loop body that may execute zero or more times.

```kotlin
repeat(10) { list.add(i) }
// (repeat (access list))
```

#### Coroutine Nodes

#### `Scope`

Boundary of a `coroutineScope { }` block. Carries a scope identifier. 
During MHP analysis, the scope boundary acts as a synchronization point: 
accesses launched inside the scope are completed by its end.

```kotlin
coroutineScope { 
    // code
}
// (scope scope-0 <code-tree>)
```

#### `Launch`

A coroutine launch. The child tree represents the launched coroutine body.
Carries a scope identifier indicating which scope the coroutine belongs to. 
During MHP analysis, the coroutine body is considered to possibly execute
concurrently with the code following the launch.

```kotlin
coroutineScope {
    launch {
        // code
    }
}
// (scope scope-0 (launch scope-0 <code-tree>))
```

#### `Context`

Represents `withContext` block. Carries a context reference.
Used after the analysis to check if context is single-threaded,
so a data race is not possible.

```kotlin
withContext(Dispatchers.IO) {
    // code
}
// (context Dispatchers.IO <code-tree>)
```

#### Meta Nodes

Meta nodes carry auxiliary information about the source code
to avoid irrelevant results and aid in diagnostics reporting.

#### `Meta.Sources`

Created where a call to another function is inlined.
Stores a reference to the call source, so later a call trace
could be reconstructed for a data race access.

```kotlin
fun helper(list: MutableList<String>) {
    list.add("a")
}

fun test() {
    val list = mutableListOf<String>()
    helper(list) // Meta.Sources is created here for the call
}
```

#### `Meta.Locals`

Defines a scope for local variables.
Used to distinguish between the following cases:

```kotlin
suspend fun CoroutineScope.test() {
    // This is a data race on `list`
    val list = mutableListOf<String>()
    repeat(10) {
        launch {
            list.add("a")
        }
    }
    // This is not a data race
    repeat(10) {
        // Meta.Locals(list) is created here
        val list = mutableListOf<String>()
        launch {
            list.add("a")
        }
    }
}
```

#### `Meta.Inlined`

Wraps an inlined in-place given lambda body to avoid
getting may-happen-in-parallel pairs from it.
They are collected and reported during the analysis of the lambda itself.

## MHP Analysis Algorithm

The analysis is a bottom-up fold over the `AccessTree`.
Each node produces an `MHPState`, and parent nodes combine
their children's states according to the node semantics.

### Access

An `MHPAccess` represents single variable access with its concurrency context.
It has the following fields:

- `symbol`: which variable is accessed 
- `scope`: which coroutine scope this access belongs to
- `context`: which coroutine context it happens in
- `trace`: source locations for diagnostic reporting across inlined calls

The `scope` and `context` can be set to a special `current` value,
designating that the actual value is determined up in the call stack.
For example:

```kotlin
suspend fun foo(list: MutableList<String>) {
    // This access has `current` scope and context,
    // the actual values are determined by the caller
    list.add("a")
}
```

We define `MHPAccess#replaceCurrentScope(scope)` 
and `MHPAccess#replaceCurrentContext(context)`
to replace `current` values with actual ones.
Those operations do nothing if 
the value of `scope` or `context` is not `current`.

We also define `MHPAccess#addTrace(sources, defaultSource)` 
to add source locations to the `trace`.

All those operations are also extended to pairs of `MHPAccess`s.

### State

The analysis state consists of the following `MHPAccess` sets:
- `acs`: all accesses happening in the code represented by the tree
- `par`: accesses that could happen in parallel, possibly after the code represented by the tree is executed
- `mhp`: pairs of accesses that may happen in parallel in the code represented by the tree

### Analysis Rules

Below are the rules of combining children's states (if any)
to get the resulting tree's state for each node type.

#### `Empty`

```
Empty:
    acs = {}
    par = {}
    mhp = {}
```

#### `Access`

```
Access(vars):
    acs = vars.map { MHPAccess(it) }
    par = {}
    mhp = {}
```

#### `Invoke`

```
Invoke(symbol, args):
    acs = { MHPAccess(symbol) } union args.map { MHPAccess(it) }
    par = {}
    mhp = {}
```

Assume that lambda accesses all its arguments.

#### `Seq`

```
Seq(children):
    children.fold(
        acs = {}, par = {}, mhp = {}
    ) { child ->
        acs = acs union child.acs
        par = par union child.par
        mhp = mhp union child.mhp union (acs crossProduct child.par)
    }
```

The interesting part is `(acs crossProduct child.par)`:
if variable access is launched from the previous child,
it may happen in parallel with access from the current child.

#### `Branch`

```
Branch(children):
    children.fold(
        acs = {}, par = {}, mhp = {}
    ) { child ->
        acs = acs union child.acs
        par = par union child.par
        mhp = mhp union child.mhp
    }
```

Either branch can execute, but they are mutually exclusive,
so accesses from different branches cannot happen in parallel.

#### `Repeat`

```
Repeat(child):
    acs = child.acs
    par = child.par
    mhp = child.mhp union (child.acs crossProduct child.par)
```

Conservatively assume that the loop body may execute multiple times,
so its body may happen in parallel with itself from the previous iteration.

#### `Launch`

```
Launch(scope, child):
    newAcs = child.acs.map { it.replaceCurrentScope(scope) }
    acs = newAcs
    par = newAcs
    mhp = child.mhp.map { it.replaceCurrentScope(scope) }
```

All accesses move into `par` set as they now can
run concurrently with everything that follows.

#### `Scope`

```
Scope(scopeId, child):
    acs = child.acs
    par = child.par.filter { a.scope != scopeId }
    mhp = child.mhp
```

A scope guarantees all accesses launched within it
will be completed before the scope ends.

#### `Context`

```
Context(context, child):
    acs = child.acs.map { it.replaceCurrentContext(context) }
    par = child.par.map { it.replaceCurrentContext(context) }
    mhp = child.mhp.map { it.replaceCurrentContext(context) }
```

Assigns a concrete coroutine context to accesses that had `current` context.

#### `Meta.Sources`

```
Meta.Sources(sources, defaultSource, child):
    acs = child.acs.map { it.addTrace(sources, defaultSource) }
    par = child.par.map { it.addTrace(sources, defaultSource) }
    mhp = child.mhp.map { it.addTrace(sources, defaultSource) }
```

Attaches source locations to accesses for diagnostic trace reporting.

#### `Meta.Locals`

```
Meta.Locals(locals, child):
    acs = child.acs.filter { it !in locals }
    par = child.par.filter { it !in locals }
    mhp = child.mhp
```

Removes local variables from `acs` and `par` because
they are irrelevant for the analysis higher in the tree.
Already gathered `mhp` pairs are kept because they
may contain potential data races on local variables.

#### `Meta.Inlined`

```
Meta.Inlined(child):
    acs = child.acs
    par = child.par
    mhp = {}
```

Clears `mhp` pairs from the inlined lambda body.
They are analyzed and reported during the analysis of the lambda itself.
