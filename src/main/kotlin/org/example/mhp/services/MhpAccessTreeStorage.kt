package org.example.mhp.services

import org.example.mhp.FunctionNames
import org.example.mhp.models.AccessTree
import org.example.mhp.models.AccessTreeVariants
import org.example.mhp.models.ArgumentValue
import org.example.mhp.models.CoroutineContext
import org.example.mhp.models.CoroutineScope
import org.example.mhp.models.Location
import org.example.mhp.models.ValueSymbol
import org.example.mhp.models.ScopeId
import org.jetbrains.kotlin.fir.FirSession
import org.jetbrains.kotlin.fir.extensions.FirExtensionSessionComponent
import org.jetbrains.kotlin.fir.symbols.impl.FirFunctionSymbol

class MhpAccessTreeStorage(session: FirSession) : FirExtensionSessionComponent(session) {
    private val states = mutableMapOf<FirFunctionSymbol<*>, AccessTreeState>()

    fun startComputing(symbol: FirFunctionSymbol<*>) {
        states[symbol] = AccessTreeState.Computing
    }

    fun finishComputing(symbol: FirFunctionSymbol<*>, tree: AccessTree): AccessTreeVariants {
        val variants = AccessTreeVariants(full = tree, pruned = tree.pruneProperties { it.isLocalProperty() })
        states[symbol] = AccessTreeState.Computed(variants)
        return variants
    }

    fun markFailed(symbol: FirFunctionSymbol<*>, reason: String) {
        states[symbol] = AccessTreeState.Failed(reason)
    }

    fun get(symbol: FirFunctionSymbol<*>): AccessTreeResult {
        return when (val state = states[symbol]) {
            is AccessTreeState.Computing ->
                AccessTreeResult.Failed("Recursive function detected: ${symbol.callableId}")
            is AccessTreeState.Computed -> AccessTreeResult.Found(state.trees)
            is AccessTreeState.Failed -> AccessTreeResult.Failed(state.reason)
            null -> getHardcodedTree(symbol)
                ?.let { AccessTreeResult.Found(it) }
                ?: AccessTreeResult.NotFound
        }
    }

    private fun getHardcodedTree(symbol: FirFunctionSymbol<*>): AccessTreeVariants? {
        val tree = when (symbol.callableId) {
            FunctionNames.coroutineScope -> {
                val blockParam = symbol.valueParameterSymbols.single()
                val scope = ScopeId(Location.Special("<coroutine scope>"))
                val arg = ArgumentValue.Scope(scope)
                AccessTree.Scope(
                    scope, AccessTree.invoke(
                        blockParam,
                        args = listOf(arg)
                    )
                )
            }

            FunctionNames.launch -> {
                val receiverSymbol = symbol.receiverParameterSymbol
                requireNotNull(receiverSymbol) {
                    "launch function should have a receiver parameter"
                }
                val blockParam = symbol.valueParameterSymbols.last()
                val scopeSymbol = ValueSymbol.fromSymbol(receiverSymbol)
                val scope = CoroutineScope.Reference(scopeSymbol)
                val arg = ArgumentValue.Reference(scopeSymbol)
                AccessTree.Launch(
                    scope, AccessTree.invoke(
                        blockParam,
                        args = listOf(arg)
                    )
                )
            }

            FunctionNames.withContext -> {
                val contextParam = symbol.valueParameterSymbols.first()
                val blockParam = symbol.valueParameterSymbols.last()
                val contextSymbol = ValueSymbol.Value(contextParam)
                val context = CoroutineContext.Reference(contextSymbol)
                val arg = ArgumentValue.Reference(contextSymbol)
                AccessTree.Context(
                    context, AccessTree.invoke(
                        blockParam,
                        args = listOf(arg)
                    )
                )
            }

            else -> null
        }
        return tree?.let { AccessTreeVariants.pure(it) }
    }

    private sealed interface AccessTreeState {
        data object Computing : AccessTreeState
        data class Computed(val trees: AccessTreeVariants) : AccessTreeState
        data class Failed(val reason: String) : AccessTreeState
    }

    sealed interface AccessTreeResult {
        data class Found(val trees: AccessTreeVariants) : AccessTreeResult
        data object NotFound : AccessTreeResult
        data class Failed(val reason: String) : AccessTreeResult
    }
}

val FirSession.mhpAccessTreeStorage: MhpAccessTreeStorage by FirSession.sessionComponentAccessor()
