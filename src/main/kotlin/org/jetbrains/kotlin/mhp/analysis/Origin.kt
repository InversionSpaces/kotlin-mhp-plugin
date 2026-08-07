package org.jetbrains.kotlin.mhp.analysis

import org.jetbrains.kotlin.fir.symbols.impl.FirPropertySymbol
import org.jetbrains.kotlin.mhp.models.Location

sealed interface Origin {
    data class Local(val symbol: FirPropertySymbol) : Origin

    data class Scope(val declaration: Location) : Origin

    data class Context(val declaration: Location) : Origin
}
