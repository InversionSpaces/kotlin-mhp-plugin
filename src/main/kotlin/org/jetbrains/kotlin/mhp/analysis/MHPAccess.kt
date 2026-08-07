package org.jetbrains.kotlin.mhp.analysis

import org.jetbrains.kotlin.fir.symbols.impl.FirLocalPropertySymbol
import org.jetbrains.kotlin.mhp.models.AccessType
import org.jetbrains.kotlin.mhp.models.AnalysisScope
import org.jetbrains.kotlin.mhp.models.ArgumentSymbol
import org.jetbrains.kotlin.mhp.models.ArgumentValue
import org.jetbrains.kotlin.mhp.models.CallArgumentMapping
import org.jetbrains.kotlin.mhp.models.CoroutineContext
import org.jetbrains.kotlin.mhp.models.CoroutineScope
import org.jetbrains.kotlin.mhp.models.Instantiation
import org.jetbrains.kotlin.mhp.models.Location
import org.jetbrains.kotlin.mhp.models.PropertyReference
import org.jetbrains.kotlin.mhp.models.ResolvedSource
import org.jetbrains.kotlin.mhp.models.ScopeId
import org.jetbrains.kotlin.mhp.models.Token
import org.jetbrains.kotlin.mhp.models.ValueSymbol
import org.jetbrains.kotlin.mhp.models.valueOrProperty

data class MHPAccess(
    val symbol: ValueSymbol,
    val type: AccessType,
    val scope: CoroutineScope,
    val context: MHPContext = MHPContext.current,
) {
    fun isInScope(id: ScopeId): Boolean =
        when (scope) {
            is CoroutineScope.Defined -> scope.id == id
            else -> false
        }

    fun replaceCurrentScope(target: CoroutineScope): MHPAccess =
        if (scope == CoroutineScope.Current) copy(scope = target) else this

    fun replaceCurrentContext(target: MHPContext): MHPAccess =
        if (context == MHPContext.current) copy(context = target) else this

    fun replaceContext(target: MHPContext): MHPAccess = copy(context = target)

    fun prependToken(
        token: Token,
        appliesTo: (Origin) -> Boolean,
    ): MHPAccess = transformInstantiation(appliesTo) { it.prepend(token) }

    fun renameIteration(
        loop: Location,
        from: Int,
        to: Int,
    ): MHPAccess = transformInstantiation({ true }) { it.renameIteration(loop, from, to) }

    private fun transformInstantiation(
        appliesTo: (Origin) -> Boolean,
        rewrite: (Instantiation) -> Instantiation,
    ): MHPAccess =
        copy(
            symbol = symbol.transformInstantiation(appliesTo, rewrite),
            scope = scope.transformInstantiation(appliesTo, rewrite),
            context = context.transformInstantiation(appliesTo, rewrite),
        )

    fun substitute(scope: AnalysisScope): MHPAccess? {
        val resolvedSymbol = when (val value = scope.resolve(symbol).value) {
            is ArgumentValue.Reference -> value.symbol.valueOrProperty() ?: return null
            is ArgumentValue.Irrelevant,
            is ArgumentValue.Context,
            is ArgumentValue.Scope,
            is ArgumentValue.Unhandled,
            -> return null
            is ArgumentValue.Tree -> error("MHP access ${symbol.render()} resolved to a tree")
        }

        return copy(
            symbol = resolvedSymbol,
            scope = scope.resolve(this.scope),
            context = context.mapOriginOrUnknown(scope::resolve),
        )
    }

    companion object {
        fun current(symbol: ValueSymbol, type: AccessType): MHPAccess =
            MHPAccess(symbol, type, CoroutineScope.Current)
    }
}

data class ArgumentStep(
    val parameter: ArgumentSymbol,
    val argumentSource: ResolvedSource?,
)

data class TrackedAccess(
    val access: MHPAccess,
    val trace: List<ResolvedSource> = emptyList(),
    val argumentFlow: List<ArgumentStep> = emptyList(),
) {
    val symbol: ValueSymbol get() = access.symbol
    val type: AccessType get() = access.type
    val scope: CoroutineScope get() = access.scope
    val context: MHPContext get() = access.context

    fun replaceCurrentScope(target: CoroutineScope): TrackedAccess = copy(access = access.replaceCurrentScope(target))

    fun replaceCurrentContext(target: MHPContext): TrackedAccess = copy(access = access.replaceCurrentContext(target))

    fun replaceContext(target: MHPContext): TrackedAccess = copy(access = access.replaceContext(target))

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
                argumentFlow = parameter
                    ?.takeIf { it in arguments }
                    ?.let { argumentFlow + ArgumentStep(it, source) }
                    ?: argumentFlow,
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
        appliesTo: (Origin) -> Boolean,
    ): TrackedAccess = copy(access = access.prependToken(token, appliesTo))

    fun renameIteration(
        loop: Location,
        from: Int,
        to: Int,
    ): TrackedAccess = copy(access = access.renameIteration(loop, from, to))

    fun reportingSource(): ResolvedSource =
        argumentFlow.mapNotNull(ArgumentStep::argumentSource).lastOrNull()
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
    appliesTo: (Origin) -> Boolean,
    rewrite: (Instantiation) -> Instantiation,
): ValueSymbol =
    when {
        this !is PropertyReference -> this
        root != null -> copy(root = root.transformInstantiation(appliesTo, rewrite))
        symbol is FirLocalPropertySymbol && appliesTo(Origin.Local(symbol)) -> copy(instantiation = rewrite(instantiation))
        else -> this
    }

private fun CoroutineScope.transformInstantiation(
    appliesTo: (Origin) -> Boolean,
    rewrite: (Instantiation) -> Instantiation,
): CoroutineScope =
    when {
        this !is CoroutineScope.Defined -> this
        appliesTo(Origin.Scope(id.declaration)) -> copy(id = id.copy(instantiation = rewrite(id.instantiation)))
        else -> this
    }

private fun MHPContext.transformInstantiation(
    appliesTo: (Origin) -> Boolean,
    rewrite: (Instantiation) -> Instantiation,
): MHPContext = mapOriginOrUnknown { it.transformInstantiation(appliesTo, rewrite) }

private fun CoroutineContext.transformInstantiation(
    appliesTo: (Origin) -> Boolean,
    rewrite: (Instantiation) -> Instantiation,
): CoroutineContext =
    when (this) {
        is CoroutineContext.Dynamic ->
            if (appliesTo(Origin.Context(location))) copy(instantiation = rewrite(instantiation)) else this
        is CoroutineContext.Reference -> copy(symbol = symbol.transformInstantiation(appliesTo, rewrite))
        CoroutineContext.Current -> this
    }
