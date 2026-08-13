package org.jetbrains.kotlin.mhp.analysis

import org.jetbrains.kotlin.mhp.filterNotToSet
import org.jetbrains.kotlin.mhp.mapNotNullToSet
import org.jetbrains.kotlin.mhp.mapToSet
import org.jetbrains.kotlin.mhp.models.CoroutineContext
import org.jetbrains.kotlin.mhp.models.CoroutineScope
import org.jetbrains.kotlin.mhp.models.Location
import org.jetbrains.kotlin.mhp.models.Token
import org.jetbrains.kotlin.mhp.models.ValueInstance
import org.jetbrains.kotlin.mhp.models.ValueSymbol
import kotlin.collections.plus

data class AnalysisState<out I : ValueInstance>(
    val acs: Set<TrackedAccess<I>>,
    val par: Set<TrackedAccess<I>>,
    val mhp: Set<Pair<TrackedAccess<I>, TrackedAccess<I>>>,
    val wasApproximatedDueToRecursion: Boolean = false,
) {
    fun repeat(loop: Location): AnalysisState<I> {
        val tagged = mapAccesses {
            it.prependToken(Token.Iteration(loop, 0))
        }
        val renamed = tagged.mapAccesses {
            it.renameIteration(loop, 0, 1)
        }

        return tagged.seq(renamed)
    }

    fun launch(scope: CoroutineScope): AnalysisState<I> {
        val newAcs = acs.mapToSet { it.replaceCurrentScope(scope) }
        val newMhp = mhp.mapToSet { (left, right) ->
            left.replaceCurrentScope(scope) to right.replaceCurrentScope(scope)
        }

        return copy(acs = newAcs, par = newAcs, mhp = newMhp)
    }

    fun contexted(context: CoroutineContext): AnalysisState<I> = mapAccesses { it.replaceCurrentContext(context) }

    fun scoped(): AnalysisState<I> =
        copy(
            par = par.filterNotToSet {
                it.scope == CoroutineScope.Current
            },
        )

    fun prependCallSite(location: Location): AnalysisState<I> =
        mapAccesses { it.prependToken(Token.CallSite(location)) }

    fun instantiateLocals(locals: Set<ValueSymbol>): AnalysisState<ValueInstance> =
        mapAccesses { it.instantiateLocals(locals) }

    fun instantiateDynamic(): AnalysisState<ValueInstance> = mapAccesses { it.instantiateDynamic() }

    fun <R : ValueInstance> mapAccesses(transform: (TrackedAccess<I>) -> TrackedAccess<R>): AnalysisState<R> =
        AnalysisState(
            acs = acs.mapToSet(transform),
            par = par.mapToSet(transform),
            mhp = mhp.mapToSet { (left, right) ->
                val transformedLeft = transform(left)
                val transformedRight = transform(right)
                transformedLeft to transformedRight
            },
            wasApproximatedDueToRecursion = wasApproximatedDueToRecursion,
        )

    fun <R : ValueInstance> mapNotNullAccesses(transform: (TrackedAccess<I>) -> TrackedAccess<R>?): AnalysisState<R> =
        AnalysisState(
            acs = acs.mapNotNullToSet(transform),
            par = par.mapNotNullToSet(transform),
            mhp = mhp.mapNotNullToSet { (left, right) ->
                transform(left)?.let { l ->
                    transform(right)?.let { r -> l to r }
                }
            },
            wasApproximatedDueToRecursion = wasApproximatedDueToRecursion,
        )

    companion object {
        fun <I : ValueInstance> empty(wasApproximatedDueToRecursion: Boolean = false): AnalysisState<I> =
            AnalysisState(
                acs = emptySet(),
                par = emptySet(),
                mhp = emptySet(),
                wasApproximatedDueToRecursion = wasApproximatedDueToRecursion,
            )

        fun <I : ValueInstance> acs(accesses: Set<TrackedAccess<I>>): AnalysisState<I> =
            AnalysisState(
                acs = accesses,
                par = emptySet(),
                mhp = emptySet(),
            )
    }
}

fun <T : ValueInstance> AnalysisState<T>.seq(next: AnalysisState<T>): AnalysisState<T> =
    copy(
        acs = acs + next.acs,
        par = par + next.par,
        mhp = mhp + next.mhp + next.acs.crossProduct(par),
        wasApproximatedDueToRecursion =
            wasApproximatedDueToRecursion || next.wasApproximatedDueToRecursion,
    )

fun <T : ValueInstance> AnalysisState<T>.branch(other: AnalysisState<T>): AnalysisState<T> =
    copy(
        acs = acs + other.acs,
        par = par + other.par,
        mhp = mhp + other.mhp,
        wasApproximatedDueToRecursion =
            wasApproximatedDueToRecursion || other.wasApproximatedDueToRecursion,
    )

fun <I : ValueInstance> Iterable<AnalysisState<I>>.foldM(
    operation: (AnalysisState<I>, AnalysisState<I>) -> AnalysisState<I>,
): AnalysisState<I> = fold(AnalysisState.empty(), operation)
