package org.example.mhp.models

import org.jetbrains.kotlin.fir.symbols.impl.FirCallableSymbol
import org.jetbrains.kotlin.fir.symbols.impl.FirReceiverParameterSymbol

sealed class UsageTree(
    val children: List<UsageTree>
) {
    class Call(val symbol: FirCallableSymbol<*>) : UsageTree(emptyList())
    class Seq(children: List<UsageTree>) : UsageTree(children)
    class Branch(branches: List<UsageTree>) : UsageTree(branches)
    class Repeat(children: List<UsageTree>) : UsageTree(children)
    class Scope(
        val scope: CoroutineScope,
        val child: UsageTree,
    ) : UsageTree(listOf(child))

    class Launch(
        val scope: CoroutineScope,
        val child: UsageTree,
    ) : UsageTree(listOf(child))

    fun <R> fold(combine: (node: UsageTree, foldedChildren: List<R>) -> R): R {
        val foldedChildren = children.map { it.fold(combine) }
        return combine(this, foldedChildren)
    }

    fun render(): String {
        val lines: List<String> = fold { node, foldedChildren ->
            val marker = when (node) {
                is Call -> "call ${node.symbol.callableId}"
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

    fun replaceReceiverScope(target: FirReceiverParameterSymbol, replacement: CoroutineScope): UsageTree =
        fold { node, foldedChildren ->
            when (node) {
                is Call -> node
                is Seq -> Seq(foldedChildren)
                is Branch -> Branch(foldedChildren)
                is Launch -> Launch(
                    node.scope.replaceReceiverScope(target, replacement),
                    foldedChildren.single()
                )
                is Repeat -> Repeat(foldedChildren)
                is Scope -> Scope(
                    node.scope.replaceReceiverScope(target, replacement),
                    foldedChildren.single()
                )
            }
        }

    companion object {
        private fun <T : UsageTree?> wrapOnlyMultiple(
            children: List<T>,
            wrap: (List<UsageTree>) -> UsageTree
        ): UsageTree? = children
            .filterNotNull()
            .takeIf { it.isNotEmpty() }?.let {
                it.singleOrNull() ?: wrap(it)
            }

        private fun <T : UsageTree?> wrapNonEmpty(
            children: List<T>,
            wrap: (List<UsageTree>) -> UsageTree
        ): UsageTree? = children
            .filterNotNull()
            .takeIf { it.isNotEmpty() }?.let { wrap(it) }

        fun <T : UsageTree?> branch(children: List<T>): UsageTree? =
            wrapNonEmpty(children) { Branch(it) }

        fun <T : UsageTree?> repeat(vararg children: T) =
            repeat(children.toList())

        fun <T : UsageTree?> repeat(children: List<T>): UsageTree? =
            wrapNonEmpty(children) { Repeat(it) }

        fun <T : UsageTree?> seq(vararg children: T) =
            seq(children.toList())

        fun <T : UsageTree?> seq(children: List<T>): UsageTree? =
            wrapOnlyMultiple(children) { Seq(it) }

        fun scope(child: UsageTree?, scope: CoroutineScope): UsageTree? =
            child?.let { Scope(scope, it) }

        fun launch(child: UsageTree?, scope: CoroutineScope): UsageTree? =
            child?.let { Launch(scope, it) }
    }
}
