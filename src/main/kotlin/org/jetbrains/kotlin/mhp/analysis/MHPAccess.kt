package org.jetbrains.kotlin.mhp.analysis

import org.jetbrains.kotlin.fir.symbols.impl.FirLocalPropertySymbol
import org.jetbrains.kotlin.mhp.models.AccessType
import org.jetbrains.kotlin.mhp.models.AnalysisScope
import org.jetbrains.kotlin.mhp.models.ArgumentSymbol
import org.jetbrains.kotlin.mhp.models.ArgumentValue
import org.jetbrains.kotlin.mhp.models.CallArgumentMapping
import org.jetbrains.kotlin.mhp.models.CoroutineContext
import org.jetbrains.kotlin.mhp.models.CoroutineScope
import org.jetbrains.kotlin.mhp.models.ExpressionValue
import org.jetbrains.kotlin.mhp.models.Instantiation
import org.jetbrains.kotlin.mhp.models.Location
import org.jetbrains.kotlin.mhp.models.PropertyReference
import org.jetbrains.kotlin.mhp.models.ResolvedSource
import org.jetbrains.kotlin.mhp.models.SyntheticValue.FreshCoroutineScope
import org.jetbrains.kotlin.mhp.models.Token
import org.jetbrains.kotlin.mhp.models.ValueSymbol
import org.jetbrains.kotlin.mhp.models.valueOrProperty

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
        val resolvedSymbol = when (val resolved = scope.resolve(symbol)) {
            is AnalysisScope.ResolvedValue.Value ->
                when (val value = resolved.value) {
                    is ArgumentValue.Reference -> value.symbol.valueOrProperty() ?: return null
                    is ArgumentValue.Irrelevant,
                    is ArgumentValue.Unhandled,
                        -> return null

                    is ArgumentValue.Tree -> error("MHP access ${symbol.render()} resolved to a tree")
                }

            is AnalysisScope.ResolvedValue.Tree -> error("MHP access ${symbol.render()} resolved to a tree")
        }

        return copy(
            symbol = resolvedSymbol,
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

    fun replaceCurrentContext(target: CoroutineContext): TrackedAccess = copy(access = access.replaceCurrentContext(target))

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
        appliesTo: (Origin) -> Boolean,
    ): TrackedAccess = copy(access = access.prependToken(token, appliesTo))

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
    appliesTo: (Origin) -> Boolean,
    rewrite: (Instantiation) -> Instantiation,
): ValueSymbol =
    when {
        this is PropertyReference && root != null -> copy(root = root.transformInstantiation(appliesTo, rewrite))
        this is PropertyReference && symbol is FirLocalPropertySymbol && appliesTo(Origin.Local(symbol)) ->
            copy(instantiation = rewrite(instantiation))
        this is FreshCoroutineScope && appliesTo(Origin.Scope(location)) -> copy(instantiation = rewrite(instantiation))
        this is ExpressionValue && appliesTo(Origin.Context(location)) -> copy(instantiation = rewrite(instantiation))
        else -> this
    }

private fun CoroutineScope.transformInstantiation(
    appliesTo: (Origin) -> Boolean,
    rewrite: (Instantiation) -> Instantiation,
): CoroutineScope =
    when (this) {
        is CoroutineScope.Reference -> copy(symbol = symbol.transformInstantiation(appliesTo, rewrite))
        CoroutineScope.Current,
        CoroutineScope.Unknown,
        -> this
    }

private fun CoroutineContext.transformInstantiation(
    appliesTo: (Origin) -> Boolean,
    rewrite: (Instantiation) -> Instantiation,
): CoroutineContext =
    when (this) {
        is CoroutineContext.Reference -> copy(symbol = symbol.transformInstantiation(appliesTo, rewrite))
        CoroutineContext.Current,
        CoroutineContext.Unknown,
        -> this
    }
