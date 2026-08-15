package org.jetbrains.kotlin.mhp.analysis

import org.jetbrains.kotlin.mhp.memoized
import org.jetbrains.kotlin.mhp.models.CoroutineContext
import org.jetbrains.kotlin.mhp.models.CoroutineScope
import org.jetbrains.kotlin.mhp.models.Location
import org.jetbrains.kotlin.mhp.models.Token
import org.jetbrains.kotlin.mhp.models.ValueInstance
import org.jetbrains.kotlin.mhp.models.ValueSymbol

class AnalysisState<I : ValueInstance> internal constructor(
    internal val acs: AccessFacts<I>,
    internal val par: AccessFacts<I>,
    internal val mhp: MhpFacts<I>,
    val wasApproximatedDueToRecursion: Boolean = false,
) {
    internal fun copy(
        acs: AccessFacts<I> = this.acs,
        par: AccessFacts<I> = this.par,
        mhp: MhpFacts<I> = this.mhp,
        wasApproximatedDueToRecursion: Boolean = this.wasApproximatedDueToRecursion,
    ): AnalysisState<I> = AnalysisState(acs, par, mhp, wasApproximatedDueToRecursion)

    fun repeat(loop: Location): AnalysisState<I> {
        val tagged = transformAccesses {
            it.prependToken(Token.Iteration(loop, 0))
        }
        val renamed = tagged.transformAccesses {
            it.renameIteration(loop, 0, 1)
        }

        return tagged.seq(renamed)
    }

    fun launch(scope: CoroutineScope): AnalysisState<I> {
        val transformed = transformAccesses { it.replaceCurrentScope(scope) }
        return transformed.copy(par = transformed.acs)
    }

    fun contexted(context: CoroutineContext): AnalysisState<I> = transformAccesses { it.replaceCurrentContext(context) }

    fun scoped(): AnalysisState<I> =
        copy(
            par = par.filterNot {
                it.scope == CoroutineScope.Current
            },
        )

    fun prependCallSite(location: Location): AnalysisState<I> =
        transformAccesses { it.prependToken(Token.CallSite(location)) }

    fun instantiateLocals(locals: Set<ValueSymbol>): AnalysisState<ValueInstance> =
        transformAccesses { it.instantiateLocals(locals) }

    fun instantiateDynamic(): AnalysisState<ValueInstance> = transformAccesses { it.instantiateDynamic() }

    internal fun <R : ValueInstance> transformAccesses(
        transform: (InstanceAccess<I>) -> InstanceAccess<R>?,
    ): AnalysisState<R> {
        val transformCached = transform.memoized()
        return AnalysisState(
            acs = acs.transform(transformCached),
            par = par.transform(transformCached),
            mhp = mhp.transform(transformCached),
            wasApproximatedDueToRecursion = wasApproximatedDueToRecursion,
        )
    }

    internal fun <R : ValueInstance> transformAccessesWithTrace(
        transform: (InstanceAccess<I>) -> AccessTransformation<R>?,
    ): AnalysisState<R> {
        val transformCached = transform.memoized()
        return AnalysisState(
            acs = acs.transformWithTrace(transformCached),
            par = par.transformWithTrace(transformCached),
            mhp = mhp.transformWithTrace(transformCached),
            wasApproximatedDueToRecursion = wasApproximatedDueToRecursion,
        )
    }

    companion object {
        fun <I : ValueInstance> empty(wasApproximatedDueToRecursion: Boolean = false): AnalysisState<I> =
            AnalysisState(
                acs = AccessFacts.empty(),
                par = AccessFacts.empty(),
                mhp = MhpFacts.empty(),
                wasApproximatedDueToRecursion = wasApproximatedDueToRecursion,
            )

        fun <I : ValueInstance> acs(accesses: Set<TrackedAccess<I>>): AnalysisState<I> =
            AnalysisState(
                acs = AccessFacts.from(accesses),
                par = AccessFacts.empty(),
                mhp = MhpFacts.empty(),
            )
    }
}

internal fun <T : ValueInstance> AnalysisState<T>.seq(next: AnalysisState<T>): AnalysisState<T> =
    copy(
        acs = acs.union(next.acs),
        par = par.union(next.par),
        mhp = mhp.union(next.mhp).union(next.acs.crossProduct(par)),
        wasApproximatedDueToRecursion =
            wasApproximatedDueToRecursion || next.wasApproximatedDueToRecursion,
    )

internal fun <T : ValueInstance> AnalysisState<T>.branch(other: AnalysisState<T>): AnalysisState<T> =
    copy(
        acs = acs.union(other.acs),
        par = par.union(other.par),
        mhp = mhp.union(other.mhp),
        wasApproximatedDueToRecursion =
            wasApproximatedDueToRecursion || other.wasApproximatedDueToRecursion,
    )

internal fun <I : ValueInstance> Iterable<AnalysisState<I>>.foldM(
    operation: (AnalysisState<I>, AnalysisState<I>) -> AnalysisState<I>,
): AnalysisState<I> = fold(AnalysisState.empty(), operation)
