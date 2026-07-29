package org.jetbrains.kotlin.mhp.services

import org.jetbrains.kotlin.fir.FirSession
import org.jetbrains.kotlin.fir.extensions.FirExtensionSessionComponent
import org.jetbrains.kotlin.fir.symbols.impl.FirFunctionSymbol
import org.jetbrains.kotlin.mhp.FunctionNames
import org.jetbrains.kotlin.mhp.MhpAnalysisException
import org.jetbrains.kotlin.mhp.models.AccessTree
import org.jetbrains.kotlin.mhp.models.ArgumentValue
import org.jetbrains.kotlin.mhp.models.CoroutineContext
import org.jetbrains.kotlin.mhp.models.CoroutineScope
import org.jetbrains.kotlin.mhp.models.Location
import org.jetbrains.kotlin.mhp.models.ScopeId
import org.jetbrains.kotlin.mhp.models.ValueSymbol

class MhpFunctionInfoStorage(
    session: FirSession,
) : FirExtensionSessionComponent(session) {
    private val states = mutableMapOf<FirFunctionSymbol<*>, FunctionInfoComputationState>()

    fun computing(
        symbol: FirFunctionSymbol<*>,
        block: () -> FunctionInfo,
    ): FunctionInfo? {
        states[symbol] = FunctionInfoComputationState.Computing
        return try {
            block().also {
                states[symbol] = FunctionInfoComputationState.Computed(it)
            }
        } catch (e: Exception) {
            states[symbol] =
                FunctionInfoComputationState.Failed(
                    e as? MhpAnalysisException
                        ?: MhpAnalysisException("ANALYSIS_FAILED", "${e::class.simpleName}: ${e.message}"),
                )
            throw e
        }
    }

    fun get(symbol: FirFunctionSymbol<*>): FunctionInfoResult =
        when (val state = states[symbol]) {
            is FunctionInfoComputationState.Computing ->
                FunctionInfoResult.Failed(
                    MhpAnalysisException("RECURSIVE_FUNCTION", symbol.callableId.toString()),
                )
            is FunctionInfoComputationState.Computed -> FunctionInfoResult.Found(state.info)
            is FunctionInfoComputationState.Failed -> FunctionInfoResult.Failed(state.exception)
            null ->
                getHardcodedTree(symbol)
                    ?.let { FunctionInfoResult.Found(it) }
                    ?: FunctionInfoResult.NotFound
        }

    private fun getHardcodedTree(symbol: FirFunctionSymbol<*>): FunctionInfo? {
        val tree =
            when (symbol.callableId) {
                FunctionNames.coroutineScope -> {
                    val blockParam = symbol.valueParameterSymbols.single()
                    val scope = ScopeId(Location.Special("<coroutine scope>"))
                    val arg = ArgumentValue.Scope(scope)
                    AccessTree.Scope(
                        scope,
                        AccessTree.invoke(
                            ValueSymbol.Value(blockParam),
                            args = listOf(arg),
                        ),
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
                        scope,
                        AccessTree.invoke(
                            ValueSymbol.Value(blockParam),
                            args = listOf(arg),
                        ),
                    )
                }

                FunctionNames.withContext -> {
                    val contextParam = symbol.valueParameterSymbols.first()
                    val blockParam = symbol.valueParameterSymbols.last()
                    val contextSymbol = ValueSymbol.Value(contextParam)
                    val context = CoroutineContext.Reference(contextSymbol)
                    val arg = ArgumentValue.Reference(contextSymbol)
                    AccessTree.Context(
                        context,
                        AccessTree.invoke(
                            ValueSymbol.Value(blockParam),
                            args = listOf(arg),
                        ),
                    )
                }

                // T.let { block(this) } — receiver flows as regular parameter
                FunctionNames.let -> {
                    val receiverSymbol = symbol.receiverParameterSymbol
                    requireNotNull(receiverSymbol) { "let function should have a receiver parameter" }
                    val blockParam = symbol.valueParameterSymbols.single()
                    val receiverRef = ArgumentValue.Reference(ValueSymbol.fromSymbol(receiverSymbol))
                    AccessTree.invoke(ValueSymbol.Value(blockParam), args = listOf(receiverRef))
                }

                // T.also { block(this) } — receiver flows as regular parameter
                FunctionNames.also -> {
                    val receiverSymbol = symbol.receiverParameterSymbol
                    requireNotNull(receiverSymbol) { "also function should have a receiver parameter" }
                    val blockParam = symbol.valueParameterSymbols.single()
                    val receiverRef = ArgumentValue.Reference(ValueSymbol.fromSymbol(receiverSymbol))
                    AccessTree.invoke(ValueSymbol.Value(blockParam), args = listOf(receiverRef))
                }

                // T.run { this.block() } — receiver flows as lambda receiver
                // run { block() } — no receiver, no args
                FunctionNames.run -> {
                    val blockParam = symbol.valueParameterSymbols.single()
                    val receiverSymbol = symbol.receiverParameterSymbol
                    if (receiverSymbol != null) {
                        val receiverRef = ArgumentValue.Reference(ValueSymbol.fromSymbol(receiverSymbol))
                        AccessTree.invoke(ValueSymbol.Value(blockParam), args = listOf(receiverRef))
                    } else {
                        AccessTree.invoke(ValueSymbol.Value(blockParam), args = emptyList())
                    }
                }

                // T.apply { this.block() } — receiver flows as lambda receiver
                FunctionNames.apply -> {
                    val receiverSymbol = symbol.receiverParameterSymbol
                    requireNotNull(receiverSymbol) { "apply function should have a receiver parameter" }
                    val blockParam = symbol.valueParameterSymbols.single()
                    val receiverRef = ArgumentValue.Reference(ValueSymbol.fromSymbol(receiverSymbol))
                    AccessTree.invoke(ValueSymbol.Value(blockParam), args = listOf(receiverRef))
                }

                // with(receiver) { receiver.block() } — first param flows as lambda receiver
                FunctionNames.with -> {
                    val receiverParam = symbol.valueParameterSymbols.first()
                    val blockParam = symbol.valueParameterSymbols.last()
                    val receiverRef = ArgumentValue.Reference(ValueSymbol.Value(receiverParam))
                    AccessTree.invoke(ValueSymbol.Value(blockParam), args = listOf(receiverRef))
                }

                // synchronized(lock) { block() } — lock not passed to block
                FunctionNames.synchronized -> {
                    val blockParam = symbol.valueParameterSymbols.last()
                    AccessTree.invoke(ValueSymbol.Value(blockParam), args = emptyList())
                }

                // repeat(times) { action(index) } — index is unhandled
                FunctionNames.repeat -> {
                    val actionParam = symbol.valueParameterSymbols.last()
                    AccessTree.Repeat(
                        listOf(
                            AccessTree.invoke(ValueSymbol.Value(actionParam), args = listOf(ArgumentValue.Unhandled)),
                        ),
                    )
                }

                // Iterable/Map/Iterator.forEach { action(element) } — element is unhandled
                FunctionNames.forEach -> {
                    val actionParam = symbol.valueParameterSymbols.single()
                    AccessTree.Repeat(
                        listOf(
                            AccessTree.invoke(ValueSymbol.Value(actionParam), args = listOf(ArgumentValue.Unhandled)),
                        ),
                    )
                }

                // Iterable/Map.map { transform(element) } — element is unhandled
                FunctionNames.map -> {
                    val transformParam = symbol.valueParameterSymbols.single()
                    AccessTree.Repeat(
                        listOf(
                            AccessTree.invoke(
                                ValueSymbol.Value(transformParam),
                                args = listOf(ArgumentValue.Unhandled),
                            ),
                        ),
                    )
                }

                // Iterable/Map.filter { predicate(element) } — element is unhandled
                FunctionNames.filter -> {
                    val predicateParam = symbol.valueParameterSymbols.single()
                    AccessTree.Repeat(
                        listOf(
                            AccessTree.invoke(
                                ValueSymbol.Value(predicateParam),
                                args = listOf(ArgumentValue.Unhandled),
                            ),
                        ),
                    )
                }

                // Iterable/Map.flatMap { transform(element) } — element is unhandled
                FunctionNames.flatMap -> {
                    val transformParam = symbol.valueParameterSymbols.single()
                    AccessTree.Repeat(
                        listOf(
                            AccessTree.invoke(
                                ValueSymbol.Value(transformParam),
                                args = listOf(ArgumentValue.Unhandled),
                            ),
                        ),
                    )
                }

                // buildList { builderAction(this) } — builder is unhandled
                FunctionNames.buildList -> {
                    val builderActionParam = symbol.valueParameterSymbols.last()
                    AccessTree.invoke(ValueSymbol.Value(builderActionParam), args = listOf(ArgumentValue.Unhandled))
                }

                // buildSet { builderAction(this) } — builder is unhandled
                FunctionNames.buildSet -> {
                    val builderActionParam = symbol.valueParameterSymbols.last()
                    AccessTree.invoke(ValueSymbol.Value(builderActionParam), args = listOf(ArgumentValue.Unhandled))
                }

                // buildMap { builderAction(this) } — builder is unhandled
                FunctionNames.buildMap -> {
                    val builderActionParam = symbol.valueParameterSymbols.last()
                    AccessTree.invoke(ValueSymbol.Value(builderActionParam), args = listOf(ArgumentValue.Unhandled))
                }

                // buildString { builderAction(this) } — builder is unhandled
                FunctionNames.buildString -> {
                    val builderActionParam = symbol.valueParameterSymbols.last()
                    AccessTree.invoke(ValueSymbol.Value(builderActionParam), args = listOf(ArgumentValue.Unhandled))
                }

                else -> null
            }

        return tree?.let { FunctionInfo.from(it, isSynthetic = true) }
    }

    private sealed interface FunctionInfoComputationState {
        data object Computing : FunctionInfoComputationState

        data class Computed(
            val info: FunctionInfo,
        ) : FunctionInfoComputationState

        data class Failed(
            val exception: MhpAnalysisException,
        ) : FunctionInfoComputationState
    }

    sealed interface FunctionInfoResult {
        data class Found(
            val info: FunctionInfo,
        ) : FunctionInfoResult

        data object NotFound : FunctionInfoResult

        data class Failed(
            val exception: MhpAnalysisException,
        ) : FunctionInfoResult
    }
}

val FirSession.mhpFunctionInfoStorage: MhpFunctionInfoStorage by FirSession.sessionComponentAccessor()
