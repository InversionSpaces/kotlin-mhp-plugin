package org.jetbrains.kotlin.mhp.models

import org.jetbrains.kotlin.fir.symbols.impl.FirFunctionSymbol
import org.jetbrains.kotlin.fir.symbols.impl.FirPropertySymbol

sealed class AccessTree(
    val children: List<AccessTree>,
) {
    data object Empty : AccessTree(emptyList())

    class Invoke(
        val symbol: ValueSymbol,
        val args: List<ArgumentValue>,
    ) : AccessTree(emptyList())

    class Call(
        val symbol: FirFunctionSymbol<*>,
        val arguments: CallArgumentMapping,
        val location: Location,
    ) : AccessTree(emptyList())

    class Access(
        val vars: List<ArgumentValue>,
    ) : AccessTree(emptyList())

    class Seq(
        children: List<AccessTree>,
    ) : AccessTree(children)

    class Branch(
        branches: List<AccessTree>,
    ) : AccessTree(branches)

    class Repeat(
        children: List<AccessTree>,
    ) : AccessTree(children)

    class Scope(
        val scope: ScopeId,
        child: AccessTree,
    ) : AccessTree(listOf(child))

    class Launch(
        val scope: CoroutineScope,
        child: AccessTree,
    ) : AccessTree(listOf(child))

    class Context(
        val context: CoroutineContext,
        child: AccessTree,
    ) : AccessTree(listOf(child))

    sealed class Meta(
        child: AccessTree,
    ) : AccessTree(listOf(child)) {
        class Sources(
            val sources: Map<ValueSymbol, ResolvedSource>,
            val defaultSource: ResolvedSource,
            child: AccessTree,
        ) : Meta(child)

        class Locals(
            val locals: Set<ValueSymbol>,
            child: AccessTree,
        ) : Meta(child)

        class Inlined(
            child: AccessTree,
        ) : Meta(child)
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
            is Repeat -> repeat(newChildren)
            is Scope -> scope(newChildren.single(), scope)
            is Launch -> launch(newChildren.single(), scope)
            is Context -> context(newChildren.single(), context)
            is Meta.Sources -> sources(newChildren.single(), sources, defaultSource)
            is Meta.Locals -> locals(newChildren.single(), locals)
            is Meta.Inlined -> inlined(newChildren.single())
        }

    fun render(): String {
        val lines: List<String> =
            fold { node, foldedChildren ->
                val marker =
                    when (node) {
                        is Empty -> "empty"

                        is Access -> {
                            val vars = node.vars.joinToString(", ") { it.render() }
                            "access ($vars)"
                        }

                        is Invoke -> {
                            val args = node.args.joinToString(", ") { it.render() }
                            "call ${node.symbol.render()}($args)"
                        }

                        is Call -> "call ${node.symbol.callableId} ${node.arguments.render()}"

                        is Branch -> "branch"
                        is Launch -> "launch on ${node.scope.render()}"
                        is Repeat -> "repeat"
                        is Scope -> "scope ${node.scope.render()}"
                        is Seq -> "seq"
                        is Context -> "context ${node.context.render()}"
                        is Meta.Sources -> {
                            val entries =
                                node.sources.entries.joinToString(", ") {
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

                val children =
                    foldedChildren.flatMap {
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
                is Access -> access(node.vars.filterNot { it.shouldPrune() })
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

                is Call -> call(node.symbol, node.arguments.pruneProperties(shouldPrune), node.location)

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
        fun access(vars: List<ArgumentValue>): AccessTree {
            val tracked =
                vars.filter {
                    it is ArgumentValue.Reference || it is ArgumentValue.Tree
                }
            return if (tracked.isEmpty()) Empty else Access(tracked)
        }

        fun invoke(
            symbol: ValueSymbol,
            args: List<ArgumentValue>,
        ): AccessTree = Invoke(symbol, args)

        fun call(
            symbol: FirFunctionSymbol<*>,
            arguments: CallArgumentMapping,
            location: Location,
        ): AccessTree = Call(symbol, arguments, location)

        private fun filterChildren(children: List<AccessTree>): List<AccessTree> = children.filter { it !is Empty }

        private fun wrapOnlyMultiple(
            children: List<AccessTree>,
            wrap: (List<AccessTree>) -> AccessTree,
        ): AccessTree =
            filterChildren(children).let {
                when {
                    it.isEmpty() -> Empty
                    it.size == 1 -> it.single()
                    else -> wrap(it)
                }
            }

        private fun wrapNonEmpty(
            children: List<AccessTree>,
            wrap: (List<AccessTree>) -> AccessTree,
        ): AccessTree =
            filterChildren(children).let {
                if (it.isEmpty()) Empty else wrap(it)
            }

        fun access(vararg children: ArgumentValue): AccessTree = access(children.toList())

        fun branch(children: List<AccessTree>): AccessTree = wrapNonEmpty(children) { Branch(it) }

        fun repeat(vararg children: AccessTree): AccessTree = repeat(children.toList())

        fun repeat(children: List<AccessTree>): AccessTree = wrapNonEmpty(children) { Repeat(it) }

        fun seq(vararg children: AccessTree): AccessTree = seq(children.toList())

        fun seq(children: List<AccessTree>): AccessTree = wrapOnlyMultiple(children) { Seq(it) }

        fun scope(
            child: AccessTree,
            scope: ScopeId,
        ): AccessTree = child as? Empty ?: Scope(scope, child)

        fun launch(
            child: AccessTree,
            scope: CoroutineScope,
        ): AccessTree = child as? Empty ?: Launch(scope, child)

        fun context(
            child: AccessTree,
            context: CoroutineContext,
        ): AccessTree = child as? Empty ?: Context(context, child)

        fun sources(
            child: AccessTree,
            sources: Map<ValueSymbol, ResolvedSource>,
            defaultSource: ResolvedSource,
        ): AccessTree = child as? Empty ?: Meta.Sources(sources, defaultSource, child)

        fun firLocals(
            child: AccessTree,
            locals: Set<FirPropertySymbol>,
        ): AccessTree = locals(child, locals.map { ValueSymbol.rootProperty(it) }.toSet())

        fun locals(
            child: AccessTree,
            locals: Set<ValueSymbol>,
        ): AccessTree = if (locals.isEmpty() || child is Empty) child else Meta.Locals(locals, child)

        fun inlined(child: AccessTree): AccessTree = child as? Empty ?: Meta.Inlined(child)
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
