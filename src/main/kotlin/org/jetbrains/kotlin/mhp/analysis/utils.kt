package org.jetbrains.kotlin.mhp.analysis

import org.jetbrains.kotlin.fir.FirSession
import org.jetbrains.kotlin.mhp.analysis.MHPState.Companion.empty
import org.jetbrains.kotlin.mhp.models.AccessType
import org.jetbrains.kotlin.mhp.models.ArgumentValue
import org.jetbrains.kotlin.mhp.models.CoroutineScope
import org.jetbrains.kotlin.mhp.models.ResolvedSource
import org.jetbrains.kotlin.mhp.models.ValueSymbol

fun Pair<MHPAccess, MHPAccess>.replaceCurrentScope(target: CoroutineScope): Pair<MHPAccess, MHPAccess> =
    first.replaceCurrentScope(target) to second.replaceCurrentScope(target)

fun Pair<MHPAccess, MHPAccess>.replaceCurrentContext(target: MHPContext): Pair<MHPAccess, MHPAccess> =
    first.replaceCurrentContext(target) to second.replaceCurrentContext(target)

fun Pair<MHPAccess, MHPAccess>.withInliningSources(
    sources: Map<ValueSymbol, ResolvedSource>,
    defaultSource: ResolvedSource,
): Pair<MHPAccess, MHPAccess> =
    first.withInliningSources(sources, defaultSource) to second.withInliningSources(sources, defaultSource)

fun Pair<MHPAccess, MHPAccess>.isRace(session: FirSession): Boolean {
    val (left, right) = this
    val leftConfined = left.context.confinedContext(session)
    val rightConfined = right.context.confinedContext(session)
    val contextsCanRace =
        leftConfined == null ||
            rightConfined == null ||
            leftConfined is MHPContext.Fresh ||
            rightConfined is MHPContext.Fresh ||
            leftConfined != rightConfined

    return left.symbol == right.symbol &&
        left.type.canRaceWith(right.type) &&
        contextsCanRace
}

fun <A, B> Set<A>.crossProduct(other: Set<B>): Set<Pair<A, B>> =
    flatMapTo(mutableSetOf()) { a -> other.map { b -> a to b } }

fun Iterable<MHPState>.foldM(combine: (MHPState, MHPState) -> MHPState): MHPState = fold(empty, combine)

fun ValueSymbol.toMHPAccess(type: AccessType): MHPAccess? =
    when (this) {
        is ValueSymbol.Value, is ValueSymbol.Property -> MHPAccess.current(this, type)
        is ValueSymbol.Receiver, is ValueSymbol.ClassRef, is ValueSymbol.ClassThis -> null
    }

fun ArgumentValue.toMHPAccess(type: AccessType): MHPAccess? {
    val param = this as? ArgumentValue.Reference ?: return null
    return param.symbol.toMHPAccess(type)
}
