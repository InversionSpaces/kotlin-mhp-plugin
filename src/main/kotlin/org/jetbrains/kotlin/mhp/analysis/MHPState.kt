package org.jetbrains.kotlin.mhp.analysis

import org.jetbrains.kotlin.mhp.mapNotNullToSet
import org.jetbrains.kotlin.mhp.models.AnalysisScope
import org.jetbrains.kotlin.mhp.models.ArgumentSymbol
import org.jetbrains.kotlin.mhp.models.CallArgumentMapping
import org.jetbrains.kotlin.mhp.models.CoroutineContext
import org.jetbrains.kotlin.mhp.models.CoroutineScope
import org.jetbrains.kotlin.mhp.models.Location
import org.jetbrains.kotlin.mhp.models.ResolvedSource
import org.jetbrains.kotlin.mhp.models.SyntheticValue.FreshCoroutineScope
import org.jetbrains.kotlin.mhp.models.Token
import org.jetbrains.kotlin.mhp.models.ValueSymbol

import org.jetbrains.kotlin.fir.FirSession

data class MHPState(
    val acs: Set<TrackedAccess>,
    val par: Set<TrackedAccess>,
    val mhp: Set<Pair<TrackedAccess, TrackedAccess>>,
    val origins: Set<Origin>,
) {
    fun seq(next: MHPState): MHPState =
        copy(
            acs = acs + next.acs,
            par = par + next.par,
            mhp = mhp + next.mhp + next.acs.crossProduct(par),
            origins = origins + next.origins,
        )

    fun branch(other: MHPState): MHPState =
        copy(
            acs = acs + other.acs,
            par = par + other.par,
            mhp = mhp + other.mhp,
            origins = origins + other.origins,
        )

    fun repeat(loop: Location): MHPState {
        val tagged = prependToken(Token.Iteration(loop, 0)) { it in origins }
        val renamed = tagged.renameIteration(loop, 0, 1)
        return copy(
            acs = tagged.acs + renamed.acs,
            par = tagged.par + renamed.par,
            mhp = tagged.mhp + renamed.mhp + renamed.acs.crossProduct(tagged.par),
            origins = origins,
        )
    }

    fun launch(scope: CoroutineScope): MHPState {
        val newAcs = acs.mapTo(mutableSetOf()) { it.replaceCurrentScope(scope) }
        val newMhp = mhp.mapTo(mutableSetOf()) { (left, right) ->
            left.replaceCurrentScope(scope) to right.replaceCurrentScope(scope)
        }
        return copy(acs = newAcs, par = newAcs, mhp = newMhp, origins = origins)
    }

    fun scoped(scope: CoroutineScope): MHPState =
        copy(
            acs = acs,
            par = par.filterNotTo(mutableSetOf()) { it.access.scope == scope },
            mhp = mhp,
            origins = origins + scope.origin(),
        )

    fun contexted(context: CoroutineContext): MHPState =
        mapAccesses { it.replaceCurrentContext(context) }

    fun withInliningSources(
        sources: Map<ValueSymbol, ResolvedSource>,
        defaultSource: ResolvedSource,
    ): MHPState = mapAccesses { it.withInliningSources(sources, defaultSource) }

    fun bindArguments(
        scope: AnalysisScope,
        arguments: CallArgumentMapping,
    ): MHPState = mapNotNullAccesses { it.bindArguments(scope, arguments) }

    fun withoutRacesOn(
        parameters: Set<ArgumentSymbol>,
        session: FirSession,
    ): MHPState =
        copy(
            // Checking only pair.first is enough: isRace requires symbol equality, so both sides share a root.
            mhp = mhp.filterNotTo(mutableSetOf()) { pair ->
                pair.first.symbol.rootSymbol in parameters && pair.isRace(session)
            },
        )

    fun withOrigins(additional: Set<Origin>): MHPState = copy(origins = origins + additional)

    fun prependToken(
        token: Token,
        appliesTo: (Origin) -> Boolean,
    ): MHPState = mapAccesses { it.prependToken(token, appliesTo) }

    fun prependCallSite(location: Location): MHPState =
        prependToken(Token.CallSite(location)) { it !is Origin.Local || it in origins }

    fun renameIteration(
        loop: Location,
        from: Int,
        to: Int,
    ): MHPState = mapAccesses { it.renameIteration(loop, from, to) }

    private fun mapAccesses(transform: (TrackedAccess) -> TrackedAccess): MHPState =
        mapNotNullAccesses { transform(it) }

    private fun mapNotNullAccesses(transform: (TrackedAccess) -> TrackedAccess?): MHPState =
        MHPState(
            acs = acs.mapNotNullToSet(transform),
            par = par.mapNotNullToSet(transform),
            mhp = mhp.mapNotNullToSet { (left, right) ->
                val transformedLeft = transform(left) ?: return@mapNotNullToSet null
                val transformedRight = transform(right) ?: return@mapNotNullToSet null
                transformedLeft to transformedRight
            },
            origins = origins,
        )

    companion object {
        val empty: MHPState = MHPState(emptySet(), emptySet(), emptySet(), emptySet())

        fun acs(accesses: Set<MHPAccess>): MHPState =
            MHPState(
                acs = accesses.mapTo(mutableSetOf()) { TrackedAccess(it) },
                par = emptySet(),
                mhp = emptySet(),
                origins = emptySet(),
            )
    }
}

private fun CoroutineScope.origin(): Set<Origin> =
    (this as? CoroutineScope.Reference)
        ?.symbol
        ?.let { it as? FreshCoroutineScope }
        ?.let { setOf(Origin.Scope(it.location)) }
        ?: emptySet()

private fun <A, B> Set<A>.crossProduct(other: Set<B>): Set<Pair<A, B>> =
    flatMapTo(mutableSetOf()) { left -> other.map { right -> left to right } }
