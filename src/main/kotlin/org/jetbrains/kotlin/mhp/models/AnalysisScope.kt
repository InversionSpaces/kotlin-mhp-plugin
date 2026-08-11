package org.jetbrains.kotlin.mhp.models

class AnalysisScope private constructor(
    private val bindings: Map<ParameterSymbol, ResolvedValue>,
    private val parent: AnalysisScope?,
) {
    sealed interface ResolvedValue {
        val isTree: Boolean get() = this is Tree
        val reference: ArgumentValue.Value?
            get() = (this as? Value)?.value as? ArgumentValue.Value

        data class Value(
            val value: ArgumentValue,
        ) : ResolvedValue

        data class Tree(
            val value: ArgumentValue.Tree,
            val definitionScope: AnalysisScope,
        ) : ResolvedValue

        fun valueOrError(): ArgumentValue =
            (this as? Value)?.value ?: error("Unexpected $this, expected value")
    }

    fun resolve(argument: ArgumentValue): ResolvedValue =
        when (argument) {
            is ArgumentValue.Value -> resolve(argument.instance)
            is ArgumentValue.Tree -> ResolvedValue.Tree(argument, this)
            is ArgumentValue.Irrelevant,
            is ArgumentValue.Unhandled,
                -> ResolvedValue.Value(argument)
        }

    fun resolve(instance: ValueInstance): ResolvedValue {
        val resolved = resolveOrNull(instance.symbol)
            ?: return ResolvedValue.Value(ArgumentValue.Value(instance))
        if (instance is ValueInstance.Uninstantiated) return resolved

        val reference = resolved.reference ?: return resolved
        return ResolvedValue.Value(
            ArgumentValue.Value(instance.withSymbol(reference.symbol)),
        )
    }

    fun resolveOrNull(symbol: ValueSymbol): ResolvedValue? =
        getLocal(symbol) ?: parent?.resolveOrNull(symbol)

    fun resolve(arguments: CallArgumentMapping): Map<ParameterSymbol, ResolvedValue> =
        arguments.mapValues(::resolve)

    val hasTreeBinding: Boolean
        get() = bindings.values.any { it.isTree } || parent?.hasTreeBinding == true

    fun resolve(scope: CoroutineScope): CoroutineScope = scope.mapInstance { instance ->
        val arg = resolve(instance).valueOrError()
        val ref = arg as? ArgumentValue.Value ?: return CoroutineScope.Unknown
        if (ref.symbol == SyntheticValue.DefinedCoroutineScope) {
            return CoroutineScope.Current
        }

        ref.instance
    }

    fun resolve(context: CoroutineContext): CoroutineContext = context.mapInstance { instance ->
        val arg = resolve(instance).valueOrError()
        val ref = arg as? ArgumentValue.Value ?: return CoroutineContext.Unknown
        if (ref.symbol == SyntheticValue.InheritedCoroutineContext) {
            return CoroutineContext.Current
        }

        ref.instance
    }

    fun enterCall(arguments: Map<ParameterSymbol, ResolvedValue>): AnalysisScope =
        AnalysisScope(bindings = arguments, parent = this)

    fun enterInvoke(
        definitionScope: AnalysisScope,
        arguments: CallArgumentMapping,
    ): AnalysisScope =
        AnalysisScope(bindings = resolve(arguments), parent = definitionScope)

    private fun getLocal(symbol: ValueSymbol): ResolvedValue? =
        when (symbol) {
            is ValueParameter,
            is ReceiverParameter,
            is ClassThis,
                -> bindings[symbol]

            is PropertyReference -> {
                val root = symbol.root ?: return null
                val rootValue = getLocal(root) ?: return null
                val rootReference = rootValue.reference ?: return rootValue
                val property = PropertyReference(rootReference.symbol, symbol.symbol)
                ResolvedValue.Value(ArgumentValue.Value(rootReference.instance.withSymbol(property)))
            }

            is SyntheticValue,
            is ExpressionValue,
            is ClassReference,
                -> null
        }

    companion object {
        fun root(): AnalysisScope = AnalysisScope(bindings = emptyMap(), parent = null)

        fun resolved(arguments: Map<ParameterSymbol, ResolvedValue>): AnalysisScope = AnalysisScope(arguments, null)
    }
}
