package org.jetbrains.kotlin.mhp.analysis

import org.jetbrains.kotlin.fir.FirSession
import org.jetbrains.kotlin.mhp.flatMapToSet

fun Pair<TrackedAccess<*>, TrackedAccess<*>>.isRace(session: FirSession): Boolean =
    first.access.canRaceWith(second.access, session)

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

fun <A, B> Set<A>.crossProduct(other: Set<B>): Set<Pair<A, B>> =
    flatMapToSet { left -> other.map { right -> left to right } }
