package org.jetbrains.kotlin.mhp.services

import org.jetbrains.kotlin.mhp.models.AccessTree

class FunctionInfo(
    val tree: AccessTree,
    val pruned: AccessTree,
) {
    companion object {
        fun from(tree: AccessTree): FunctionInfo {
            val pruned = tree.pruneLocals()
            return FunctionInfo(tree, pruned)
        }
    }
}
