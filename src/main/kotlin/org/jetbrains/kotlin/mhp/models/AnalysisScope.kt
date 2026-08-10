package org.jetbrains.kotlin.mhp.models

class AnalysisScope private constructor(
    private val bindings: Map<ArgumentSymbol, ResolvedValue>,
    private val parent: AnalysisScope?,
) {
    sealed interface ResolvedValue {
        val isTree: Boolean get() = this is Tree
        val reference: ArgumentValue.Reference?
            get() = (this as? Value)?.value as? ArgumentValue.Reference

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
            is ArgumentValue.Reference -> resolve(argument.symbol)
            is ArgumentValue.Tree -> ResolvedValue.Tree(argument, this)
            is ArgumentValue.Irrelevant,
            is ArgumentValue.Unhandled,
                -> ResolvedValue.Value(argument)
        }

    fun resolve(symbol: ValueSymbol): ResolvedValue =
        resolveOrNull(symbol) ?: ResolvedValue.Value(ArgumentValue.Reference(symbol))

    fun resolveOrNull(symbol: ValueSymbol): ResolvedValue? =
        getLocal(symbol) ?: parent?.resolveOrNull(symbol)

    fun resolve(arguments: CallArgumentMapping): Map<ArgumentSymbol, ResolvedValue> =
        arguments.mapValues(::resolve)

    val hasTreeBinding: Boolean
        get() = bindings.values.any { it.isTree } || parent?.hasTreeBinding == true

    fun resolve(scope: CoroutineScope): CoroutineScope = scope.mapReferenceOrSelf {
        val arg = resolve(it).valueOrError()
        arg.referenceOrError()?.let { symbol ->
            CoroutineScope.Reference(symbol)
        } ?: CoroutineScope.Unknown
    }

    fun resolve(context: CoroutineContext): CoroutineContext = context.mapReferenceOrSelf {
        val arg = resolve(it).valueOrError()
        arg.referenceOrError()?.let { symbol ->
            if (symbol == SyntheticValue.InheritedCoroutineContext) {
                CoroutineContext.Current
            } else {
                CoroutineContext.Reference(symbol)
            }
        } ?: CoroutineContext.Unknown
    }

    fun enterCall(arguments: Map<ArgumentSymbol, ResolvedValue>): AnalysisScope =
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
                ResolvedValue.Value(ArgumentValue.Reference(PropertyReference(rootReference.symbol, symbol.symbol)))
            }

            is SyntheticValue.FreshCoroutineScope,
            SyntheticValue.InheritedCoroutineContext,
            is ExpressionValue,
            is ClassReference,
                -> null
        }

    companion object {
        fun root(): AnalysisScope = AnalysisScope(bindings = emptyMap(), parent = null)

        fun resolved(arguments: Map<ArgumentSymbol, ResolvedValue>): AnalysisScope = AnalysisScope(arguments, null)
    }
}
