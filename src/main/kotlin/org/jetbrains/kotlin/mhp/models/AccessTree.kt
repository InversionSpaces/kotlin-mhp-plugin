package org.jetbrains.kotlin.mhp.models

import org.jetbrains.kotlin.fir.symbols.impl.FirFunctionSymbol
import org.jetbrains.kotlin.fir.symbols.impl.FirPropertySymbol

sealed class AccessTree(
    val children: List<AccessTree>,
) {
    sealed class Unary(
        val child: AccessTree,
    ) : AccessTree(listOf(child))

    data object Empty : AccessTree(emptyList())

    class Invoke private constructor(
        val symbol: ValueSymbol,
        val arguments: List<LocatedValue>,
        val location: Location,
    ) : AccessTree(emptyList()) {
        companion object {
            internal fun create(
                symbol: ValueSymbol,
                arguments: List<LocatedValue>,
                location: Location,
            ): Invoke = Invoke(symbol, arguments, location)
        }
    }

    class Call private constructor(
        val siteId: CallSiteId,
        val symbol: FirFunctionSymbol<*>,
        val arguments: CallArgumentMapping,
        val location: Location.Source,
    ) : AccessTree(emptyList()) {
        internal fun mapArguments(transform: (CallArgumentMapping) -> CallArgumentMapping): Call {
            val mappedArguments = transform(arguments)
            return if (mappedArguments === arguments) this else Call(siteId, symbol, mappedArguments, location)
        }

        companion object {
            internal fun create(
                symbol: FirFunctionSymbol<*>,
                arguments: CallArgumentMapping,
                location: Location.Source,
            ): Call =
                Call(
                    CallSiteId.create(symbol, location),
                    symbol,
                    arguments,
                    location,
                )
        }
    }

    class Access private constructor(
        val values: List<LocatedValue>,
        val type: AccessType,
    ) : AccessTree(emptyList()) {
        companion object {
            internal fun create(
                values: List<LocatedValue>,
                type: AccessType,
            ): AccessTree {
                val tracked = values.filter {
                    it.value is ArgumentValue.Value || it.value is ArgumentValue.Tree
                }
                return if (tracked.isEmpty()) Empty else Access(tracked, type)
            }
        }
    }

    class Seq private constructor(
        children: List<AccessTree>,
    ) : AccessTree(children) {
        companion object {
            internal fun create(children: List<AccessTree>): AccessTree = wrapOnlyMultiple(children) { Seq(it) }
        }
    }

    class Branch private constructor(
        branches: List<AccessTree>,
    ) : AccessTree(branches) {
        companion object {
            internal fun create(branches: List<AccessTree>): AccessTree = wrapOnlyMultiple(branches) { Branch(it) }
        }
    }

    class Repeat private constructor(
        child: AccessTree,
        val location: Location,
    ) : Unary(child) {
        companion object {
            internal fun create(
                child: AccessTree,
                location: Location,
            ): AccessTree = child as? Empty ?: Repeat(child, location)
        }
    }

    class Scope private constructor(
        child: AccessTree,
    ) : Unary(child) {
        companion object {
            internal fun create(child: AccessTree): AccessTree = child as? Empty ?: Scope(child)
        }
    }

    class Launch private constructor(
        val scope: CoroutineScope,
        val context: CoroutineContext,
        child: AccessTree,
    ) : Unary(child) {
        companion object {
            internal fun create(
                child: AccessTree,
                scope: CoroutineScope,
                context: CoroutineContext,
            ): AccessTree = child as? Empty ?: Launch(scope, context, child)
        }
    }

    class Context private constructor(
        val context: CoroutineContext,
        child: AccessTree,
    ) : Unary(child) {
        companion object {
            internal fun create(
                child: AccessTree,
                context: CoroutineContext,
            ): AccessTree = child as? Empty ?: Context(context, child)
        }
    }

    class Locals private constructor(
        val locals: Set<ValueSymbol>,
        child: AccessTree,
    ) : Unary(child) {
        companion object {
            internal fun create(
                child: AccessTree,
                locals: Set<ValueSymbol>,
            ): AccessTree =
                if (locals.isEmpty() || child is Empty) {
                    child
                } else {
                    Locals(locals, child)
                }
        }
    }

    fun <R> fold(combine: (node: AccessTree, foldedChildren: List<R>) -> R): R {
        val foldedChildren = children.map { it.fold(combine) }
        return combine(this, foldedChildren)
    }

    fun updateChildren(newChildren: List<AccessTree>): AccessTree =
        when (this) {
            is Empty ->
                this.also {
                    require(newChildren.isEmpty()) { "Empty node cannot have children" }
                }

            is Access ->
                this.also {
                    require(newChildren.isEmpty()) { "Access node cannot have children" }
                }

            is Invoke ->
                this.also {
                    require(newChildren.isEmpty()) { "Invoke node cannot have children" }
                }

            is Call ->
                this.also {
                    require(newChildren.isEmpty()) { "Call node cannot have children" }
                }

            is Seq -> seq(newChildren)
            is Branch -> branch(newChildren)
            is Repeat -> repeat(newChildren.single(), location)
            is Scope -> scope(newChildren.single())
            is Launch -> launch(newChildren.single(), scope, context)
            is Context -> context(newChildren.single(), context)
            is Locals -> locals(newChildren.single(), locals)
        }

    internal fun mapChildren(transform: (AccessTree) -> AccessTree): AccessTree {
        val mappedChildren = children.mapOrSelf(transform)
        return if (mappedChildren === children) this else updateChildren(mappedChildren)
    }

    fun render(): String {
        val lines: List<String> = fold { node, foldedChildren ->
            val marker = when (node) {
                is Empty -> "empty"

                is Access -> {
                    val vars = node.values.joinToString(", ") { it.value.render() }
                    "${node.type.name} access ($vars)"
                }

                is Invoke -> {
                    val args = node.arguments.joinToString(", ") { it.value.render() }
                    "call ${node.symbol.render()}($args)"
                }

                is Call -> "call ${node.symbol.callableId} ${node.arguments.render()}"

                is Branch -> "branch"
                is Launch -> "launch on ${node.scope.render()} in ${node.context.render()}"
                is Repeat -> "repeat"
                is Scope -> "scope"
                is Seq -> "seq"
                is Context -> "context ${node.context.render()}"
                is Locals -> {
                    val symbols = node.locals
                        .map { it.render() }
                        .sorted()
                        .joinToString(", ")
                    "meta locals [$symbols]"
                }
            }

            val children = foldedChildren.flatMap {
                it.mapIndexed { index, child ->
                    if (index == 0) "|-> $child" else "|   $child"
                }
            }

            listOf(marker) + children
        }

        return lines.joinToString("\n")
    }

    companion object {
        val empty: AccessTree get() = Empty

        fun access(
            values: List<LocatedValue>,
            type: AccessType,
        ): AccessTree = Access.create(values, type)

        fun invoke(
            symbol: ValueSymbol,
            arguments: List<LocatedValue>,
            location: Location,
        ): AccessTree = Invoke.create(symbol, arguments, location)

        fun call(
            symbol: FirFunctionSymbol<*>,
            arguments: CallArgumentMapping,
            location: Location.Source,
        ): AccessTree = Call.create(symbol, arguments, location)

        fun access(
            vararg children: LocatedValue,
            type: AccessType,
        ): AccessTree = access(children.toList(), type)

        fun branch(children: List<AccessTree>): AccessTree = Branch.create(children)

        fun branch(vararg children: AccessTree): AccessTree = Branch.create(children.toList())

        fun repeat(
            child: AccessTree,
            location: Location,
        ): AccessTree = Repeat.create(child, location)

        fun seq(vararg children: AccessTree): AccessTree = seq(children.toList())

        fun seq(children: List<AccessTree>): AccessTree = Seq.create(children)

        fun scope(child: AccessTree): AccessTree = Scope.create(child)

        fun launch(
            child: AccessTree,
            scope: CoroutineScope,
            context: CoroutineContext = CoroutineContext.Current,
        ): AccessTree = Launch.create(child, scope, context)

        fun context(
            child: AccessTree,
            context: CoroutineContext,
        ): AccessTree = Context.create(child, context)

        fun firLocals(
            child: AccessTree,
            locals: Set<FirPropertySymbol>,
        ): AccessTree = locals(child, locals.map { PropertyReference(null, it) }.toSet())

        fun locals(
            child: AccessTree,
            locals: Set<ValueSymbol>,
        ): AccessTree = Locals.create(child, locals)
    }

    abstract class Visitor<D, R> {
        fun visit(
            tree: AccessTree,
            data: D,
        ): R =
            when (tree) {
                Empty -> visitEmpty(data)
                is Access -> visitAccess(tree, data)
                is Branch -> visitBranch(tree, data)
                is Call -> visitCall(tree, data)
                is Context -> visitContext(tree, data)
                is Invoke -> visitInvoke(tree, data)
                is Launch -> visitLaunch(tree, data)
                is Locals -> visitLocals(tree, data)
                is Repeat -> visitRepeat(tree, data)
                is Scope -> visitScope(tree, data)
                is Seq -> visitSeq(tree, data)
            }

        abstract fun visitEmpty(data: D): R

        abstract fun visitAccess(
            access: Access,
            data: D,
        ): R

        abstract fun visitBranch(
            branch: Branch,
            data: D,
        ): R

        abstract fun visitCall(
            call: Call,
            data: D,
        ): R

        abstract fun visitContext(
            context: Context,
            data: D,
        ): R

        abstract fun visitInvoke(
            invoke: Invoke,
            data: D,
        ): R

        abstract fun visitLaunch(
            launch: Launch,
            data: D,
        ): R

        abstract fun visitLocals(
            locals: Locals,
            data: D,
        ): R

        abstract fun visitRepeat(
            repeat: Repeat,
            data: D,
        ): R

        abstract fun visitScope(
            scope: Scope,
            data: D,
        ): R

        abstract fun visitSeq(
            seq: Seq,
            data: D,
        ): R
    }
}

private fun filterChildren(children: List<AccessTree>): List<AccessTree> = children.filter { it !is AccessTree.Empty }

private fun <T> List<T>.mapOrSelf(transform: (T) -> T): List<T> {
    var result: MutableList<T>? = null

    forEachIndexed { index, value ->
        val mapped = transform(value)
        if (result == null && mapped !== value) {
            result = ArrayList<T>(size).apply {
                repeat(index) { add(this@mapOrSelf[it]) }
            }
        }
        result?.add(mapped)
    }

    return result ?: this
}

private fun wrapOnlyMultiple(
    children: List<AccessTree>,
    wrap: (List<AccessTree>) -> AccessTree,
): AccessTree =
    filterChildren(children).let {
        when {
            it.isEmpty() -> AccessTree.Empty
            it.size == 1 -> it.single()
            else -> wrap(it)
        }
    }
