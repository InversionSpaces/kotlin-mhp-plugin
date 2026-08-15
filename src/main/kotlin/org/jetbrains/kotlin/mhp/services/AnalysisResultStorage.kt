package org.jetbrains.kotlin.mhp.services

import org.jetbrains.kotlin.fir.FirSession
import org.jetbrains.kotlin.fir.extensions.FirExtensionSessionComponent
import org.jetbrains.kotlin.fir.symbols.impl.FirFunctionSymbol
import org.jetbrains.kotlin.mhp.MhpAnalysisException
import org.jetbrains.kotlin.mhp.analysis.AnalysisState
import org.jetbrains.kotlin.mhp.models.ClassReference
import org.jetbrains.kotlin.mhp.models.ParameterSymbol
import org.jetbrains.kotlin.mhp.models.PropertyReference
import org.jetbrains.kotlin.mhp.models.ValueInstance
import org.jetbrains.kotlin.mhp.models.ValueSymbol

typealias GeneralAnalysisState = AnalysisState<ValueInstance>

typealias StoredAnalysisState = AnalysisState<ValueInstance.Uninstantiated>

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
            is StateResult.Found -> result.state
            is StateResult.Failed -> throw result.exception
            null -> compute(symbol, shouldStore = { true }, block = block)
        }

    fun getOrComputeCall(
        symbol: FirFunctionSymbol<*>,
        onRecursiveCall: () -> GeneralAnalysisState,
        block: () -> GeneralAnalysisState,
    ): GeneralAnalysisState =
        when (val result = results[symbol]) {
            StateResult.Computing -> onRecursiveCall()
            is StateResult.Found -> result.state
            is StateResult.Failed -> throw result.exception
            null -> compute(
                symbol,
                shouldStore = { !it.wasApproximatedDueToRecursion },
                block = block,
            )
        }

    private fun compute(
        symbol: FirFunctionSymbol<*>,
        shouldStore: (GeneralAnalysisState) -> Boolean,
        block: () -> GeneralAnalysisState,
    ): GeneralAnalysisState {
        results[symbol] = StateResult.Computing

        return try {
            block().also { state ->
                if (shouldStore(state)) {
                    results[symbol] = StateResult.Found(state)
                } else {
                    results.remove(symbol)
                }
            }
        } catch (e: Exception) {
            val exception = e as? MhpAnalysisException
                ?: MhpAnalysisException("ANALYSIS_FAILED", "${e::class.simpleName}: ${e.message}")
            results[symbol] = StateResult.Failed(exception)
            throw exception
        }
    }

    private sealed interface StateResult {
        data object Computing : StateResult

        data class Found(
            val state: GeneralAnalysisState,
        ) : StateResult

        data class Failed(
            val exception: MhpAnalysisException,
        ) : StateResult
    }
}

val FirSession.analysisResultStorage: AnalysisResultStorage by FirSession.sessionComponentAccessor()

internal fun GeneralAnalysisState.toStoredAnalysisState(): StoredAnalysisState =
    transformAccesses { access ->
        access
            .uninstantiatedOrNull()
            ?.takeIf { it.symbol.isStoredAccessSymbol() }
    }

private fun ValueSymbol.isStoredAccessSymbol(): Boolean =
    when (this) {
        is ParameterSymbol -> true
        is PropertyReference -> when (rootSymbol) {
            is ParameterSymbol, is ClassReference, null -> true
            else -> false
        }
        else -> false
    }
