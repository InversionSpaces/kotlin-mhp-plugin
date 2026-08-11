package org.jetbrains.kotlin.mhp.analysis

import org.jetbrains.kotlin.fir.symbols.impl.FirLocalPropertySymbol
import org.jetbrains.kotlin.mhp.models.*
import org.jetbrains.kotlin.mhp.models.SyntheticValue.FreshCoroutineScope

data class MHPAccess(
    val symbol: ValueSymbol,
    val type: AccessType,
    val scope: CoroutineScope = CoroutineScope.Current,
    val context: CoroutineContext = CoroutineContext.Current,
) {

    fun replaceCurrentScope(target: CoroutineScope): MHPAccess =
        if (scope == CoroutineScope.Current) copy(scope = target) else this

    fun replaceCurrentContext(target: CoroutineContext): MHPAccess =
        if (context == CoroutineContext.Current) copy(context = target) else this

    fun prependToken(
        token: Token,
        isLocal: (ValueSymbol) -> Boolean,
    ): MHPAccess = transformInstantiation(isLocal) { it.prepend(token) }

    fun renameIteration(
        loop: Location,
        from: Int,
        to: Int,
    ): MHPAccess = transformInstantiation({ true }) { it.renameIteration(loop, from, to) }

    private fun transformInstantiation(
        isLocal: (ValueSymbol) -> Boolean,
        rewrite: (Instantiation) -> Instantiation,
    ): MHPAccess =
        copy(
            symbol = symbol.transformInstantiation(isLocal, rewrite),
            scope = scope.transformInstantiation(isLocal, rewrite),
            context = context.transformInstantiation(isLocal, rewrite),
        )

    fun substitute(scope: AnalysisScope): MHPAccess? {
        val arg = scope.resolve(symbol).valueOrError()
        val symbol = arg.referenceOrError() ?: return null

        return copy(
            symbol = symbol.nonSynthetic() ?: return null,
            scope = scope.resolve(this.scope),
            context = scope.resolve(context),
        )
    }

    companion object {
        fun current(symbol: ValueSymbol, type: AccessType): MHPAccess =
            MHPAccess(symbol, type)
    }
}

data class TrackedAccess(
    val access: MHPAccess,
    val trace: List<ResolvedSource> = emptyList(),
    val argumentFlow: List<ResolvedSource> = emptyList(),
) {
    val symbol: ValueSymbol get() = access.symbol
    val type: AccessType get() = access.type
    val scope: CoroutineScope get() = access.scope
    val context: CoroutineContext get() = access.context

    fun replaceCurrentScope(target: CoroutineScope): TrackedAccess = copy(access = access.replaceCurrentScope(target))

    fun replaceCurrentContext(target: CoroutineContext): TrackedAccess =
        copy(access = access.replaceCurrentContext(target))

    fun bindArguments(
        scope: AnalysisScope,
        arguments: CallArgumentMapping,
    ): TrackedAccess? {
        val parameter = symbol.argumentSymbol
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
    ): TrackedAccess =
        copy(trace = listOf(symbol.resolveSource(sources) ?: defaultSource) + trace)

    fun prependToken(
        token: Token,
        isLocal: (ValueSymbol) -> Boolean,
    ): TrackedAccess = copy(access = access.prependToken(token, isLocal))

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

internal fun ValueSymbol.resolveSource(sources: Map<ValueSymbol, ResolvedSource>): ResolvedSource? {
    var current = this
    while (true) {
        sources[current.untagged()]?.let { return it }
        if (current is PropertyReference && current.root != null) {
            current = current.root
        } else {
            return null
        }
    }
}

private fun ValueSymbol.untagged(): ValueSymbol =
    if (this is PropertyReference && instantiation != Instantiation.root) {
        copy(instantiation = Instantiation.root)
    } else {
        this
    }

private val ValueSymbol.argumentSymbol: ArgumentSymbol?
    get() = rootSymbol as? ArgumentSymbol

private fun ValueSymbol.transformInstantiation(
    isLocal: (ValueSymbol) -> Boolean,
    rewrite: (Instantiation) -> Instantiation,
): ValueSymbol =
    when {
        this is PropertyReference && root != null ->
            copy(root = root.transformInstantiation(isLocal, rewrite))

        this is PropertyReference && symbol is FirLocalPropertySymbol &&
            isLocal(this) ->
            copy(instantiation = rewrite(instantiation))

        this is FreshCoroutineScope &&
            isLocal(copy(instantiation = Instantiation.root)) ->
            copy(instantiation = rewrite(instantiation))

        this is ExpressionValue && isLocal(copy(instantiation = Instantiation.root)) ->
            copy(instantiation = rewrite(instantiation))

        else -> this
    }

private fun CoroutineScope.transformInstantiation(
    isLocal: (ValueSymbol) -> Boolean,
    rewrite: (Instantiation) -> Instantiation,
): CoroutineScope = mapReferenceOrSelf {
    CoroutineScope.Reference(
        it.transformInstantiation(isLocal, rewrite)
    )
}

private fun CoroutineContext.transformInstantiation(
    isLocal: (ValueSymbol) -> Boolean,
    rewrite: (Instantiation) -> Instantiation,
): CoroutineContext = mapReferenceOrSelf {
    CoroutineContext.Reference(
        it.transformInstantiation(isLocal, rewrite)
    )
}
