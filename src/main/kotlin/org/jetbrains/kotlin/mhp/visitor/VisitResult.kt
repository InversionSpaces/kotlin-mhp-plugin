package org.jetbrains.kotlin.mhp.visitor

import org.jetbrains.kotlin.mhp.models.AccessTree
import org.jetbrains.kotlin.mhp.models.ArgumentValue

data class VisitResult(
    val tree: AccessTree,
    val value: ArgumentValue?,
) {
    companion object {
        val empty = VisitResult(AccessTree.Empty, null)

        fun tree(tree: AccessTree) = VisitResult(tree, null)

        fun value(value: ArgumentValue) = VisitResult(AccessTree.Empty, value)
    }
}