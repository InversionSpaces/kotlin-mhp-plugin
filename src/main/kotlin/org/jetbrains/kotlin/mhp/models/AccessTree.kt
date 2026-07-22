package org.jetbrains.kotlin.mhp.models

import org.jetbrains.kotlin.fir.symbols.impl.FirPropertySymbol
import org.jetbrains.kotlin.mhp.models.Substitution.Companion.update

sealed class AccessTree(
    val children: List<AccessTree>,
) {
    data object Empty : AccessTree(emptyList())

    class Invoke(
        val symbol: ValueSymbol,
        val args: List<ArgumentValue>,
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

    fun substituteParameters(sub: Substitution): AccessTree =
        fold { node, foldedChildren ->
            when (node) {
                is Empty -> Empty

                is Access -> access(node.vars.map { sub.substitute(it) })

                is Invoke -> {
                    val argSubs =
                        node.args.map {
                            sub.substitute(it)
                        }

                    when (val result = sub.get(node.symbol)) {
                        is ArgumentValue.Tree -> {
                            // There can be fewer params if callable has defaults
                            require(argSubs.size <= result.args.size) {
                                "Expected ${argSubs.size} arguments, got ${result.args.size}"
                            }

                            val newSub =
                                sub.update {
                                    result.args.zip(argSubs).forEach { (ps, av) ->
                                        put(ps, av)
                                    }
                                    result.args.drop(argSubs.size).forEach {
                                        put(it, ArgumentValue.Unhandled)
                                    }
                                }

                            result.tree.substituteParameters(newSub)
                        }

                        is ArgumentValue.Reference -> invoke(result.symbol, argSubs)
                        is ArgumentValue.Unhandled -> access(argSubs)
                        // Irrelevant may arise here from pruning locals
                        is ArgumentValue.Irrelevant -> access(argSubs)

                        is ArgumentValue.Scope -> error("Can't substitute invoke of scope")

                        null -> invoke(node.symbol, argSubs)
                    }
                }

                is Launch -> {
                    val newScope = sub.substituteOrNull(node.scope)

                    Launch(newScope ?: node.scope, foldedChildren.single())
                }

                is Context -> {
                    val newContext = sub.substituteOrNull(node.context)

                    Context(newContext ?: node.context, foldedChildren.single())
                }

                is Meta.Sources -> {
                    val substitutedSources =
                        buildMap {
                            node.sources.forEach { (symbol, source) ->
                                when (val result = sub.get(symbol)) {
                                    null -> put(symbol, source)
                                    is ArgumentValue.Reference -> put(result.symbol, source)
                                    is ArgumentValue.Tree,
                                    is ArgumentValue.Scope,
                                    is ArgumentValue.Irrelevant,
                                    is ArgumentValue.Unhandled,
                                    -> {
                                    }
                                }
                            }
                        }
                    sources(foldedChildren.single(), substitutedSources, node.defaultSource)
                }

                else -> node.updateChildren(foldedChildren)
            }
        }

    fun prependScopeLocation(loc: Location): AccessTree =
        fold { node, foldedChildren ->
            when (node) {
                is Empty -> Empty

                is Scope ->
                    Scope(
                        node.scope.prepend(loc),
                        foldedChildren.single(),
                    )

                is Launch ->
                    Launch(
                        node.scope.prependScopeLocation(loc),
                        foldedChildren.single(),
                    )

                is Invoke ->
                    invoke(
                        node.symbol,
                        node.args.map { it.prependScopeLocation(loc) },
                    )

                is Meta.Sources -> sources(foldedChildren.single(), node.sources, node.defaultSource)

                else -> node.updateChildren(foldedChildren)
            }
        }

    fun pruneFirProperties(properties: Set<FirPropertySymbol>): AccessTree =
        pruneProperties { it.isPropertyIn(properties) }

    fun pruneProperties(properties: Set<ValueSymbol>): AccessTree = pruneProperties { it in properties }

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
            // Scope arguments are intentionally skipped.
            val refs = vars.filterIsInstance<ArgumentValue.Reference>()
            val trees = vars.filterIsInstance<ArgumentValue.Tree>()

            val accessNode = if (refs.isEmpty()) Empty else Access(refs)
            val treeBodies = trees.map { it.substituteUnhandled() }

            return seq(listOf(accessNode) + treeBodies)
        }

        fun invoke(
            symbol: ValueSymbol,
            args: List<ArgumentValue>,
        ): AccessTree = Invoke(symbol, args)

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
        ): AccessTree = if (child is Empty) Empty else Scope(scope, child)

        fun launch(
            child: AccessTree,
            scope: CoroutineScope,
        ): AccessTree = if (child is Empty) Empty else Launch(scope, child)

        fun context(
            child: AccessTree,
            context: CoroutineContext,
        ): AccessTree = if (child is Empty) Empty else Context(context, child)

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

        fun inlined(child: AccessTree): AccessTree = if (child is Empty) Empty else Meta.Inlined(child)
    }
}
