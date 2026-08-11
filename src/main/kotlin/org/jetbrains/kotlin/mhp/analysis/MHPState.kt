package org.jetbrains.kotlin.mhp.analysis

import org.jetbrains.kotlin.fir.FirSession
import org.jetbrains.kotlin.mhp.filterNotToSet
import org.jetbrains.kotlin.mhp.mapNotNullToSet
import org.jetbrains.kotlin.mhp.mapToSet
import org.jetbrains.kotlin.mhp.models.*
import kotlin.collections.plus

data class MHPState(
    val acs: Set<TrackedAccess>,
    val par: Set<TrackedAccess>,
    val mhp: Set<Pair<TrackedAccess, TrackedAccess>>,
) {
    fun seq(next: MHPState): MHPState =
        copy(
            acs = acs + next.acs,
            par = par + next.par,
            mhp = mhp + next.mhp + next.acs.crossProduct(par),
        )

    fun branch(other: MHPState): MHPState =
        copy(
            acs = acs + other.acs,
            par = par + other.par,
            mhp = mhp + other.mhp,
        )

    fun repeat(loop: Location, isLocal: (ValueSymbol) -> Boolean): MHPState {
        val tagged = mapAccesses {
            it.prependToken(Token.Iteration(loop, 0), isLocal)
        }
        val renamed = tagged.mapAccesses {
            it.renameIteration(loop, 0, 1)
        }

        return tagged.seq(renamed)
    }

    fun launch(scope: CoroutineScope): MHPState {
        val newAcs = acs.mapToSet { it.replaceCurrentScope(scope) }
        val newMhp = mhp.mapToSet { (left, right) ->
            left.replaceCurrentScope(scope) to right.replaceCurrentScope(scope)
        }

        return copy(acs = newAcs, par = newAcs, mhp = newMhp)
    }

    fun scoped(scope: CoroutineScope): MHPState =
        copy(par = par.filterNotToSet { it.access.scope == scope })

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
            mhp = mhp.filterNotToSet { pair ->
                pair.first.symbol.rootSymbol in parameters && pair.isRace(session)
            },
        )

    fun mapAccesses(transform: (TrackedAccess) -> TrackedAccess): MHPState =
        MHPState(
            acs = acs.mapToSet(transform),
            par = par.mapToSet(transform),
            mhp = mhp.mapToSet { (left, right) ->
                val transformedLeft = transform(left)
                val transformedRight = transform(right)
                transformedLeft to transformedRight
            },
        )

    private fun mapNotNullAccesses(transform: (TrackedAccess) -> TrackedAccess?): MHPState =
        MHPState(
            acs = acs.mapNotNullToSet(transform),
            par = par.mapNotNullToSet(transform),
            mhp = mhp.mapNotNullToSet { (left, right) ->
                transform(left)?.let { l ->
                    transform(right)?.let { r -> l to r }
                }
            },
        )

    companion object {
        val empty: MHPState = MHPState(emptySet(), emptySet(), emptySet())

        fun acs(accesses: Set<MHPAccess>): MHPState =
            MHPState(
                acs = accesses.mapToSet { TrackedAccess(it) },
                par = emptySet(),
                mhp = emptySet(),
            )
    }
}
