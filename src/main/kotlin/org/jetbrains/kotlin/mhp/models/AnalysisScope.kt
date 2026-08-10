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
        getLocal(symbol)
            ?: parent?.resolve(symbol)
            ?: ResolvedValue.Value(ArgumentValue.Reference(symbol))

    fun resolve(arguments: CallArgumentMapping): Map<ArgumentSymbol, ResolvedValue> =
        arguments.mapValues(::resolve)

    fun hasTreeBinding(): Boolean =
        bindings.values.any { it.isTree } || parent?.hasTreeBinding() == true

    fun resolve(scope: CoroutineScope): CoroutineScope = scope.mapReferenceOrSelf {
        when (val resolved = resolve(it)) {
            is ResolvedValue.Value ->
                when (val value = resolved.value) {
                    is ArgumentValue.Reference -> CoroutineScope.Reference(value.symbol)
                    is ArgumentValue.Irrelevant,
                    is ArgumentValue.Unhandled,
                        -> CoroutineScope.Unknown

                    is ArgumentValue.Tree -> error("Coroutine scope reference ${it.render()} resolved to a tree")
                }

            is ResolvedValue.Tree -> error("Coroutine scope reference ${it.render()} resolved to a tree")
        }
    }

    fun resolve(context: CoroutineContext): CoroutineContext = context.mapReferenceOrSelf {
        when (val resolved = resolve(it)) {
            is ResolvedValue.Value ->
                when (val value = resolved.value) {
                    is ArgumentValue.Reference ->
                        if (value.symbol == SyntheticValue.InheritedCoroutineContext) {
                            CoroutineContext.Current
                        } else {
                            CoroutineContext.Reference(value.symbol)
                        }
                    is ArgumentValue.Irrelevant,
                    is ArgumentValue.Unhandled,
                        -> CoroutineContext.Unknown

                    is ArgumentValue.Tree -> error("Coroutine context reference ${it.render()} resolved to a tree")
                }

            is ResolvedValue.Tree -> error("Coroutine context reference ${it.render()} resolved to a tree")
        }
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
