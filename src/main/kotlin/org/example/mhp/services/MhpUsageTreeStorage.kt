package org.example.mhp.services

import org.example.mhp.models.UsageTree
import org.jetbrains.kotlin.fir.FirSession
import org.jetbrains.kotlin.fir.extensions.FirExtensionSessionComponent
import org.jetbrains.kotlin.fir.symbols.impl.FirFunctionSymbol
import org.jetbrains.kotlin.name.CallableId

class MhpUsageTreeStorage(session: FirSession) : FirExtensionSessionComponent(session) {
    private val states = mutableMapOf<FirFunctionSymbol<*>, UsageTreeState>()

    fun startComputing(symbol: FirFunctionSymbol<*>) {
        states[symbol] = UsageTreeState.Computing
    }

    fun finishComputing(symbol: FirFunctionSymbol<*>, tree: UsageTree?) {
        states[symbol] = UsageTreeState.Computed(tree)
    }

    fun get(symbol: FirFunctionSymbol<*>): UsageTreeResult {
        return when (val state = states[symbol]) {
            is UsageTreeState.Computing -> UsageTreeResult.Recursive
            is UsageTreeState.Computed -> UsageTreeResult.Found(state.tree)
            null -> getHardcodedTree(symbol.callableId)
                ?.let { UsageTreeResult.Found(it) }
                ?: UsageTreeResult.NotFound
        }
    }

    private fun getHardcodedTree(callableId: CallableId): UsageTree? {
        return when (callableId) {
            else -> null
        }
    }

    private sealed interface UsageTreeState {
        data object Computing : UsageTreeState
        data class Computed(val tree: UsageTree?) : UsageTreeState
    }

    sealed interface UsageTreeResult {
        data class Found(val tree: UsageTree?) : UsageTreeResult
        data object NotFound : UsageTreeResult
        data object Recursive : UsageTreeResult
    }
}

val FirSession.mhpUsageTreeStorage: MhpUsageTreeStorage by FirSession.sessionComponentAccessor()
