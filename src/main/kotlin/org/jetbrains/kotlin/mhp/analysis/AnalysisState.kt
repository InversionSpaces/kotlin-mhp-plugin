package org.jetbrains.kotlin.mhp.analysis

import org.jetbrains.kotlin.fir.FirSession
import org.jetbrains.kotlin.mhp.filterNotToSet
import org.jetbrains.kotlin.mhp.mapNotNullToSet
import org.jetbrains.kotlin.mhp.mapToSet
import org.jetbrains.kotlin.mhp.models.ArgumentBindings
import org.jetbrains.kotlin.mhp.models.CoroutineContext
import org.jetbrains.kotlin.mhp.models.CoroutineScope
import org.jetbrains.kotlin.mhp.models.Location
import org.jetbrains.kotlin.mhp.models.ParameterSymbol
import org.jetbrains.kotlin.mhp.models.ResolvedSource
import org.jetbrains.kotlin.mhp.models.Token
import org.jetbrains.kotlin.mhp.models.ValueSymbol
import kotlin.collections.plus

data class AnalysisState(
    val acs: Set<TrackedAccess>,
    val par: Set<TrackedAccess>,
    val mhp: Set<Pair<TrackedAccess, TrackedAccess>>,
) {
    fun seq(next: AnalysisState): AnalysisState =
        copy(
            acs = acs + next.acs,
            par = par + next.par,
            mhp = mhp + next.mhp + next.acs.crossProduct(par),
        )

    fun branch(other: AnalysisState): AnalysisState =
        copy(
            acs = acs + other.acs,
            par = par + other.par,
            mhp = mhp + other.mhp,
        )

    fun repeat(loop: Location): AnalysisState {
        val tagged = mapAccesses {
            it.prependToken(Token.Iteration(loop, 0))
        }
        val renamed = tagged.mapAccesses {
            it.renameIteration(loop, 0, 1)
        }

        return tagged.seq(renamed)
    }

    fun launch(scope: CoroutineScope): AnalysisState {
        val newAcs = acs.mapToSet { it.replaceCurrentScope(scope) }
        val newMhp = mhp.mapToSet { (left, right) ->
            left.replaceCurrentScope(scope) to right.replaceCurrentScope(scope)
        }

        return copy(acs = newAcs, par = newAcs, mhp = newMhp)
    }

    fun contexted(context: CoroutineContext): AnalysisState = mapAccesses { it.replaceCurrentContext(context) }

    fun scoped(): AnalysisState =
        copy(
            par = par.filterNotToSet {
                it.scope == CoroutineScope.Current
            },
        )

    fun withInliningSources(
        sources: Map<ValueSymbol, ResolvedSource>,
        defaultSource: ResolvedSource,
    ): AnalysisState = mapAccesses { it.withInliningSources(sources, defaultSource) }

    fun bindArguments(arguments: ArgumentBindings): AnalysisState = mapNotNullAccesses { it.bindArguments(arguments) }

    fun withoutRacesOn(
        parameters: Set<ParameterSymbol>,
        session: FirSession,
    ): AnalysisState =
        copy(
            // Checking only pair.first is enough: isRace requires symbol equality, so both sides share a root.
            mhp = mhp.filterNotToSet { pair ->
                pair.first.symbol.rootSymbol in parameters && pair.isRace(session)
            },
        )

    fun prependCallSite(location: Location): AnalysisState = mapAccesses { it.prependToken(Token.CallSite(location)) }

    fun instantiateLocals(locals: Set<ValueSymbol>): AnalysisState = mapAccesses { it.instantiateLocals(locals) }

    fun instantiateDynamic(): AnalysisState = mapAccesses { it.instantiateDynamic() }

    fun mapAccesses(transform: (TrackedAccess) -> TrackedAccess): AnalysisState =
        AnalysisState(
            acs = acs.mapToSet(transform),
            par = par.mapToSet(transform),
            mhp = mhp.mapToSet { (left, right) ->
                val transformedLeft = transform(left)
                val transformedRight = transform(right)
                transformedLeft to transformedRight
            },
        )

    private fun mapNotNullAccesses(transform: (TrackedAccess) -> TrackedAccess?): AnalysisState =
        AnalysisState(
            acs = acs.mapNotNullToSet(transform),
            par = par.mapNotNullToSet(transform),
            mhp = mhp.mapNotNullToSet { (left, right) ->
                transform(left)?.let { l ->
                    transform(right)?.let { r -> l to r }
                }
            },
        )

    companion object {
        val empty: AnalysisState = AnalysisState(emptySet(), emptySet(), emptySet())

        fun acs(accesses: Set<InstanceAccess>): AnalysisState =
            AnalysisState(
                acs = accesses.mapToSet { TrackedAccess(it) },
                par = emptySet(),
                mhp = emptySet(),
            )
    }
}

fun Iterable<AnalysisState>.foldM(operation: (AnalysisState, AnalysisState) -> AnalysisState): AnalysisState =
    fold(AnalysisState.empty, operation)
