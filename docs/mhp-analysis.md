# MHP Analysis

May-Happen-in-Parallel analysis is performed on a simplified representation
of a function source code to determine variable accesses that potentially may happen in parallel.

## Reference Note

Idea described in this document is largely based on the [paper](https://web.cs.ucla.edu/~palsberg/paper/sas12.pdf).
The `async`/`finish` concurency model in the paper corresponds to structural concurency
and `kotlinx.coroutines` with `launch`/`coroutineScope` in particular.

An important difference is that in the paper, 
static analysis is intraprocudural and handles calls to other functions 
by reusing analysis results for their bodies.
We found out that it is hard to take a similar approach in
the presence of higher-order functions and lambdas.
So we decided to inline all calls instead.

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
        (unknown list)))
    (launch scope-0
      (unknown list))))
```

### Node Types

#### Leaf Nodes

#### `Empty`

Represents absence of any relevant activity. 
Produced for functions with no variable accesses, empty blocks, or as a result of pruning.
Mostly for algebraic completeness.

#### `Access`

Contains an `AccessType` and a list of references identifying which variables
are accessed. The enum values are `READ`, `WRITE`, and `UNKNOWN`. `UNKNOWN` is
used when a call may access an argument but its implementation is unavailable.

```kotlin
val y = x       // (read x)
x = 1           // (write x)
list.add("a")   // (unknown list), if the callee cannot be analyzed
```

#### `Invoke`

A call to a lambda parameter whose body is not yet known. 
Stores the parameter reference and the arguments passed to the call.

```kotlin
fun helper(action: (MutableList<String>) -> Unit, list: MutableList<String>) {
    action(list) // (invoke action list)
}
```

#### Control Flow Nodes

#### `Seq`

Sequential composition. Children execute one after another, in order.
Produced from blocks and statement sequences.

```kotlin
list.add("a")
list.add("b")
// (seq (unknown list) (unknown list))
```

#### `Branch`

Mutually exclusive alternatives. 
Produced from `if`/`when` expressions.
Each branch is a child.

```kotlin
if (flag) list.add("a") else list.add("b")
// (branch (unknown list) (unknown list))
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
    repeat(10) { // (locals list) is generated for this lexical scope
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

```kotlin
suspend fun callTwice(
    action: suspend () -> Unit
) {
    action()
    action()
}

// test function access tree:
// (seq (inlined <action-access-tree>) (inlined <action-access-tree>))
suspend fun test(
    list: MutableList<String>
) = callTwice { 
    // action lambda code
}
```

## Analysis Algorithm

The analysis is a bottom-up fold over the `AccessTree`.
Each node produces an `MHPState`, and parent nodes combine
their children's states according to the node semantics.

### Access

An `MHPAccess` represents single variable access with its concurrency context.
It has the following fields:

- `symbol`: which variable is accessed 
- `type`: the `AccessType` enum value (`READ`, `WRITE`, or `UNKNOWN`)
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

The analysis state `MHPState` consists of the following `MHPAccess` sets:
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
Access(type, vars):
    acs = vars.map { MHPAccess(it, type) }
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
Also, record access to the lambda itself.

#### `Seq`

```
Seq(children):
    children.fold(
        acs = {}, par = {}, mhp = {}
    ) { child ->
        acs = acs union child.acs
        par = par union child.par
        mhp = mhp union child.mhp union (child.acs crossProduct par)
    }
```

The interesting part is `(child.acs crossProduct par)`:
if variable access is launched from the previous child,
it may happen in parallel with access from the current child.

**Example:**

```kotlin
suspend fun test(
    list: MutableList<String>
) = coroutineScope {
    // first child: acs = {A}, par = {A}, mhp = {}
    launch { 
        list.add("a") // access A
    }
    // second child: acs = {B}, par = {}, mhp = {}
    list.add("b") // access B
    // seq result: acs = {A, B}, par = {A}, mhp = {(A, B)}
}
```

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

**Example:**

```kotlin
suspend fun test(
    condition: Boolean,
    list: MutableList<String>
) = coroutineScope {
    if (condition) {
        // first child: acs = {A}, par = {A}, mhp = {}
        launch { 
            list.add("a") // access A
        } 
    } else {
        // second child: acs = {B}, par = {B}, mhp = {}
        launch {
            list.add("b") // access B
        }
    }
    // branch result: acs = {A, B}, par = {A, B}, mhp = {}
}
```

#### `Repeat`

```
Repeat(child):
    acs = child.acs
    par = child.par
    mhp = child.mhp union (child.acs crossProduct child.par)
```

Conservatively assume that the loop body may execute multiple times,
so its body may happen in parallel with itself from the previous iteration.

**Example:**

```kotlin
fun test(
    val list: MutableList<String>
) = coroutineScope {
    repeat(10) {
        // child: acs = {A}, par = {A}, mhp = {}
        launch {
            list.add("a") // access A
        }
    }
    // repeat result: acs = {A}, par = {A}, mhp = {(A, A)}
}
```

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

**Example:**

```kotlin
suspend fun test(
    list: MutableList<String>
) = coroutineScope { // scope S
    launch {
        // child: acs = {A}, par = {}, mhp = {}
        list.add("a") // access A, scope = current
    }
    // launch result: acs = {A'}, par = {A'}, mhp = {}
    // where A' = A.replaceCurrentScope(S)
}
```

#### `Scope`

```
Scope(scopeId, child):
    acs = child.acs
    par = child.par.filter { a.scope != scopeId }
    mhp = child.mhp
```

A scope guarantees all accesses launched within it
will be completed before the scope ends.

**Example:**

```kotlin
suspend fun test(
    list: MutableList<String>
) {
    coroutineScope {
        launch {
            list.add("a") // access A
        }
        // child: acs = {A}, par = {A}, mhp = {}
    }
    // scope result: acs = {A}, par = {}, mhp = {}
    
    list.add("b") // access B
}
```

Note that pair `(A, B)` will not be generated in `mhp` in the final result here,
because handling of the scope node cleared `A` from the `par` set.

#### `Context`

```
Context(context, child):
    acs = child.acs.map { it.replaceCurrentContext(context) }
    par = child.par.map { it.replaceCurrentContext(context) }
    mhp = child.mhp.map { it.replaceCurrentContext(context) }
```

Assigns a concrete coroutine context to accesses that had `current` context.

**Example:**

```kotlin
suspend fun test(
    list: MutableList<String>
) {
    withContext(Dispatchers.IO) {
        list.add("a") // access A, context = current
    }
    // context result: acs = {A'}, par = {}, mhp = {}
    // where A' = A.replaceCurrentContext(Dispatchers.IO)
}
```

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

**Example:**

```kotlin
suspend fun test() = coroutineScope {
    repeat(10) { // (locals list) is created for this lexical scope
        val list = mutableListOf<String>()
        launch {
            list.add("a") // access A
        }
        // locals result: acs = {}, par = {}, mhp = {}
    }
}
```

Note that access `A` is not propagated up because 
it is erased during handling of the `Meta.Locals` node.
So handling of `repeat` does not generate `(A, A)` pair in `mhp`,
which is correct, because `list` is freshly created for each iteration.

#### `Meta.Inlined`

```
Meta.Inlined(child):
    acs = child.acs
    par = child.par
    mhp = {}
```

Clears `mhp` pairs from the inlined lambda body.
They are analyzed and reported during the analysis of the lambda itself.

**Example:**

```kotlin
suspend fun callTwice(
    action: suspend () -> Unit
) {
    action()
    action()
}

// test function access tree:
// (seq (inlined <action-access-tree>) (inlined <action-access-tree>))
suspend fun test(
    list: MutableList<String>
) = callTwice { // lambda action
    coroutineScope {
        launch { list.add("a") } // access A
        launch { list.add("b") } // access B
    }
}
```

Data race pair `(A, B)` is not dropped for `test` function here
after inlining `callTwice` and the lambda `action` body.
Instead, it is analyzed and reported during the analysis of the lambda itself.

## Interpreting Results

After analysis of a function body is done and `MHPState` is obtained,
the `mhp` set can be examined to find potential data races.
If the set contains a pair of accesses to the same variable
in different coroutine contexts or in the same non-single-threaded one,
it is a potential data race unless both accesses have type `READ`.

The MHP analysis can be extended here with an aliasing analysis,
to search for potentially aliased variables in the `mhp` set
instead of looking for literally the same variable.
