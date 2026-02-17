package org.example.mhp.analysis

import org.example.mhp.analysis.MHPState.Companion.empty
import org.example.mhp.models.ArgumentValue
import org.example.mhp.models.CoroutineContext
import org.example.mhp.models.CoroutineScope
import org.example.mhp.models.ValueSymbol
import org.jetbrains.kotlin.KtSourceElement

fun Pair<MHPAccess, MHPAccess>.replaceCurrentScope(
    target: CoroutineScope
): Pair<MHPAccess, MHPAccess> =
    first.replaceCurrentScope(target) to second.replaceCurrentScope(target)

fun Pair<MHPAccess, MHPAccess>.replaceCurrentContext(
    target: CoroutineContext
): Pair<MHPAccess, MHPAccess> =
    first.replaceCurrentContext(target) to second.replaceCurrentContext(target)

fun Pair<MHPAccess, MHPAccess>.withInliningSources(
    sources: Map<ValueSymbol, KtSourceElement>
): Pair<MHPAccess, MHPAccess> =
    first.withInliningSources(sources) to second.withInliningSources(sources)

fun Iterable<MHPState>.foldM(
    combine: (MHPState, MHPState) -> MHPState,
): MHPState = fold(empty, combine)

fun ArgumentValue.toMHPAccess(): MHPAccess? {
    val param = this as? ArgumentValue.Reference ?: return null
    return when (param.symbol) {
        is ValueSymbol.Value, is ValueSymbol.Property -> MHPAccess.current(param.symbol)
        is ValueSymbol.Receiver, is ValueSymbol.ClassRef, is ValueSymbol.ClassThis -> null
    }
}