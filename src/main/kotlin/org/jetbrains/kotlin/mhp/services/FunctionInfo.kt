package org.jetbrains.kotlin.mhp.services

import org.jetbrains.kotlin.fir.symbols.impl.FirPropertySymbol
import org.jetbrains.kotlin.mhp.models.AccessTree

class FunctionInfo(
    val tree: AccessTree,
    val pruned: AccessTree,
    val isSynthetic: Boolean,
) {
    companion object {
        fun from(
            tree: AccessTree,
            locals: Set<FirPropertySymbol> = emptySet(),
            isSynthetic: Boolean = false,
        ): FunctionInfo {
            val pruned = tree.pruneFirProperties(locals)
            return FunctionInfo(tree, pruned, isSynthetic)
        }
    }
}
