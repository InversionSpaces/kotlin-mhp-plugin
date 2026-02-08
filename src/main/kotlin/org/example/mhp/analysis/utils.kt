package org.example.mhp.analysis

import org.example.mhp.analysis.MHPState.Companion.empty
import org.example.mhp.models.ArgumentValue
import org.example.mhp.models.CoroutineContext
import org.example.mhp.models.CoroutineScope
import org.example.mhp.models.ValueSymbol

fun Pair<MHPAccess, MHPAccess>.replaceCurrentScope(
    target: CoroutineScope
): Pair<MHPAccess, MHPAccess> =
    first.replaceCurrentScope(target) to second.replaceCurrentScope(target)

fun Pair<MHPAccess, MHPAccess>.replaceCurrentContext(
    target: CoroutineContext
): Pair<MHPAccess, MHPAccess> =
    first.replaceCurrentContext(target) to second.replaceCurrentContext(target)

fun Iterable<MHPState>.foldM(
    combine: (MHPState, MHPState) -> MHPState,
): MHPState = fold(empty, combine)

fun ArgumentValue.toMHPAccess(): MHPAccess? {
    val param = this as? ArgumentValue.Reference ?: return null
    val symbol = param.symbol as? ValueSymbol.Value ?: return null

    return MHPAccess.current(symbol.symbol)
}