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
import org.jetbrains.kotlin.mhp.models.LocatedValue
import org.jetbrains.kotlin.mhp.models.Location
import org.jetbrains.kotlin.mhp.models.SyntheticValue
import org.jetbrains.kotlin.mhp.models.ValueInstance
import org.jetbrains.kotlin.mhp.models.ValueSymbol
import org.jetbrains.kotlin.mhp.models.toArgumentSymbol

class MhpFunctionInfoStorage(
    session: FirSession,
) : FirExtensionSessionComponent(session) {
    private val results = mutableMapOf<FirFunctionSymbol<*>, FunctionInfoResult>()

    fun compute(
        symbol: FirFunctionSymbol<*>,
        block: () -> AccessTree,
    ): AccessTree =
        try {
            block().also {
                results[symbol] = FunctionInfoResult.Found(it)
            }
        } catch (e: Exception) {
            results[symbol] =
                FunctionInfoResult.Failed(
                    e as? MhpAnalysisException
                        ?: MhpAnalysisException("ANALYSIS_FAILED", "${e::class.simpleName}: ${e.message}"),
                )
            throw e
        }

    fun get(symbol: FirFunctionSymbol<*>): FunctionInfoResult =
        results[symbol]
            ?: getHardcodedTree(symbol)
                ?.let { FunctionInfoResult.Found(it) }
            ?: FunctionInfoResult.NotFound

    private fun getHardcodedTree(symbol: FirFunctionSymbol<*>): AccessTree? {
        val location = Location.Special("<${symbol.callableId}>")

        fun invoke(
            target: ValueSymbol,
            vararg arguments: ArgumentValue,
        ): AccessTree =
            AccessTree.invoke(
                target,
                arguments.map(::LocatedValue),
                location,
            )

        val tree = when (symbol.callableId) {
            FunctionNames.coroutineScope -> {
                val blockParam = symbol.valueParameterSymbols.single()
                val scopeSymbol = SyntheticValue.DefinedCoroutineScope
                val arg = ArgumentValue.Value(scopeSymbol)
                val block = invoke(blockParam.toArgumentSymbol(), arg)
                AccessTree.scope(child = block)
            }

            FunctionNames.launch,
            FunctionNames.async,
            -> {
                val receiverSymbol = symbol.receiverParameterSymbol
                requireNotNull(receiverSymbol) {
                    "Coroutine builder should have a receiver parameter"
                }
                val blockParam = symbol.valueParameterSymbols.last()
                val contextParam = symbol.valueParameterSymbols.first()
                val scopeSymbol = receiverSymbol.toArgumentSymbol()
                val scope = CoroutineScope.Reference(ValueInstance.fromSymbol(scopeSymbol))
                val context = CoroutineContext.Reference(ValueInstance.fromSymbol(contextParam.toArgumentSymbol()))
                val arg = ArgumentValue.Value(scopeSymbol)
                val block = invoke(blockParam.toArgumentSymbol(), arg)
                AccessTree.launch(
                    child = block,
                    scope = scope,
                    context = context,
                )
            }

            FunctionNames.withContext -> {
                val contextParam = symbol.valueParameterSymbols.first()
                val blockParam = symbol.valueParameterSymbols.last()
                val contextSymbol = contextParam.toArgumentSymbol()
                val context = CoroutineContext.Reference(ValueInstance.fromSymbol(contextSymbol))
                val scopeSymbol = SyntheticValue.DefinedCoroutineScope
                val arg = ArgumentValue.Value(scopeSymbol)
                val block = invoke(blockParam.toArgumentSymbol(), arg)
                AccessTree.scope(
                    child =
                        AccessTree.context(
                            child = block,
                            context = context,
                        ),
                )
            }

            // T.let { block(this) } - receiver flows as regular parameter
            FunctionNames.let -> {
                val receiverSymbol = symbol.receiverParameterSymbol
                requireNotNull(receiverSymbol) { "let function should have a receiver parameter" }
                val blockParam = symbol.valueParameterSymbols.single()
                val receiverRef = ArgumentValue.Value(receiverSymbol.toArgumentSymbol())
                invoke(blockParam.toArgumentSymbol(), receiverRef)
            }

            // T.also { block(this) } - receiver flows as regular parameter
            FunctionNames.also -> {
                val receiverSymbol = symbol.receiverParameterSymbol
                requireNotNull(receiverSymbol) { "also function should have a receiver parameter" }
                val blockParam = symbol.valueParameterSymbols.single()
                val receiverRef = ArgumentValue.Value(receiverSymbol.toArgumentSymbol())
                invoke(blockParam.toArgumentSymbol(), receiverRef)
            }

            // T.run { this.block() } - receiver flows as lambda receiver
            // run { block() } - no receiver, no args
            FunctionNames.run -> {
                val blockParam = symbol.valueParameterSymbols.single()
                val receiverSymbol = symbol.receiverParameterSymbol
                if (receiverSymbol != null) {
                    val receiverRef = ArgumentValue.Value(receiverSymbol.toArgumentSymbol())
                    invoke(blockParam.toArgumentSymbol(), receiverRef)
                } else {
                    invoke(blockParam.toArgumentSymbol())
                }
            }

            // T.apply { this.block() } - receiver flows as lambda receiver
            FunctionNames.apply -> {
                val receiverSymbol = symbol.receiverParameterSymbol
                requireNotNull(receiverSymbol) { "apply function should have a receiver parameter" }
                val blockParam = symbol.valueParameterSymbols.single()
                val receiverRef = ArgumentValue.Value(receiverSymbol.toArgumentSymbol())
                invoke(blockParam.toArgumentSymbol(), receiverRef)
            }

            // with(receiver) { receiver.block() } - first param flows as lambda receiver
            FunctionNames.with -> {
                val receiverParam = symbol.valueParameterSymbols.first()
                val blockParam = symbol.valueParameterSymbols.last()
                val receiverRef = ArgumentValue.Value(receiverParam.toArgumentSymbol())
                invoke(blockParam.toArgumentSymbol(), receiverRef)
            }

            // synchronized(lock) { block() } - lock not passed to block
            FunctionNames.synchronized -> {
                val blockParam = symbol.valueParameterSymbols.last()
                invoke(blockParam.toArgumentSymbol())
            }

            // repeat(times) { action(index) } - index is unhandled
            FunctionNames.repeat -> {
                val actionParam = symbol.valueParameterSymbols.last()
                AccessTree.repeat(
                    invoke(actionParam.toArgumentSymbol(), ArgumentValue.Unhandled),
                    location = location,
                )
            }

            // Iterable/Map/Iterator.forEach { action(element) } - element is unhandled
            FunctionNames.forEach -> {
                val actionParam = symbol.valueParameterSymbols.single()
                AccessTree.repeat(
                    invoke(actionParam.toArgumentSymbol(), ArgumentValue.Unhandled),
                    location = location,
                )
            }

            // Iterable/Map.map { transform(element) } - element is unhandled
            FunctionNames.map -> {
                val transformParam = symbol.valueParameterSymbols.single()
                AccessTree.repeat(
                    invoke(transformParam.toArgumentSymbol(), ArgumentValue.Unhandled),
                    location = location,
                )
            }

            // Iterable/Map.filter { predicate(element) } - element is unhandled
            FunctionNames.filter -> {
                val predicateParam = symbol.valueParameterSymbols.single()
                AccessTree.repeat(
                    invoke(predicateParam.toArgumentSymbol(), ArgumentValue.Unhandled),
                    location = location,
                )
            }

            // Iterable/Map.flatMap { transform(element) } - element is unhandled
            FunctionNames.flatMap -> {
                val transformParam = symbol.valueParameterSymbols.single()
                AccessTree.repeat(
                    invoke(transformParam.toArgumentSymbol(), ArgumentValue.Unhandled),
                    location = location,
                )
            }

            // buildList { builderAction(this) } - builder is unhandled
            FunctionNames.buildList -> {
                val builderActionParam = symbol.valueParameterSymbols.last()
                invoke(builderActionParam.toArgumentSymbol(), ArgumentValue.Unhandled)
            }

            // buildSet { builderAction(this) } - builder is unhandled
            FunctionNames.buildSet -> {
                val builderActionParam = symbol.valueParameterSymbols.last()
                invoke(builderActionParam.toArgumentSymbol(), ArgumentValue.Unhandled)
            }

            // buildMap { builderAction(this) } - builder is unhandled
            FunctionNames.buildMap -> {
                val builderActionParam = symbol.valueParameterSymbols.last()
                invoke(builderActionParam.toArgumentSymbol(), ArgumentValue.Unhandled)
            }

            // buildString { builderAction(this) } - builder is unhandled
            FunctionNames.buildString -> {
                val builderActionParam = symbol.valueParameterSymbols.last()
                invoke(builderActionParam.toArgumentSymbol(), ArgumentValue.Unhandled)
            }

            else -> null
        }

        return tree
    }

    sealed interface FunctionInfoResult {
        data class Found(
            val info: AccessTree,
        ) : FunctionInfoResult

        data object NotFound : FunctionInfoResult

        data class Failed(
            val exception: MhpAnalysisException,
        ) : FunctionInfoResult
    }
}

val FirSession.mhpFunctionInfoStorage: MhpFunctionInfoStorage by FirSession.sessionComponentAccessor()
