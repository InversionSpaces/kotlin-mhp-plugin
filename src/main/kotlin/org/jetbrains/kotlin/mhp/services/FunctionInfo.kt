package org.jetbrains.kotlin.mhp.services

import org.jetbrains.kotlin.fir.symbols.impl.FirPropertySymbol
import org.jetbrains.kotlin.mhp.analysis.MHPState
import org.jetbrains.kotlin.mhp.analysis.mhpAnalyze
import org.jetbrains.kotlin.mhp.models.AccessTree

class FunctionInfo(
    val tree: AccessTree,
    val pruned: AccessTree,
    val state: MHPState,
) {
    companion object {
        fun from(
            tree: AccessTree,
            locals: Set<FirPropertySymbol> = emptySet(),
        ): FunctionInfo {
            val pruned = tree.pruneFirProperties(locals)
            val state = pruned.mhpAnalyze()
            return FunctionInfo(tree, pruned, state)
        }
    }
}
