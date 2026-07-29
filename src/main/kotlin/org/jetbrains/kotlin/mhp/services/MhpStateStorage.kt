package org.jetbrains.kotlin.mhp.services

import org.jetbrains.kotlin.fir.FirSession
import org.jetbrains.kotlin.fir.extensions.FirExtensionSessionComponent
import org.jetbrains.kotlin.fir.symbols.impl.FirFunctionSymbol
import org.jetbrains.kotlin.mhp.MhpAnalysisException
import org.jetbrains.kotlin.mhp.analysis.MHPState

class MhpStateStorage(
    session: FirSession,
) : FirExtensionSessionComponent(session) {
    private val results = mutableMapOf<FirFunctionSymbol<*>, StateResult>()

    fun getOrCompute(
        symbol: FirFunctionSymbol<*>,
        block: () -> MHPState,
    ): MHPState =
        when (val result = results[symbol]) {
            is StateResult.Found -> result.state
            is StateResult.Failed -> throw result.exception
            StateResult.Computing ->
                throw MhpAnalysisException("RECURSIVE_FUNCTION", symbol.callableId.toString())
            null -> compute(symbol, block)
        }

    private fun compute(
        symbol: FirFunctionSymbol<*>,
        block: () -> MHPState,
    ): MHPState {
        results[symbol] = StateResult.Computing
        return try {
            block().also {
                results[symbol] = StateResult.Found(it)
            }
        } catch (e: Exception) {
            val exception =
                e as? MhpAnalysisException
                    ?: MhpAnalysisException("ANALYSIS_FAILED", "${e::class.simpleName}: ${e.message}")
            results[symbol] = StateResult.Failed(exception)
            throw exception
        }
    }

    private sealed interface StateResult {
        data class Found(
            val state: MHPState,
        ) : StateResult

        data object Computing : StateResult

        data class Failed(
            val exception: MhpAnalysisException,
        ) : StateResult
    }
}

val FirSession.mhpStateStorage: MhpStateStorage by FirSession.sessionComponentAccessor()
