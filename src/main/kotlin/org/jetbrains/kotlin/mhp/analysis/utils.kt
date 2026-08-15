package org.jetbrains.kotlin.mhp.analysis

import org.jetbrains.kotlin.fir.FirSession

fun InstanceAccess<*>.canRaceWith(
    other: InstanceAccess<*>,
    session: FirSession,
): Boolean {
    val leftConfined = context.confinedContext(session)
    val rightConfined = other.context.confinedContext(session)
    val contextsCanRace =
        leftConfined == null ||
            rightConfined == null ||
            leftConfined != rightConfined

    return instance == other.instance && type.canRaceWith(other.type) && contextsCanRace
}
