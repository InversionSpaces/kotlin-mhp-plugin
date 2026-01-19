package org.example.mhp.services

import org.example.mhp.FunctionNames
import org.example.mhp.models.CoroutineScope
import org.example.mhp.models.ScopeId
import org.example.mhp.models.UsageTree
import org.example.mhp.models.UsageTreeTemplate
import org.jetbrains.kotlin.fir.FirSession
import org.jetbrains.kotlin.fir.extensions.FirExtensionSessionComponent
import org.jetbrains.kotlin.fir.symbols.impl.FirFunctionSymbol

class MhpUsageTreeStorage(session: FirSession) : FirExtensionSessionComponent(session) {
    private val states = mutableMapOf<FirFunctionSymbol<*>, UsageTreeState>()

    fun startComputing(symbol: FirFunctionSymbol<*>) {
        states[symbol] = UsageTreeState.Computing
    }

    fun finishComputing(symbol: FirFunctionSymbol<*>, template: UsageTreeTemplate) {
        states[symbol] = UsageTreeState.Computed(template)
    }

    fun get(symbol: FirFunctionSymbol<*>): UsageTreeResult {
        return when (val state = states[symbol]) {
            is UsageTreeState.Computing -> UsageTreeResult.Recursive
            is UsageTreeState.Computed -> UsageTreeResult.Found(state.template)
            null -> getHardcodedTree(symbol)
                ?.let { UsageTreeResult.Found(it) }
                ?: UsageTreeResult.NotFound
        }
    }

    private fun getHardcodedTree(symbol: FirFunctionSymbol<*>): UsageTreeTemplate? {
        return when (symbol.callableId) {
            FunctionNames.coroutineScope -> {
                val blockParam = symbol.valueParameterSymbols.single()
                val scope = CoroutineScope.Defined(ScopeId("coroutineScope", 0, 0))
                UsageTreeTemplate(
                    tree = UsageTree.Scope(scope, UsageTree.Call(blockParam)),
                    receiverScopes = mapOf(blockParam to scope),
                )
            }
            FunctionNames.launch -> {
                val receiverSymbol = requireNotNull(symbol.receiverParameterSymbol) {
                    "launch function should have a receiver parameter"
                }
                val blockParam = symbol.valueParameterSymbols.last()
                val scope = CoroutineScope.ReceiverScope(receiverSymbol)
                UsageTreeTemplate(
                    tree = UsageTree.Launch(scope, UsageTree.Call(blockParam)),
                    receiverScopes = mapOf(blockParam to scope),
                )
            }
            else -> null
        }
    }

    private sealed interface UsageTreeState {
        data object Computing : UsageTreeState
        data class Computed(val template: UsageTreeTemplate?) : UsageTreeState
    }

    sealed interface UsageTreeResult {
        data class Found(val template: UsageTreeTemplate?) : UsageTreeResult
        data object NotFound : UsageTreeResult
        data object Recursive : UsageTreeResult
    }
}

val FirSession.mhpUsageTreeStorage: MhpUsageTreeStorage by FirSession.sessionComponentAccessor()
