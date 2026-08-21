package org.jetbrains.kotlin.mhp.analysis

import org.jetbrains.kotlin.mhp.memoized
import org.jetbrains.kotlin.mhp.models.CoroutineContext
import org.jetbrains.kotlin.mhp.models.CoroutineScope
import org.jetbrains.kotlin.mhp.models.Location
import org.jetbrains.kotlin.mhp.models.LoopIteration
import org.jetbrains.kotlin.mhp.models.Token
import org.jetbrains.kotlin.mhp.models.ValueInstance
import org.jetbrains.kotlin.mhp.models.ValueSymbol

class AnalysisState<Inst : ValueInstance> internal constructor(
    internal val acs: AccessFacts<Inst>,
    internal val par: AccessFacts<Inst>,
    internal val mhp: MhpFacts<Inst>,
    val wasApproximatedDueToRecursion: Boolean = false,
) {
    internal fun copy(
        acs: AccessFacts<Inst> = this.acs,
        par: AccessFacts<Inst> = this.par,
        mhp: MhpFacts<Inst> = this.mhp,
        wasApproximatedDueToRecursion: Boolean = this.wasApproximatedDueToRecursion,
    ): AnalysisState<Inst> = AnalysisState(acs, par, mhp, wasApproximatedDueToRecursion)

    fun repeat(
        loop: Location,
        slot: IterationSlot,
    ): AnalysisState<Inst> {
        fun transformation(iteration: LoopIteration): AccessTransformation<Inst, Inst> =
            AccessTransformation.iteration(slot, iteration) {
                it.prependToken(Token.Iteration(loop, iteration))
            }

        val representative = transformAccessesWithTrace(transformation(LoopIteration.IRRELEVANT))
        val one = acs.transformWithTrace(transformation(LoopIteration.ONE))
        val another = par.transformWithTrace(transformation(LoopIteration.ANOTHER))
        val crossIterationMhp = one.crossProduct(another)

        return representative.copy(mhp = representative.mhp.union(crossIterationMhp))
    }

    fun launch(scope: CoroutineScope): AnalysisState<Inst> {
        val transformed = transformAccesses { it.replaceCurrentScope(scope) }
        return transformed.copy(par = transformed.acs)
    }

    fun contexted(context: CoroutineContext): AnalysisState<Inst> =
        transformAccesses { it.replaceCurrentContext(context) }

    fun scoped(): AnalysisState<Inst> =
        copy(
            par = par.filterNot {
                it.scope == CoroutineScope.Current
            },
        )

    fun prependCallSite(location: Location): AnalysisState<Inst> =
        transformAccesses { it.prependToken(Token.CallSite(location)) }

    fun instantiateLocals(locals: Set<ValueSymbol>): AnalysisState<ValueInstance> =
        transformAccesses { it.instantiateLocals(locals) }

    fun instantiateDynamic(): AnalysisState<ValueInstance> = transformAccesses { it.instantiateDynamic() }

    internal fun <NewInst : ValueInstance> transformAccesses(
        transform: (InstanceAccess<Inst>) -> InstanceAccess<NewInst>?,
    ): AnalysisState<NewInst> {
        val transformCached = transform.memoized()
        return AnalysisState(
            acs = acs.transform(transformCached),
            par = par.transform(transformCached),
            mhp = mhp.transform(transformCached),
            wasApproximatedDueToRecursion = wasApproximatedDueToRecursion,
        )
    }

    internal fun <NewInst : ValueInstance> transformAccessesWithTrace(
        transformation: AccessTransformation<Inst, NewInst>,
    ): AnalysisState<NewInst> =
        AnalysisState(
            acs = acs.transformWithTrace(transformation),
            par = par.transformWithTrace(transformation),
            mhp = mhp.transformWithTrace(transformation),
            wasApproximatedDueToRecursion = wasApproximatedDueToRecursion,
        )

    companion object {
        fun <Inst : ValueInstance> empty(wasApproximatedDueToRecursion: Boolean = false): AnalysisState<Inst> =
            AnalysisState(
                acs = AccessFacts.empty(),
                par = AccessFacts.empty(),
                mhp = MhpFacts.empty(),
                wasApproximatedDueToRecursion = wasApproximatedDueToRecursion,
            )

        internal fun <Inst : ValueInstance> acs(accesses: Set<TemplateTrackedAccess<Inst>>): AnalysisState<Inst> =
            AnalysisState(
                acs = AccessFacts.from(accesses),
                par = AccessFacts.empty(),
                mhp = MhpFacts.empty(),
            )
    }
}

internal fun <Inst : ValueInstance> AnalysisState<Inst>.seq(next: AnalysisState<Inst>): AnalysisState<Inst> =
    copy(
        acs = acs.union(next.acs),
        par = par.union(next.par),
        mhp = mhp.union(next.mhp).union(next.acs.crossProduct(par)),
        wasApproximatedDueToRecursion =
            wasApproximatedDueToRecursion || next.wasApproximatedDueToRecursion,
    )

internal fun <Inst : ValueInstance> AnalysisState<Inst>.branch(other: AnalysisState<Inst>): AnalysisState<Inst> =
    copy(
        acs = acs.union(other.acs),
        par = par.union(other.par),
        mhp = mhp.union(other.mhp),
        wasApproximatedDueToRecursion =
            wasApproximatedDueToRecursion || other.wasApproximatedDueToRecursion,
    )

internal fun <Inst : ValueInstance> Iterable<AnalysisState<Inst>>.foldM(
    operation: (AnalysisState<Inst>, AnalysisState<Inst>) -> AnalysisState<Inst>,
): AnalysisState<Inst> = fold(AnalysisState.empty(), operation)
