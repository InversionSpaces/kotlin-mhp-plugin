package org.jetbrains.kotlin.mhp.visitor

import org.jetbrains.kotlin.mhp.models.AccessTree
import org.jetbrains.kotlin.mhp.models.ArgumentValue
import org.jetbrains.kotlin.mhp.models.ValueSymbol

sealed interface VisitResult {
    val tree: AccessTree

    data class StatementResult(
        override val tree: AccessTree,
    ) : VisitResult

    data class ExpressionResult(
        override val tree: AccessTree,
        val value: ArgumentValue,
    ) : VisitResult {
        fun mapValue(transform: (ArgumentValue) -> ArgumentValue): ExpressionResult =
            ExpressionResult(tree, transform(value))
    }

    companion object {
        val empty: StatementResult = StatementResult(AccessTree.Empty)

        fun statement(tree: AccessTree): StatementResult = StatementResult(tree)

        fun expression(value: ArgumentValue): ExpressionResult = ExpressionResult(AccessTree.Empty, value)

        fun expression(
            tree: AccessTree,
            value: ArgumentValue,
        ): ExpressionResult = ExpressionResult(tree, value)

        fun irrelevant(): ExpressionResult = ExpressionResult(AccessTree.Empty, ArgumentValue.Irrelevant)

        fun irrelevant(tree: AccessTree): ExpressionResult = ExpressionResult(tree, ArgumentValue.Irrelevant)

        fun unhandled(): ExpressionResult = ExpressionResult(AccessTree.Empty, ArgumentValue.Unhandled)

        fun unhandled(tree: AccessTree): ExpressionResult = ExpressionResult(tree, ArgumentValue.Unhandled)

        fun reference(symbol: ValueSymbol): ExpressionResult =
            ExpressionResult(AccessTree.Empty, ArgumentValue.Reference(symbol))
    }
}
