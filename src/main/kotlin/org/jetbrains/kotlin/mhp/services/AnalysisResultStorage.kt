package org.jetbrains.kotlin.mhp.services

import org.jetbrains.kotlin.fir.FirSession
import org.jetbrains.kotlin.fir.extensions.FirExtensionSessionComponent
import org.jetbrains.kotlin.fir.symbols.impl.FirFunctionSymbol
import org.jetbrains.kotlin.mhp.MhpAnalysisException
import org.jetbrains.kotlin.mhp.analysis.AnalysisState
import org.jetbrains.kotlin.mhp.models.ValueInstance
import org.jetbrains.kotlin.mhp.models.isNonLocal

typealias GeneralAnalysisState = AnalysisState<ValueInstance>

typealias TruncatedAnalysisState = AnalysisState<ValueInstance.Uninstantiated>

class AnalysisResultStorage(
    session: FirSession,
) : FirExtensionSessionComponent(session) {
    private val results = mutableMapOf<FirFunctionSymbol<*>, StateResult>()

    fun getOrComputeTopLevel(
        symbol: FirFunctionSymbol<*>,
        block: () -> GeneralAnalysisState,
    ): GeneralAnalysisState =
        when (val result = results[symbol]) {
            StateResult.Computing -> error("Top-level analysis for ${symbol.callableId} was re-entered")
            is StateResult.Failed -> throw result.exception
            is StateResult.Found -> result.full
            null ->
                compute(symbol, block) { full ->
                    full.also {
                        results[symbol] = StateResult.Found(it, it.toTruncatedAnalysisState())
                    }
                }
        }

    fun getOrComputeCall(
        symbol: FirFunctionSymbol<*>,
        onRecursiveCall: () -> GeneralAnalysisState,
        block: () -> GeneralAnalysisState,
    ): TruncatedAnalysisState =
        when (val result = results[symbol]) {
            StateResult.Computing -> onRecursiveCall().toTruncatedAnalysisState()
            is StateResult.Found -> result.truncated
            is StateResult.Failed -> throw result.exception
            null ->
                compute(symbol, block) { full ->
                    full.toTruncatedAnalysisState().also { truncated ->
                        if (!full.wasApproximatedDueToRecursion) {
                            results[symbol] = StateResult.Found(full, truncated)
                        }
                    }
                }
        }

    private fun <R> compute(
        symbol: FirFunctionSymbol<*>,
        block: () -> GeneralAnalysisState,
        onSuccess: (GeneralAnalysisState) -> R,
    ): R {
        results[symbol] = StateResult.Computing

        return try {
            onSuccess(block())
        } catch (e: Exception) {
            val exception = e as? MhpAnalysisException
                ?: MhpAnalysisException("ANALYSIS_FAILED", "${e::class.simpleName}: ${e.message}")
            results[symbol] = StateResult.Failed(exception)
            throw exception
        } finally {
            if (results[symbol] == StateResult.Computing) {
                results.remove(symbol)
            }
        }
    }

    private sealed interface StateResult {
        data object Computing : StateResult

        data class Found(
            val full: GeneralAnalysisState,
            val truncated: TruncatedAnalysisState,
        ) : StateResult

        data class Failed(
            val exception: MhpAnalysisException,
        ) : StateResult
    }
}

val FirSession.analysisResultStorage: AnalysisResultStorage by FirSession.sessionComponentAccessor()

internal fun GeneralAnalysisState.toTruncatedAnalysisState(): TruncatedAnalysisState =
    transformAccesses { access ->
        access
            .uninstantiatedOrNull()
            ?.takeIf { it.symbol.isNonLocal() }
    }
