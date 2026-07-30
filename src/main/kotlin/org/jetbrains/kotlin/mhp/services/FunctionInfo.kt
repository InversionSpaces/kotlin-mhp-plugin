package org.jetbrains.kotlin.mhp.services

import org.jetbrains.kotlin.fir.symbols.impl.FirPropertySymbol
import org.jetbrains.kotlin.mhp.models.AccessTree

class FunctionInfo(
    val tree: AccessTree,
    val pruned: AccessTree,
) {
    companion object {
        fun from(
            tree: AccessTree,
            locals: Set<FirPropertySymbol> = emptySet(),
        ): FunctionInfo {
            val pruned = tree.pruneFirProperties(locals)
            return FunctionInfo(tree, pruned)
        }
    }
}
