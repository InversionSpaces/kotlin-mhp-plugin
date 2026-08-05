package org.jetbrains.kotlin.mhp.models

class AnalysisScope private constructor(
    private val bindings: Map<ValueSymbol, ResolvedValue>,
    private val parent: AnalysisScope?,
    private val locations: List<Location>,
) {
    sealed interface ResolvedValue {
        val value: ArgumentValue
        val isTree: Boolean get() = tree != null

        val reference: ArgumentValue.Reference?

        val tree: ArgumentValue.Tree?

        data class Value(
            override val value: ArgumentValue,
        ) : ResolvedValue {
            override val isTree: Boolean = false

            override val reference: ArgumentValue.Reference?
                get() = value as? ArgumentValue.Reference

            override val tree: ArgumentValue.Tree? get() = null
        }

        data class Tree(
            override val value: ArgumentValue.Tree,
            val definitionScope: AnalysisScope,
        ) : ResolvedValue {
            override val isTree: Boolean = true

            override val reference: ArgumentValue.Reference? get() = null

            override val tree: ArgumentValue.Tree? get() = value
        }
    }

    fun resolve(argument: ArgumentValue): ResolvedValue =
        when (argument) {
            is ArgumentValue.Reference -> resolve(argument.symbol)
            is ArgumentValue.Tree -> ResolvedValue.Tree(argument, this)
            is ArgumentValue.Scope -> ResolvedValue.Value(ArgumentValue.Scope(resolve(argument.scope)))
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

    fun resolve(arguments: CallArgumentMapping): Map<ValueSymbol, ResolvedValue> =
        arguments.bindings.mapValues { (_, value) ->
            resolve(value)
        }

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

    fun enterCall(
        arguments: Map<ValueSymbol, ResolvedValue>,
        location: Location,
    ): AnalysisScope =
        AnalysisScope(
            bindings = arguments,
            parent = this,
            locations = locations + location,
        )

    fun enterInvoke(
        definitionScope: AnalysisScope,
        arguments: CallArgumentMapping,
    ): AnalysisScope =
        AnalysisScope(
            bindings = resolve(arguments),
            parent = definitionScope,
            locations = locations,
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

    companion object {
        fun root(): AnalysisScope =
            AnalysisScope(
                bindings = emptyMap(),
                parent = null,
                locations = emptyList(),
            )
    }
}
