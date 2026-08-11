package org.jetbrains.kotlin.mhp.visitor

import org.jetbrains.kotlin.mhp.analysis.MHPAccess
import org.jetbrains.kotlin.mhp.analysis.MHPState
import org.jetbrains.kotlin.mhp.analysis.Origin
import org.jetbrains.kotlin.mhp.analysis.crossProduct
import org.jetbrains.kotlin.mhp.models.CoroutineScope
import org.jetbrains.kotlin.mhp.models.Location
import org.jetbrains.kotlin.mhp.models.SyntheticValue.FreshCoroutineScope
import org.jetbrains.kotlin.mhp.models.Token

data class AnalysisState(
    val state: MHPState,
    val origins: Set<Origin> = emptySet(),
) {
    fun mapState(transform: MHPState.() -> MHPState): AnalysisState =
        copy(state = transform(state))

    fun seq(next: AnalysisState): AnalysisState =
        combine(next, MHPState::seq)

    fun branch(other: AnalysisState): AnalysisState =
        combine(other, MHPState::branch)

    fun repeat(loop: Location): AnalysisState =
        mapState { repeat(loop) { it in origins } }

    fun launch(scope: CoroutineScope): AnalysisState =
        mapState { launch(scope) }

    fun scoped(scope: CoroutineScope): AnalysisState =
        mapState { scoped(scope) }

    fun withOrigins(additional: Set<Origin>): AnalysisState =
        copy(origins = origins + additional)

    fun prependCallSite(location: Location): AnalysisState =
        mapState { this.mapAccesses { it.prependToken(Token.CallSite(location)) { it: Origin -> it !is Origin.Local || it in origins } } }

    private fun combine(other: AnalysisState, op: (MHPState, MHPState) -> MHPState): AnalysisState =
        copy(state = op(state, other.state), origins = origins + other.origins)

    companion object {
        val empty: AnalysisState = AnalysisState(MHPState.empty)

        fun acs(accesses: Set<MHPAccess>): AnalysisState =
            AnalysisState(MHPState.acs(accesses))

        fun Iterable<AnalysisState>.foldM(combine: (AnalysisState, AnalysisState) -> AnalysisState): AnalysisState =
            fold(empty, combine)
    }
}
