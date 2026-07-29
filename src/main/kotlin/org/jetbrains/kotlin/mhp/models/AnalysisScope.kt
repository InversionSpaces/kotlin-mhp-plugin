package org.jetbrains.kotlin.mhp.models

import org.jetbrains.kotlin.fir.symbols.impl.FirFunctionSymbol
import org.jetbrains.kotlin.mhp.MhpAnalysisException

class AnalysisScope private constructor(
    private val bindings: Map<ValueSymbol, ResolvedValue>,
    private val parent: AnalysisScope?,
    private val locations: List<Location>,
    private val activeFunctions: Set<FirFunctionSymbol<*>>,
) {
    sealed interface ResolvedValue {
        val value: ArgumentValue

        data class Value(
            override val value: ArgumentValue,
        ) : ResolvedValue

        data class Tree(
            override val value: ArgumentValue.Tree,
            val definitionScope: AnalysisScope,
        ) : ResolvedValue
    }

    fun resolve(argument: ArgumentValue): ResolvedValue =
        when (argument) {
            is ArgumentValue.Reference -> resolve(argument.symbol)
            is ArgumentValue.Tree -> ResolvedValue.Tree(argument, this)
            is ArgumentValue.Scope -> ResolvedValue.Value(ArgumentValue.Scope(resolve(argument.scope)))
            is ArgumentValue.Irrelevant,
            is ArgumentValue.Unhandled,
            -> ResolvedValue.Value(argument)
        }

    fun resolve(symbol: ValueSymbol): ResolvedValue =
        getLocal(symbol)
            ?: parent?.resolve(symbol)
            ?: ResolvedValue.Value(ArgumentValue.Reference(symbol))

    fun resolve(scope: ScopeId): ScopeId =
        locations.foldRight(scope) { location, resolved ->
            resolved.prepend(location)
        }

    fun resolve(scope: CoroutineScope): CoroutineScope =
        when (scope) {
            CoroutineScope.Current -> scope
            is CoroutineScope.Defined -> CoroutineScope.Defined(resolve(scope.id))
            is CoroutineScope.Reference ->
                when (val value = resolve(scope.symbol).value) {
                    is ArgumentValue.Reference -> CoroutineScope.Reference(value.symbol)
                    is ArgumentValue.Scope -> CoroutineScope.Defined(value.scope)
                    is ArgumentValue.Irrelevant,
                    is ArgumentValue.Tree,
                    is ArgumentValue.Unhandled,
                    -> CoroutineScope.Unknown
                }
            CoroutineScope.Unknown -> scope
        }

    fun resolve(context: CoroutineContext): CoroutineContext =
        when (context) {
            CoroutineContext.Current -> context
            is CoroutineContext.Reference ->
                when (val value = resolve(context.symbol).value) {
                    is ArgumentValue.Reference -> CoroutineContext.Reference(value.symbol)
                    is ArgumentValue.Irrelevant,
                    is ArgumentValue.Scope,
                    is ArgumentValue.Tree,
                    is ArgumentValue.Unhandled,
                    -> CoroutineContext.Unknown
                }
            CoroutineContext.Unknown -> context
        }

    fun enterCall(
        symbol: FirFunctionSymbol<*>,
        arguments: CallArgumentMapping,
        location: Location,
        checkRecursion: Boolean,
    ): AnalysisScope {
        if (checkRecursion && symbol in activeFunctions) {
            throw MhpAnalysisException("RECURSIVE_FUNCTION", symbol.callableId.toString())
        }
        return materialize(
            arguments = arguments,
            parent = this,
            locations = locations + location,
            activeFunctions = if (checkRecursion) activeFunctions + symbol else activeFunctions,
        )
    }

    fun enterInvoke(
        definitionScope: AnalysisScope,
        arguments: CallArgumentMapping,
    ): AnalysisScope =
        materialize(
            arguments = arguments,
            parent = definitionScope,
            locations = locations,
            activeFunctions = activeFunctions,
        )

    private fun getLocal(symbol: ValueSymbol): ResolvedValue? =
        when (symbol) {
            is ValueSymbol.Value,
            is ValueSymbol.Receiver,
            is ValueSymbol.ClassThis,
            -> bindings[symbol]
            is ValueSymbol.Property -> {
                val root = symbol.root ?: return null
                val rootValue = getLocal(root) ?: return null
                val rootReference = rootValue.value as? ArgumentValue.Reference ?: return rootValue
                ResolvedValue.Value(
                    ArgumentValue.Reference(ValueSymbol.Property(rootReference.symbol, symbol.symbol)),
                )
            }
            is ValueSymbol.ClassRef -> null
        }

    private fun materialize(
        arguments: CallArgumentMapping,
        parent: AnalysisScope,
        locations: List<Location>,
        activeFunctions: Set<FirFunctionSymbol<*>>,
    ): AnalysisScope =
        AnalysisScope(
            bindings =
                buildMap {
                    arguments.valueParams.forEach { (symbol, value) ->
                        put(ValueSymbol.Value(symbol), resolve(value))
                    }
                    arguments.receiverParams.forEach { (symbol, value) ->
                        put(ValueSymbol.Receiver(symbol), resolve(value))
                    }
                    arguments.classThisParams.forEach { (symbol, value) ->
                        put(ValueSymbol.ClassThis(symbol), resolve(value))
                    }
                },
            parent = parent,
            locations = locations,
            activeFunctions = activeFunctions,
        )

    companion object {
        fun root(symbol: FirFunctionSymbol<*>): AnalysisScope =
            AnalysisScope(
                bindings = emptyMap(),
                parent = null,
                locations = emptyList(),
                activeFunctions = setOf(symbol),
            )
    }
}
