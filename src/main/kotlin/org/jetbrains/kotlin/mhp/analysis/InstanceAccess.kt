package org.jetbrains.kotlin.mhp.analysis

import org.jetbrains.kotlin.mhp.models.*

data class InstanceAccess(
    val instance: ValueInstance,
    val type: AccessType,
    val scope: CoroutineScope = CoroutineScope.Current,
    val context: CoroutineContext = CoroutineContext.Current,
) {
    val symbol: ValueSymbol get() = instance.symbol

    fun replaceCurrentScope(target: CoroutineScope): InstanceAccess =
        if (scope == CoroutineScope.Current) copy(scope = target) else this

    fun replaceCurrentContext(target: CoroutineContext): InstanceAccess =
        if (context == CoroutineContext.Current) copy(context = target) else this

    fun prependToken(token: Token): InstanceAccess =
        copy(
            instance = instance.prependToken(token),
            scope = scope.mapInstance { it.prependToken(token) },
            context = context.mapInstance { it.prependToken(token) },
        )

    fun renameIteration(
        loop: Location,
        from: Int,
        to: Int,
    ): InstanceAccess =
        copy(
            instance = instance.renameIteration(loop, from, to),
            scope = scope.mapInstance { it.renameIteration(loop, from, to) },
            context = context.mapInstance { it.renameIteration(loop, from, to) },
        )

    fun substitute(from: AnalysisScope): InstanceAccess? {
        val arg = from.resolve(instance).valueOrError()
        val newInstance = arg.referenceInstance() ?: return null

        return copy(
            instance = newInstance.takeIf { it.symbol.nonSynthetic() != null } ?: return null,
            scope = from.resolve(scope),
            context = from.resolve(context),
        )
    }

    fun instantiateLocals(locals: Set<ValueSymbol>): InstanceAccess =
        mapInstances { inst ->
            inst.instantiate { symbol ->
                symbol.findRoot { it in locals } != null
            }
        }

    fun instantiateDynamic(): InstanceAccess =
        mapInstances { it.instantiate { s -> s is ExpressionValue } }

    private fun mapInstances(f: (ValueInstance) -> ValueInstance): InstanceAccess = copy(
        instance = f(instance),
        scope = scope.mapInstance(f),
        context = context.mapInstance(f),
    )

    companion object {
        fun current(symbol: ValueSymbol, type: AccessType): InstanceAccess =
            InstanceAccess(ValueInstance.fromSymbol(symbol), type)
    }
}

private fun ArgumentValue.referenceInstance(): ValueInstance? = when (this) {
    is ArgumentValue.Value -> instance
    is ArgumentValue.Irrelevant, is ArgumentValue.Unhandled -> null
    is ArgumentValue.Tree -> error("Unexpected $this, expected reference")
}

data class TrackedAccess(
    val access: InstanceAccess,
    val trace: List<ResolvedSource> = emptyList(),
    val argumentFlow: List<ResolvedSource> = emptyList(),
) {
    val symbol: ValueSymbol get() = access.symbol
    val type: AccessType get() = access.type
    val scope: CoroutineScope get() = access.scope
    val context: CoroutineContext get() = access.context

    fun replaceCurrentScope(target: CoroutineScope): TrackedAccess =
        copy(access = access.replaceCurrentScope(target))

    fun replaceCurrentContext(target: CoroutineContext): TrackedAccess =
        copy(access = access.replaceCurrentContext(target))

    fun bindArguments(
        scope: AnalysisScope,
        arguments: CallArgumentMapping,
    ): TrackedAccess? {
        val parameter = symbol.rootSymbol as? ParameterSymbol
        val source = parameter?.let(arguments::sourceOf)
        return access.substitute(scope)?.let { substituted ->
            copy(
                access = substituted,
                trace = source?.let { listOf(it) + trace } ?: trace,
                argumentFlow = if (parameter != null && parameter in arguments && source != null) {
                    argumentFlow + source
                } else {
                    argumentFlow
                },
            )
        }
    }

    fun withInliningSources(
        sources: Map<ValueSymbol, ResolvedSource>,
        defaultSource: ResolvedSource,
    ): TrackedAccess {
        val source = symbol.findRoot { it in sources }?.let { sources[it] }
        return copy(
            trace = listOf(source ?: defaultSource) + trace
        )
    }


    fun prependToken(token: Token): TrackedAccess =
        copy(access = access.prependToken(token))

    fun instantiateLocals(locals: Set<ValueSymbol>): TrackedAccess =
        copy(access = access.instantiateLocals(locals))

    fun instantiateDynamic(): TrackedAccess =
        copy(access = access.instantiateDynamic())

    fun renameIteration(
        loop: Location,
        from: Int,
        to: Int,
    ): TrackedAccess = copy(access = access.renameIteration(loop, from, to))

    fun reportingSource(): ResolvedSource =
        argumentFlow.lastOrNull()
            ?: trace.lastOrNull()
            ?: error("Tracked access has no source for ${symbol.render()}")
}
