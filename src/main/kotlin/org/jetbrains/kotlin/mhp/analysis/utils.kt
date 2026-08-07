package org.jetbrains.kotlin.mhp.analysis

import org.jetbrains.kotlin.fir.FirSession
import org.jetbrains.kotlin.mhp.analysis.MHPState.Companion.empty

fun Pair<TrackedAccess, TrackedAccess>.isRace(session: FirSession): Boolean =
    first.access.canRaceWith(second.access, session)

fun MHPAccess.canRaceWith(other: MHPAccess, session: FirSession): Boolean {
    val leftConfined = context.confinedContext(session)
    val rightConfined = other.context.confinedContext(session)
    val contextsCanRace =
        leftConfined == null ||
            rightConfined == null ||
            leftConfined != rightConfined

    return symbol == other.symbol && type.canRaceWith(other.type) && contextsCanRace
}

fun Iterable<MHPState>.foldM(combine: (MHPState, MHPState) -> MHPState): MHPState = fold(empty, combine)
