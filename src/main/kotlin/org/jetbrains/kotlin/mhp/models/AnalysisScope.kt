package org.jetbrains.kotlin.mhp.models

class AnalysisScope private constructor(
    private val bindings: Map<ArgumentSymbol, ResolvedValue>,
    private val parent: AnalysisScope?,
) {
    sealed interface ResolvedValue {
        val value: ArgumentValue
        val isTree: Boolean get() = this is Tree
        val reference: ArgumentValue.Reference? get() = value as? ArgumentValue.Reference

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
            is ArgumentValue.Scope -> ResolvedValue.Value(argument)
            is ArgumentValue.Context ->
                resolve(argument.context)
                    ?.let { ResolvedValue.Value(ArgumentValue.Context(it)) }
                    ?: ResolvedValue.Value(ArgumentValue.Unhandled)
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

    fun resolve(scope: CoroutineScope): CoroutineScope =
        when (scope) {
            CoroutineScope.Current -> scope
            is CoroutineScope.Defined -> scope
            is CoroutineScope.Reference ->
                when (val value = resolve(scope.symbol).value) {
                    is ArgumentValue.Reference -> CoroutineScope.Reference(value.symbol)
                    is ArgumentValue.Scope -> CoroutineScope.Defined(value.scope)
                    is ArgumentValue.Irrelevant,
                    is ArgumentValue.Unhandled,
                    -> CoroutineScope.Unknown

                    is ArgumentValue.Context ->
                        error("Coroutine scope reference ${scope.symbol.render()} resolved to a context")

                    is ArgumentValue.Tree ->
                        error("Coroutine scope reference ${scope.symbol.render()} resolved to a tree")
                }
            CoroutineScope.Unknown -> scope
        }

    fun resolve(context: CoroutineContext): CoroutineContext? =
        when (context) {
            CoroutineContext.Current -> context
            CoroutineContext.Unknown -> null
            is CoroutineContext.Dynamic -> context
            is CoroutineContext.Reference ->
                when (val value = resolve(context.symbol).value) {
                    is ArgumentValue.Reference -> CoroutineContext.Reference(value.symbol)
                    is ArgumentValue.Context -> value.context
                    is ArgumentValue.Irrelevant,
                    is ArgumentValue.Unhandled,
                    -> null

                    is ArgumentValue.Scope ->
                        error("Coroutine context reference ${context.symbol.render()} resolved to a scope")

                    is ArgumentValue.Tree ->
                        error("Coroutine context reference ${context.symbol.render()} resolved to a tree")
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

            is ClassReference -> null
        }

    companion object {
        fun root(): AnalysisScope = AnalysisScope(bindings = emptyMap(), parent = null)

        fun resolved(arguments: Map<ArgumentSymbol, ResolvedValue>): AnalysisScope = AnalysisScope(arguments, null)
    }
}
