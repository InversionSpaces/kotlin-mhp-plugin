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
        val args: List<ArgumentValue>,
    ) : AccessTree(emptyList()) {
        companion object {
            internal fun create(
                symbol: ValueSymbol,
                args: List<ArgumentValue>,
            ): Invoke = Invoke(symbol, args)
        }
    }

    class Call private constructor(
        val siteId: CallSiteId,
        val symbol: FirFunctionSymbol<*>,
        val arguments: CallArgumentMapping,
        val location: Location,
    ) : AccessTree(emptyList()) {
        internal fun replaceArguments(arguments: CallArgumentMapping): Call = Call(siteId, symbol, arguments, location)

        companion object {
            internal fun create(
                symbol: FirFunctionSymbol<*>,
                arguments: CallArgumentMapping,
                location: Location,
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
        val vars: List<ArgumentValue>,
        val type: AccessType,
    ) : AccessTree(emptyList()) {
        companion object {
            internal fun create(
                vars: List<ArgumentValue>,
                type: AccessType,
            ): AccessTree {
                val tracked = vars.filter {
                    it is ArgumentValue.Reference || it is ArgumentValue.Tree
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
            internal fun create(branches: List<AccessTree>): AccessTree = wrapNonEmpty(branches) { Branch(it) }
        }
    }

    class Repeat private constructor(
        child: AccessTree,
    ) : Unary(child) {
        companion object {
            internal fun create(child: AccessTree): AccessTree = child as? Empty ?: Repeat(child)
        }
    }

    class Scope private constructor(
        val scope: ScopeId,
        child: AccessTree,
    ) : Unary(child) {
        companion object {
            internal fun create(
                child: AccessTree,
                scope: ScopeId,
            ): AccessTree = child as? Empty ?: Scope(scope, child)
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

    sealed class Meta(
        child: AccessTree,
    ) : Unary(child) {
        class Sources private constructor(
            val sources: Map<ValueSymbol, ResolvedSource>,
            val defaultSource: ResolvedSource,
            child: AccessTree,
        ) : Meta(child) {
            companion object {
                internal fun create(
                    child: AccessTree,
                    sources: Map<ValueSymbol, ResolvedSource>,
                    defaultSource: ResolvedSource,
                ): AccessTree = child as? Empty ?: Sources(sources, defaultSource, child)
            }
        }

        class Locals private constructor(
            val locals: Set<ValueSymbol>,
            child: AccessTree,
        ) : Meta(child) {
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

        class Inlined private constructor(
            child: AccessTree,
        ) : Meta(child) {
            companion object {
                internal fun create(child: AccessTree): AccessTree = child as? Empty ?: Inlined(child)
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
            is Repeat -> repeat(newChildren.single())
            is Scope -> scope(newChildren.single(), scope)
            is Launch -> launch(newChildren.single(), scope, context)
            is Context -> context(newChildren.single(), context)
            is Meta.Sources -> sources(newChildren.single(), sources, defaultSource)
            is Meta.Locals -> locals(newChildren.single(), locals)
            is Meta.Inlined -> inlined(newChildren.single())
        }

    fun render(): String {
        val lines: List<String> = fold { node, foldedChildren ->
            val marker = when (node) {
                is Empty -> "empty"

                is Access -> {
                    val vars = node.vars.joinToString(", ") { it.render() }
                    "${node.type.name} access ($vars)"
                }

                is Invoke -> {
                    val args = node.args.joinToString(", ") { it.render() }
                    "call ${node.symbol.render()}($args)"
                }

                is Call -> "call ${node.symbol.callableId} ${node.arguments.render()}"

                is Branch -> "branch"
                is Launch -> "launch on ${node.scope.render()} in ${node.context.render()}"
                is Repeat -> "repeat"
                is Scope -> "scope ${node.scope.render()}"
                is Seq -> "seq"
                is Context -> "context ${node.context.render()}"
                is Meta.Sources -> {
                    val entries = node.sources.entries.joinToString(", ") {
                        "${it.key.render()} -> ${it.value.source}"
                    }
                    "meta sources [$entries] @ ${node.defaultSource.source}"
                }

                is Meta.Locals -> {
                    val symbols = node.locals.joinToString(", ") { it.render() }
                    "meta locals [$symbols]"
                }

                is Meta.Inlined -> "meta inlined"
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

    fun pruneFirProperties(properties: Set<FirPropertySymbol>): AccessTree =
        pruneProperties { it.isPropertyIn(properties) }

    private fun pruneProperties(shouldPrune: (ValueSymbol) -> Boolean): AccessTree {
        fun ArgumentValue.shouldPrune(): Boolean = this is ArgumentValue.Reference && shouldPrune(this.symbol)

        return fold { node, foldedChildren ->
            when (node) {
                is Access -> access(node.vars.filterNot { it.shouldPrune() }, node.type)
                is Invoke ->
                    invoke(
                        node.symbol,
                        node.args.map {
                            if (it.shouldPrune()) {
                                ArgumentValue.Irrelevant
                            } else {
                                it
                            }
                        },
                    )

                is Call -> node.replaceArguments(node.arguments.pruneProperties(shouldPrune))

                is Meta.Sources -> {
                    val filtered = node.sources.filterKeys { !shouldPrune(it) }
                    sources(foldedChildren.single(), filtered, node.defaultSource)
                }

                is Meta.Locals -> {
                    val filtered = node.locals.filterNot { shouldPrune(it) }.toSet()
                    locals(foldedChildren.single(), filtered)
                }

                else -> node.updateChildren(foldedChildren)
            }
        }
    }

    companion object {
        fun access(
            vars: List<ArgumentValue>,
            type: AccessType,
        ): AccessTree = Access.create(vars, type)

        fun invoke(
            symbol: ValueSymbol,
            args: List<ArgumentValue>,
        ): AccessTree = Invoke.create(symbol, args)

        fun call(
            symbol: FirFunctionSymbol<*>,
            arguments: CallArgumentMapping,
            location: Location,
        ): AccessTree = Call.create(symbol, arguments, location)

        fun access(
            vararg children: ArgumentValue,
            type: AccessType,
        ): AccessTree = access(children.toList(), type)

        fun branch(children: List<AccessTree>): AccessTree = Branch.create(children)

        fun repeat(child: AccessTree): AccessTree = Repeat.create(child)

        fun seq(vararg children: AccessTree): AccessTree = seq(children.toList())

        fun seq(children: List<AccessTree>): AccessTree = Seq.create(children)

        fun scope(
            child: AccessTree,
            scope: ScopeId,
        ): AccessTree = Scope.create(child, scope)

        fun launch(
            child: AccessTree,
            scope: CoroutineScope,
            context: CoroutineContext = CoroutineContext.Current,
        ): AccessTree = Launch.create(child, scope, context)

        fun context(
            child: AccessTree,
            context: CoroutineContext,
        ): AccessTree = Context.create(child, context)

        fun sources(
            child: AccessTree,
            sources: Map<ValueSymbol, ResolvedSource>,
            defaultSource: ResolvedSource,
        ): AccessTree = Meta.Sources.create(child, sources, defaultSource)

        fun firLocals(
            child: AccessTree,
            locals: Set<FirPropertySymbol>,
        ): AccessTree = locals(child, locals.map { ValueSymbol.rootProperty(it) }.toSet())

        fun locals(
            child: AccessTree,
            locals: Set<ValueSymbol>,
        ): AccessTree = Meta.Locals.create(child, locals)

        fun inlined(child: AccessTree): AccessTree = Meta.Inlined.create(child)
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
                is Meta.Inlined -> visitInlined(tree, data)
                is Meta.Locals -> visitLocals(tree, data)
                is Meta.Sources -> visitSources(tree, data)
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

        abstract fun visitInlined(
            inlined: Meta.Inlined,
            data: D,
        ): R

        abstract fun visitLocals(
            locals: Meta.Locals,
            data: D,
        ): R

        abstract fun visitSources(
            sources: Meta.Sources,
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

private fun wrapNonEmpty(
    children: List<AccessTree>,
    wrap: (List<AccessTree>) -> AccessTree,
): AccessTree =
    filterChildren(children).let {
        if (it.isEmpty()) AccessTree.Empty else wrap(it)
    }
