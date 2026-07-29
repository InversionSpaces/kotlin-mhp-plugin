package org.jetbrains.kotlin.mhp.analysis

import org.jetbrains.kotlin.mhp.models.AnalysisScope
import org.jetbrains.kotlin.mhp.models.CoroutineContext
import org.jetbrains.kotlin.mhp.models.CoroutineScope
import org.jetbrains.kotlin.mhp.models.ResolvedSource
import org.jetbrains.kotlin.mhp.models.ScopeId
import org.jetbrains.kotlin.mhp.models.ValueSymbol

class MHPState(
    val acs: Set<MHPAccess> = emptySet(),
    val par: Set<MHPAccess> = emptySet(),
    val mhp: Set<Pair<MHPAccess, MHPAccess>> = emptySet(),
) {
    fun seq(next: MHPState): MHPState {
        val newAcs = acs + next.acs
        val newPar = par + next.par
        val newMhp = mhp + next.mhp + next.acs.crossProduct(par)

        return MHPState(newAcs, newPar, newMhp)
    }

    fun branch(other: MHPState): MHPState {
        val newAcs = acs + other.acs
        val newPar = par + other.par
        val newMhp = mhp + other.mhp

        return MHPState(newAcs, newPar, newMhp)
    }

    fun repeat(): MHPState {
        val newMhp = mhp + acs.crossProduct(par)

        return MHPState(acs, par, newMhp)
    }

    fun launch(scope: CoroutineScope): MHPState {
        val newAcs = acs.mapTo(mutableSetOf()) { it.replaceCurrentScope(scope) }
        val newMhp = mhp.mapTo(mutableSetOf()) { it.replaceCurrentScope(scope) }

        return MHPState(newAcs, newAcs, newMhp)
    }

    fun scoped(scope: ScopeId): MHPState {
        val newPar = par.filterNotTo(mutableSetOf()) { it.isInScope(scope) }

        return MHPState(acs, newPar, mhp)
    }

    fun contexted(context: CoroutineContext): MHPState {
        val newAcs = acs.mapTo(mutableSetOf()) { it.replaceCurrentContext(context) }
        val newPar = par.mapTo(mutableSetOf()) { it.replaceCurrentContext(context) }
        val newMhp = mhp.mapTo(mutableSetOf()) { it.replaceCurrentContext(context) }

        return MHPState(newAcs, newPar, newMhp)
    }

    fun substitute(analysisScope: AnalysisScope): MHPState {
        val newAcs = acs.mapNotNullTo(mutableSetOf()) { it.substitute(analysisScope) }
        val newPar = par.mapNotNullTo(mutableSetOf()) { it.substitute(analysisScope) }
        val newMhp =
            mhp.mapNotNullTo(mutableSetOf()) { (left, right) ->
                val resolvedLeft = left.substitute(analysisScope) ?: return@mapNotNullTo null
                val resolvedRight = right.substitute(analysisScope) ?: return@mapNotNullTo null
                resolvedLeft to resolvedRight
            }

        return MHPState(newAcs, newPar, newMhp)
    }

    fun withInliningSources(
        sources: Map<ValueSymbol, ResolvedSource>,
        defaultSource: ResolvedSource,
    ): MHPState {
        val newAcs = acs.mapTo(mutableSetOf()) { it.withInliningSources(sources, defaultSource) }
        val newPar = par.mapTo(mutableSetOf()) { it.withInliningSources(sources, defaultSource) }
        val newMhp = mhp.mapTo(mutableSetOf()) { it.withInliningSources(sources, defaultSource) }

        return MHPState(newAcs, newPar, newMhp)
    }

    companion object {
        val empty: MHPState = MHPState()

        fun acs(acs: Set<MHPAccess>): MHPState = MHPState(acs = acs)
    }
}
