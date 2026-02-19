package org.jetbrains.kotlin.mhp.models

class AccessTreeVariants(
    val full: AccessTree,
    val pruned: AccessTree,
) {
    companion object {
        fun pure(tree: AccessTree): AccessTreeVariants =
            AccessTreeVariants(full = tree, pruned = tree)
    }
}
