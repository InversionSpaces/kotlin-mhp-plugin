package org.example.mhp.analysis

import org.example.mhp.analysis.MHPState.Companion.empty
import org.example.mhp.models.ArgumentValue
import org.example.mhp.models.CoroutineScope
import org.example.mhp.models.ParameterSymbol

fun Pair<MHPAccess, MHPAccess>.replaceCurrentScope(
    target: CoroutineScope
): Pair<MHPAccess, MHPAccess> =
    first.replaceCurrentScope(target) to second.replaceCurrentScope(target)

fun Iterable<MHPState>.foldM(
    combine: (MHPState, MHPState) -> MHPState,
): MHPState = fold(empty, combine)

fun ArgumentValue.toMHPAccess(): MHPAccess? {
    val param = this as? ArgumentValue.Parameter ?: return null
    val symbol = param.symbol as? ParameterSymbol.Value ?: return null

    return MHPAccess.current(symbol.symbol)
}