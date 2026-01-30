package org.example.mhp.models

import org.example.mhp.models.Substitution.Companion.update
import org.jetbrains.kotlin.fir.symbols.impl.FirCallableSymbol

sealed class AccessTree(
    val children: List<AccessTree>,
) {
    class Access(
        val symbol: FirCallableSymbol<*>,
        val args: List<ArgumentValue>,
    ) : AccessTree(emptyList())

    class Seq(children: List<AccessTree>) : AccessTree(children)
    class Branch(branches: List<AccessTree>) : AccessTree(branches)
    class Repeat(children: List<AccessTree>) : AccessTree(children)
    class Scope(
        val scope: ScopeId,
        child: AccessTree,
    ) : AccessTree(listOf(child))

    class Launch(
        val scope: CoroutineScope,
        child: AccessTree,
    ) : AccessTree(listOf(child))

    fun <R> fold(combine: (node: AccessTree, foldedChildren: List<R>) -> R): R {
        val foldedChildren = children.map { it.fold(combine) }
        return combine(this, foldedChildren)
    }

    fun updateChildren(newChildren: List<AccessTree>): AccessTree = when (this) {
        is Access -> this.also {
            require(newChildren.isEmpty()) { "Access node cannot have children" }
        }

        is Seq -> Seq(newChildren)
        is Branch -> Branch(newChildren)
        is Repeat -> Repeat(newChildren)
        is Scope -> Scope(scope, newChildren.single())
        is Launch -> Launch(scope, newChildren.single())
    }

    fun render(): String {
        val lines: List<String> = fold { node, foldedChildren ->
            val marker = when (node) {
                is Access -> {
                    val args = node.args.joinToString(", ") { it.render() }
                    "call ${node.symbol.callableId}($args)"
                }

                is Branch -> "branch"
                is Launch -> "launch on ${node.scope.render()}"
                is Repeat -> "repeat"
                is Scope -> "scope ${node.scope.render()}"
                is Seq -> "seq"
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

    fun substituteParameters(sub: Substitution): AccessTree =
        fold { node, foldedChildren ->
            when (node) {
                is Access -> {
                    val argSubs = node.args.map { sub.substitute(it) }

                    when (val result = sub.get(node.symbol)) {
                        is SubstitutionValue.ToTree -> {
                            require(result.args.size == argSubs.size) {
                                "Expected ${argSubs.size} arguments, got ${result.args.size}"
                            }

                            val newSub = sub.update {
                                result.args.zip(argSubs).forEach { (ps, av) ->
                                    put(ps, av)
                                }
                            }

                            result.tree.substituteParameters(newSub)
                        }

                        is SubstitutionValue.ToParameter -> {
                            require(result.param is ParameterSymbol.Value) {
                                "Can't handle access to receiver parameter"
                            }
                            val symbol = result.param.symbol
                            val newArgs = argSubs.map {
                                it.toArgumentValue() ?: error("Can't substitute $it as argument")
                            }

                            Access(symbol, newArgs)
                        }

                        is SubstitutionValue.ToScope -> error("Can't substitute access to scope")

                        null -> {
                            val newArgs = argSubs.map {
                                it.toArgumentValue() ?: error("Can't substitute $it as argument")
                            }

                            Access(node.symbol, newArgs)
                        }
                    }
                }

                is Launch -> {
                    val newScope = when (val subs = sub.substituteOrNull(node.scope)) {
                        is SubstitutionValue.ToParameter -> CoroutineScope.Parameter(subs.param)
                        is SubstitutionValue.ToScope -> CoroutineScope.Defined(subs.scope)
                        is SubstitutionValue.ToTree -> error("Can't substitute coroutine scope with tree")
                        null -> node.scope
                    }

                    Launch(newScope, foldedChildren.single())
                }

                else -> node.updateChildren(foldedChildren)
            }
        }

    fun prependScopeId(fileName: String, line: Int, column: Int): AccessTree =
        fold { node, foldedChildren ->
            when (node) {
                is Scope -> Scope(
                    node.scope.prepend(fileName, line, column),
                    foldedChildren.single()
                )

                is Launch -> Launch(
                    node.scope.prependScopeId(fileName, line, column),
                    foldedChildren.single()
                )

                is Access -> Access(
                    node.symbol,
                    node.args.map { it.prependScopeId(fileName, line, column) }
                )

                else -> node.updateChildren(foldedChildren)
            }
        }

    companion object {
        private fun <T : AccessTree?> wrapOnlyMultiple(
            children: List<T>,
            wrap: (List<AccessTree>) -> AccessTree,
        ): AccessTree? = children
            .filterNotNull()
            .takeIf { it.isNotEmpty() }?.let {
                it.singleOrNull() ?: wrap(it)
            }

        private fun <T : AccessTree?> wrapNonEmpty(
            children: List<T>,
            wrap: (List<AccessTree>) -> AccessTree,
        ): AccessTree? = children
            .filterNotNull()
            .takeIf { it.isNotEmpty() }?.let { wrap(it) }

        fun <T : AccessTree?> branch(children: List<T>): AccessTree? =
            wrapNonEmpty(children) { Branch(it) }

        fun <T : AccessTree?> repeat(vararg children: T) =
            repeat(children.toList())

        fun <T : AccessTree?> repeat(children: List<T>): AccessTree? =
            wrapNonEmpty(children) { Repeat(it) }

        fun <T : AccessTree?> seq(vararg children: T) =
            seq(children.toList())

        fun <T : AccessTree?> seq(children: List<T>): AccessTree? =
            wrapOnlyMultiple(children) { Seq(it) }

        fun scope(child: AccessTree?, scope: ScopeId): AccessTree? =
            child?.let { Scope(scope, it) }

        fun launch(child: AccessTree?, scope: CoroutineScope): AccessTree? =
            child?.let { Launch(scope, it) }
    }
}
